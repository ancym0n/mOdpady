package pl.modpady.app.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.modpady.app.domain.model.AddressSource
import pl.modpady.app.domain.model.AddressSuggestion
import pl.modpady.app.domain.model.CityProviderType
import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.domain.model.SupportedCity
import pl.modpady.app.domain.model.WasteFraction
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@Serializable
private data class TorunOption(
    val pk: kotlinx.serialization.json.JsonElement? = null,
    val nazwa: String = "",
)

/**
 * Native HTTP client for MPO Toruń (`harmonogramy-mpo.mga.com.pl`).
 */
class TorunMpoClient(
    private val http: OkHttpClient = defaultClient(),
) {
    private val streetsMutex = Mutex()
    @Volatile
    private var cachedStreets: List<Pair<String, String>> = emptyList()
    @Volatile
    private var fetchedAtMs: Long = 0L
    private val numbersCache = ConcurrentHashMap<String, List<String>>()

    suspend fun prepareCatalog() {
        runCatching { getStreetsCatalog() }
    }

    suspend fun getStreetsCatalog(): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (cachedStreets.isNotEmpty() && now - fetchedAtMs < CATALOG_TTL_MS) {
            return@withContext cachedStreets
        }
        streetsMutex.withLock {
            val recheck = System.currentTimeMillis()
            if (cachedStreets.isNotEmpty() && recheck - fetchedAtMs < CATALOG_TTL_MS) {
                return@withContext cachedStreets
            }
            val raw = getText("$BASE_URL/ajax/ulice/?miasto_pk=$TORUN_CITY_PK")
            val parsed = parseOptionList(raw).filter { it.first.isNotBlank() && it.second != "---" }
            cachedStreets = parsed
            fetchedAtMs = System.currentTimeMillis()
            parsed
        }
    }

    suspend fun searchInCity(rawStreetQuery: String): List<AddressSuggestion> = withContext(Dispatchers.IO) {
        val clean = rawStreetQuery.trim()
        if (clean.length < 2) return@withContext emptyList()

        val stripped = clean
            .replace(Regex("""(?i)\btoru[ńn][a-z]*\b"""), "")
            .replace(Regex("""^\s*(ul\.|ulica|al\.|aleja|pl\.|plac|os\.|osiedle)\s+""", RegexOption.IGNORE_CASE), "")
            .replace(",", " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val wantedNum = Warszawa19115Client.extractHouseNumber(stripped)
        val streetWanted = EcoHarmonogramClient.normalize(
            stripped.replace(Regex("""\s+\d+[a-zA-Z]?(/\d+[a-zA-Z]?)?$"""), "").trim().ifBlank { stripped }
        )
        if (streetWanted.length < 2) return@withContext emptyList()

        val streets = runCatching { getStreetsCatalog() }.getOrDefault(emptyList())
        val matched = streets.mapNotNull { (pk, name) ->
            val n = EcoHarmonogramClient.normalize(name)
            val words = n.split(" ").filter { it.isNotBlank() }
            val score = when {
                n == streetWanted -> 100
                n.startsWith(streetWanted) -> 85
                words.any { it.startsWith(streetWanted) } -> 75
                n.contains(streetWanted) -> 55
                else -> 0
            }
            if (score == 0) null else Triple(pk, name, score)
        }.sortedWith(compareByDescending<Triple<String, String, Int>> { it.third }.thenBy { it.second.length })
            .take(3)

        val out = mutableListOf<AddressSuggestion>()
        for ((pk, streetName, _) in matched) {
            val numbers = fetchNumbers(pk)
            val ranked = if (wantedNum != null) {
                val wn = wantedNum.lowercase()
                numbers.sortedByDescending { num ->
                    val ln = num.lowercase()
                    when {
                        ln == wn -> 100
                        ln.startsWith(wn) -> 70
                        ln.contains(wn) -> 40
                        else -> 0
                    }
                }.take(4)
            } else {
                numbers.take(4)
            }
            for (num in ranked) {
                val line = "$streetName $num"
                out.add(
                    AddressSuggestion(
                        addressPointId = encodePointId(pk, num),
                        fullName = "$line, Toruń",
                        streetAddress = line,
                        postalCode = "",
                        district = "Toruń",
                        source = AddressSource.MUNICIPAL_PORTAL,
                    )
                )
            }
        }
        out.distinctBy { it.addressPointId }.take(8)
    }

    suspend fun fetchSchedule(encodedPointId: String): FetchedSchedule = withContext(Dispatchers.IO) {
        val (ulicaPk, nrDomu) = decodePointId(encodedPointId)
            ?: throw Warszawa19115Exception("Nieprawidłowy identyfikator adresu dla Torunia.")

        val formHtml = getText("$BASE_URL/")
        val csrfToken = CSRF_REGEX.find(formHtml)?.groupValues?.getOrNull(1)
            ?: throw Warszawa19115Exception("Nie udało się odczytać sesji z serwisu MPO Toruń.")

        val formBody = FormBody.Builder()
            .add("csrfmiddlewaretoken", csrfToken)
            .add("miasto", TORUN_CITY_PK)
            .add("ulica", ulicaPk)
            .add("nr_domu", nrDomu)
            .build()
        val req = Request.Builder()
            .url("$BASE_URL/")
            .header("User-Agent", USER_AGENT)
            .header("Referer", "$BASE_URL/")
            .post(formBody)
            .build()
        val resultHtml = http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw Warszawa19115Exception("Serwis MPO Toruń zwrócił błąd HTTP ${resp.code}.")
            }
            resp.body?.string().orEmpty()
        }
        parseScheduleHtml(encodedPointId, resultHtml)
    }

    private fun fetchNumbers(ulicaPk: String): List<String> {
        numbersCache[ulicaPk]?.let { return it }
        val raw = runCatching { getText("$BASE_URL/ajax/nr_domu/?miasto_pk=$TORUN_CITY_PK&ulica_pk=$ulicaPk") }.getOrNull().orEmpty()
        if (raw.isBlank()) return emptyList()
        val parsed = parseOptionList(raw).mapNotNull { (pk, label) ->
            val v = pk.ifBlank { label }.trim()
            v.takeIf { it.isNotBlank() && it != "---" }
        }
        if (parsed.isNotEmpty()) {
            numbersCache[ulicaPk] = parsed
        }
        return parsed
    }

    private fun parseOptionList(rawJson: String): List<Pair<String, String>> {
        val list = runCatching { json.decodeFromString<List<TorunOption>>(rawJson) }.getOrDefault(emptyList())
        return list.map { opt ->
            val pkStr = opt.pk?.toString()?.trim('"').orEmpty()
            pkStr to opt.nazwa.trim()
        }
    }

    private fun getText(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw Warszawa19115Exception("Serwis MPO Toruń zwrócił błąd HTTP ${resp.code}.")
            }
            return resp.body?.string().orEmpty()
        }
    }

    companion object {
        private const val BASE_URL = "https://harmonogramy-mpo.mga.com.pl"
        private const val TORUN_CITY_PK = "49"
        private const val USER_AGENT = "mOdpady/1.0"
        private const val CATALOG_TTL_MS = 24L * 60L * 60L * 1000L
        const val CITY_ID = "portal:torun"
        const val POINT_PREFIX = "tor:"

        val CITY = SupportedCity(
            id = CITY_ID,
            name = "Toruń",
            district = "Toruń",
            province = "Kujawsko-Pomorskie",
            provider = CityProviderType.MUNICIPAL_PORTAL,
            isFeatured = true,
        )

        private val CSRF_REGEX = Regex("""name=['"]csrfmiddlewaretoken['"]\s+value=['"]([^'"]+)['"]""")
        private val TAB_LINK_REGEX = Regex("""<a[^>]+href=["']#([a-z0-9_-]+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val TAB_PANE_REGEX = Regex("""<div\b([^>]*\btab-pane\b[^>]*)>((?:(?!<div\b[^>]*\btab-pane\b).)*?)</table>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val TAB_ID_ATTR_REGEX = Regex("""\bid=["']([a-z0-9_-]+)["']""", RegexOption.IGNORE_CASE)
        private val DATE_REGEX = Regex("""\b(\d{4}-\d{2}-\d{2})\b""")

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

        fun isTorunPointId(pointId: String?): Boolean =
            pointId != null && pointId.startsWith(POINT_PREFIX)

        fun encodePointId(ulicaPk: String, nrDomu: String): String {
            val b64 = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(nrDomu.toByteArray(StandardCharsets.UTF_8))
            return "$POINT_PREFIX$ulicaPk:$b64"
        }

        fun decodePointId(pointId: String): Pair<String, String>? {
            if (!pointId.startsWith(POINT_PREFIX)) return null
            val parts = pointId.removePrefix(POINT_PREFIX).split(":")
            if (parts.size != 2) return null
            return runCatching {
                parts[0] to String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
            }.getOrNull()
        }

        internal fun parseScheduleHtml(pointId: String, html: String): FetchedSchedule {
            val labelsByTab = mutableMapOf<String, String>()
            for (m in TAB_LINK_REGEX.findAll(html)) {
                val id = m.groupValues[1].lowercase()
                val label = m.groupValues[2].replace(Regex("<[^>]+>"), " ").trim()
                if (label.isNotBlank()) labelsByTab[id] = label
            }

            val pickups = mutableListOf<Triple<LocalDate, WasteFraction, String>>()
            val seen = mutableSetOf<Pair<LocalDate, WasteFraction>>()

            for (m in TAB_PANE_REGEX.findAll(html)) {
                val attrs = m.groupValues[1]
                val tabId = TAB_ID_ATTR_REGEX.find(attrs)?.groupValues?.getOrNull(1)?.lowercase() ?: continue
                val fraction = mapTabFraction(tabId, labelsByTab[tabId].orEmpty()) ?: continue
                val tableBody = m.groupValues[2]
                for (dm in DATE_REGEX.findAll(tableBody)) {
                    val date = runCatching { LocalDate.parse(dm.groupValues[1]) }.getOrNull() ?: continue
                    if (seen.add(date to fraction)) {
                        pickups.add(Triple(date, fraction, "Z"))
                    }
                }
            }

            pickups.sortWith(compareBy<Triple<LocalDate, WasteFraction, String>> { it.first }.thenBy { it.second.sortRank })
            val today = LocalDate.now(POLAND_ZONE)
            return FetchedSchedule(
                addressPointId = pointId,
                officialFullName = null,
                pickups = pickups,
                onDemandFractions = emptyList(),
                horizonStart = pickups.minOfOrNull { it.first } ?: today,
                horizonEnd = pickups.maxOfOrNull { it.first } ?: today.plusMonths(3),
                usedPdf = false,
            )
        }

        private fun mapTabFraction(tabId: String, tabLabel: String): WasteFraction? {
            return when (tabId) {
                "ko", "zm" -> WasteFraction.ZM
                "bi" -> WasteFraction.BK
                "tw" -> WasteFraction.MT
                "pa" -> WasteFraction.OP
                "sz" -> WasteFraction.OS
                "oz", "zi" -> WasteFraction.OZ
                "wg", "ga" -> WasteFraction.WG
                else -> EcoHarmonogramClient.mapFractionName(tabLabel)
            }
        }

        private fun defaultClient(): OkHttpClient {
            val store = ConcurrentHashMap<String, List<Cookie>>()
            val jar = object : CookieJar {
                override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                    store.compute(url.host) { _, existing ->
                        val map = existing?.toMutableMapOrEmpty() ?: mutableMapOf()
                        for (c in cookies) map[c.name] = c
                        map.values.toList()
                    }
                }
                override fun loadForRequest(url: HttpUrl): List<Cookie> =
                    store[url.host].orEmpty()
            }
            return OkHttpClient.Builder()
                .cookieJar(jar)
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()
        }

        private fun List<Cookie>.toMutableMapOrEmpty(): MutableMap<String, Cookie> =
            associateByTo(mutableMapOf()) { it.name }
    }
}
