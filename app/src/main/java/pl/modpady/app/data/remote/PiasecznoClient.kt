package pl.modpady.app.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.modpady.app.domain.model.AddressSource
import pl.modpady.app.domain.model.AddressSuggestion
import pl.modpady.app.domain.model.CityProviderType
import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.domain.model.SupportedCity
import pl.modpady.app.domain.model.WasteFraction
import java.time.LocalDate
import java.util.concurrent.TimeUnit

data class PiasecznoLocality(
    val slug: String,
    val label: String,
)

/**
 * Native HTTP client for Gmina Piaseczno (`odpady.piaseczno.eu`),
 * parsing locality pages and event dates directly from HTML without JavaScript wrappers.
 */
class PiasecznoClient(
    private val http: OkHttpClient = defaultClient,
) {
    private val locMutex = Mutex()
    @Volatile
    private var cachedLocalities: List<PiasecznoLocality> = emptyList()
    @Volatile
    private var fetchedAtMs: Long = 0L

    suspend fun prepareCatalog() {
        runCatching { getLocalitiesCatalog() }
    }

    suspend fun getLocalitiesCatalog(): List<PiasecznoLocality> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (cachedLocalities.isNotEmpty() && now - fetchedAtMs < CATALOG_TTL_MS) {
            return@withContext cachedLocalities
        }
        locMutex.withLock {
            val recheck = System.currentTimeMillis()
            if (cachedLocalities.isNotEmpty() && recheck - fetchedAtMs < CATALOG_TTL_MS) {
                return@withContext cachedLocalities
            }
            val html = getText(LOCATIONS_PAGE_URL)
            val parsed = parseLocalitiesFromHtml(html)
            cachedLocalities = parsed
            fetchedAtMs = System.currentTimeMillis()
            parsed
        }
    }

    suspend fun searchInCity(rawQuery: String): List<AddressSuggestion> = withContext(Dispatchers.IO) {
        val clean = EcoHarmonogramClient.normalize(
            rawQuery.replace(Regex("""(?i)\bpiaseczn[oa]\b"""), "").trim()
        )
        val catalog = runCatching { getLocalitiesCatalog() }.getOrDefault(emptyList())
        val matches = if (clean.length < 2) {
            catalog.take(8)
        } else {
            catalog.mapNotNull { loc ->
                val n = EcoHarmonogramClient.normalize(loc.label)
                val score = when {
                    n == clean -> 100
                    n.startsWith(clean) -> 85
                    n.split(" ").any { it.startsWith(clean) } -> 75
                    n.contains(clean) -> 55
                    else -> 0
                }
                if (score == 0) null else loc to score
            }.sortedWith(compareByDescending<Pair<PiasecznoLocality, Int>> { it.second }.thenBy { it.first.label.length })
                .take(8)
                .map { it.first }
        }

        matches.map { loc ->
            val cleanLabel = loc.label.replace(Regex("""\s+"""), " ").trim()
            AddressSuggestion(
                addressPointId = encodePointId(loc.slug),
                fullName = "$cleanLabel, gm. Piaseczno",
                streetAddress = cleanLabel,
                postalCode = "",
                district = "Piaseczno",
                source = AddressSource.MUNICIPAL_PORTAL,
            )
        }
    }

    suspend fun fetchSchedule(encodedPointId: String): FetchedSchedule = withContext(Dispatchers.IO) {
        val slug = decodePointId(encodedPointId)
            ?: throw Warszawa19115Exception("Nieprawidłowy identyfikator miejscowości dla Piaseczna.")

        val locHtml = getText("$LOCALITY_BASE_URL/$slug/")
        val eventUrls = EVENT_LINK_REGEX.findAll(locHtml)
            .map { it.value }
            .distinct()
            .take(12)
            .toList()

        val seen = mutableSetOf<Pair<LocalDate, WasteFraction>>()
        val pickups = mutableListOf<Triple<LocalDate, WasteFraction, String>>()
        for (evUrl in eventUrls) {
            val evHtml = runCatching { getText(evUrl) }.getOrNull().orEmpty()
            if (evHtml.isBlank()) continue
            val (frac, dates) = parseEventPage(evUrl, evHtml)
            val resolvedFrac = frac ?: continue
            for (date in dates) {
                if (seen.add(date to resolvedFrac)) {
                    pickups.add(Triple(date, resolvedFrac, "Z"))
                }
            }
        }

        pickups.sortWith(compareBy<Triple<LocalDate, WasteFraction, String>> { it.first }.thenBy { it.second.sortRank })
        val today = LocalDate.now(POLAND_ZONE)
        FetchedSchedule(
            addressPointId = encodedPointId,
            officialFullName = null,
            pickups = pickups,
            onDemandFractions = emptyList(),
            horizonStart = pickups.minOfOrNull { it.first } ?: today,
            horizonEnd = pickups.maxOfOrNull { it.first } ?: today.plusMonths(3),
            usedPdf = false,
        )
    }

    private fun getText(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw Warszawa19115Exception("Serwis Piaseczna zwrócił błąd HTTP ${resp.code}.")
            }
            return resp.body?.string().orEmpty()
        }
    }

    companion object {
        private const val LOCATIONS_PAGE_URL = "https://odpady.piaseczno.eu/harmonogram-odbioru-odpadow-wedlug-lokalizacji/"
        private const val LOCALITY_BASE_URL = "https://odpady.piaseczno.eu/harmonogram-odbioru-odpadow/lokalizacje"
        private const val USER_AGENT = "mOdpady/1.0"
        private const val CATALOG_TTL_MS = 24L * 60L * 60L * 1000L
        const val CITY_ID = "portal:piaseczno"
        const val POINT_PREFIX = "pia:"

        val CITY = SupportedCity(
            id = CITY_ID,
            name = "Piaseczno",
            district = "Piaseczno",
            province = "Mazowieckie",
            provider = CityProviderType.MUNICIPAL_PORTAL,
            isFeatured = true,
        )

        private val LOC_ANCHOR_REGEX = Regex(
            """<a[^>]+href=["']https://odpady\.piaseczno\.eu/harmonogram-odbioru-odpadow/lokalizacje/([^/"']+)/?["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        private val EVENT_LINK_REGEX = Regex(
            """https://odpady\.piaseczno\.eu/harmonogram-odbioru-odpadow/odbior/[^\s"<>']+""",
            RegexOption.IGNORE_CASE,
        )
        private val POLISH_DATE_REGEX = Regex(
            """(\d{1,2})\s+(stycznia|lutego|marca|kwietnia|maja|czerwca|lipca|sierpnia|wrze[śs]nia|pa[źz]dziernika|listopada|grudnia)\s+(20\d{2})""",
            RegexOption.IGNORE_CASE,
        )
        private val ARTICLE_REGEX = Regex("""<article\b[^>]*>(.*?)</article>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

        private val GENITIVE_MONTHS = mapOf(
            "stycznia" to 1,
            "lutego" to 2,
            "marca" to 3,
            "kwietnia" to 4,
            "maja" to 5,
            "czerwca" to 6,
            "lipca" to 7,
            "sierpnia" to 8,
            "wrzesnia" to 9,
            "pazdziernika" to 10,
            "listopada" to 11,
            "grudnia" to 12,
        )

        fun isPiasecznoPointId(pointId: String?): Boolean =
            pointId != null && pointId.startsWith(POINT_PREFIX)

        fun encodePointId(slug: String): String = "$POINT_PREFIX$slug"

        fun decodePointId(pointId: String): String? =
            if (pointId.startsWith(POINT_PREFIX)) pointId.removePrefix(POINT_PREFIX).takeIf { it.isNotBlank() } else null

        internal fun parseLocalitiesFromHtml(html: String): List<PiasecznoLocality> {
            val seen = mutableSetOf<String>()
            val out = mutableListOf<PiasecznoLocality>()
            for (m in LOC_ANCHOR_REGEX.findAll(html)) {
                val slug = m.groupValues[1].trim()
                val label = m.groupValues[2].replace(Regex("<[^>]+>"), " ").replace(Regex("""\s+"""), " ").trim()
                if (slug.isNotBlank() && label.isNotBlank() && seen.add(slug)) {
                    out.add(PiasecznoLocality(slug = slug, label = label))
                }
            }
            return out
        }

        internal fun parseEventPage(eventUrl: String, html: String): Pair<WasteFraction?, List<LocalDate>> {
            val article = ARTICLE_REGEX.find(html)?.groupValues?.getOrNull(1) ?: html
            val cleanText = article
                .replace(Regex("""<style\b[^>]*>.*?</style>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
                .replace(Regex("""<script\b[^>]*>.*?</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
                .replace(Regex("<[^>]+>"), " ")
                .replace(Regex("""\s+"""), " ")

            val frac = mapPiasecznoFraction("$eventUrl ${cleanText.take(260)}")
            val dates = mutableListOf<LocalDate>()
            for (dm in POLISH_DATE_REGEX.findAll(cleanText)) {
                val day = dm.groupValues[1].toIntOrNull() ?: continue
                val monthKey = EcoHarmonogramClient.normalize(dm.groupValues[2])
                val month = GENITIVE_MONTHS[monthKey] ?: continue
                val year = dm.groupValues[3].toIntOrNull() ?: continue
                runCatching { LocalDate.of(year, month, day) }.getOrNull()?.let { dates.add(it) }
            }
            return frac to dates
        }

        private fun mapPiasecznoFraction(hint: String): WasteFraction? {
            val n = EcoHarmonogramClient.normalize(hint)
            return when {
                n.contains("choink") || n.contains("zielon") -> WasteFraction.OZ
                n.contains("gabaryt") -> WasteFraction.WG
                else -> EcoHarmonogramClient.mapFractionName(hint)
            }
        }

        private val defaultClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
