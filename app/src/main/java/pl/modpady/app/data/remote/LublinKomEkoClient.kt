package pl.modpady.app.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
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
data class LublinStreet(
    val id: Int = 0,
    val name: String = "",
    val sector: String = "",
)

/**
 * Native HTTP client for KOM-EKO Lublin (`kom-eko.pl`), covering municipal sectors 1, 2, 5, and 6.
 */
class LublinKomEkoClient(
    private val http: OkHttpClient = defaultClient,
) {
    private val streetsMutex = Mutex()
    @Volatile
    private var cachedStreets: List<LublinStreet> = emptyList()
    @Volatile
    private var fetchedAtMs: Long = 0L
    private val numbersCache = ConcurrentHashMap<Int, List<Pair<String, String>>>()

    suspend fun prepareCatalog() {
        runCatching { getStreetsCatalog() }
    }

    suspend fun getStreetsCatalog(): List<LublinStreet> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (cachedStreets.isNotEmpty() && now - fetchedAtMs < CATALOG_TTL_MS) {
            return@withContext cachedStreets
        }
        streetsMutex.withLock {
            val recheck = System.currentTimeMillis()
            if (cachedStreets.isNotEmpty() && recheck - fetchedAtMs < CATALOG_TTL_MS) {
                return@withContext cachedStreets
            }
            val merged = mutableListOf<LublinStreet>()
            for (sec in SECTORS) {
                val raw = runCatching { getText("$BASE_URL/getStreets?sector=$sec") }.getOrNull().orEmpty()
                if (raw.isBlank()) continue
                val list = runCatching { json.decodeFromString<List<LublinStreet>>(raw) }.getOrDefault(emptyList())
                for (item in list) {
                    val clean = item.name.trim()
                    if (clean.isNotBlank()) {
                        merged.add(item.copy(name = clean, sector = sec))
                    }
                }
            }
            if (merged.isNotEmpty()) {
                cachedStreets = merged
                fetchedAtMs = System.currentTimeMillis()
            }
            merged
        }
    }

    suspend fun searchInCity(rawStreetQuery: String): List<AddressSuggestion> = withContext(Dispatchers.IO) {
        val clean = rawStreetQuery.trim()
        if (clean.length < 2) return@withContext emptyList()

        val stripped = clean
            .replace(Regex("""(?i)\blublin[a-z]*\b"""), "")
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
        val matched = streets.mapNotNull { st ->
            val n = EcoHarmonogramClient.normalize(st.name)
            val words = n.split(" ").filter { it.isNotBlank() }
            val score = when {
                n == streetWanted -> 100
                n.startsWith(streetWanted) -> 85
                words.any { it.startsWith(streetWanted) } -> 75
                n.contains(streetWanted) -> 55
                else -> 0
            }
            if (score == 0) null else st to score
        }.sortedWith(compareByDescending<Pair<LublinStreet, Int>> { it.second }.thenBy { it.first.name.length })
            .take(4)

        val out = mutableListOf<AddressSuggestion>()
        for ((street, _) in matched) {
            val numbers = fetchNumbers(street.id)
            val ranked = if (wantedNum != null) {
                val wn = wantedNum.lowercase()
                numbers.sortedByDescending { (_, label) ->
                    val numOnly = Warszawa19115Client.extractHouseNumber(label)?.lowercase() ?: label.lowercase()
                    when {
                        numOnly == wn -> 100
                        numOnly.startsWith(wn) -> 70
                        numOnly.contains(wn) -> 40
                        else -> 0
                    }
                }.take(4)
            } else {
                numbers.take(4)
            }
            for ((key, fullLabel) in ranked) {
                val prettyLine = formatDisplayStreet(fullLabel)
                out.add(
                    AddressSuggestion(
                        addressPointId = encodePointId(street.sector, street.id, key),
                        fullName = "$prettyLine, Lublin",
                        streetAddress = prettyLine,
                        postalCode = "",
                        district = "Lublin",
                        source = AddressSource.MUNICIPAL_PORTAL,
                    )
                )
            }
        }
        out.distinctBy { it.addressPointId }.take(8)
    }

    suspend fun fetchSchedule(encodedPointId: String): FetchedSchedule = withContext(Dispatchers.IO) {
        val (sector, streetId, buildingKey) = decodePointId(encodedPointId)
            ?: throw Warszawa19115Exception("Nieprawidłowy identyfikator adresu dla Lublina.")

        val url = "$BASE_URL/getGarbageSchedule".toHttpUrl().newBuilder()
            .addQueryParameter("sector", sector)
            .addQueryParameter("street[]", streetId.toString())
            .addQueryParameter("building_number[]", buildingKey)
            .addQueryParameter("schedule_date", "")
            .addQueryParameter("fraction", "")
            .build()

        val html = getText(url.toString())
        parseScheduleHtml(encodedPointId, html)
    }

    private fun fetchNumbers(streetId: Int): List<Pair<String, String>> {
        numbersCache[streetId]?.let { return it }
        val url = "$BASE_URL/getStreetsBuildingNumbers".toHttpUrl().newBuilder()
            .addQueryParameter("streets[]", streetId.toString())
            .build()
        val raw = runCatching { getText(url.toString()) }.getOrNull().orEmpty()
        if (raw.isBlank() || raw == "[]") return emptyList()
        val obj = runCatching { json.decodeFromString<JsonObject>(raw) }.getOrNull() ?: return emptyList()
        val parsed = obj.entries.mapNotNull { (k, v) ->
            val label = runCatching { v.jsonPrimitive.content }.getOrNull()?.trim() ?: return@mapNotNull null
            if (k.isNotBlank() && label.isNotBlank()) k to label else null
        }
        if (parsed.isNotEmpty()) {
            numbersCache[streetId] = parsed
        }
        return parsed
    }

    private fun getText(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw Warszawa19115Exception("Serwis KOM-EKO Lublin zwrócił błąd HTTP ${resp.code}.")
            }
            return resp.body?.string().orEmpty().trim()
        }
    }

    companion object {
        private const val BASE_URL = "https://www.kom-eko.pl"
        private val SECTORS = listOf("a", "b", "e", "f")
        private const val USER_AGENT = "mOdpady/1.0"
        private const val CATALOG_TTL_MS = 24L * 60L * 60L * 1000L
        const val CITY_ID = "portal:lublin"
        const val POINT_PREFIX = "lub:"

        val CITY = SupportedCity(
            id = CITY_ID,
            name = "Lublin",
            district = "Lublin",
            province = "Lubelskie",
            provider = CityProviderType.MUNICIPAL_PORTAL,
            isFeatured = true,
        )

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

        private val ROW_REGEX = Regex("""<tr[^>]*>(.*?)</tr>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val CELL_REGEX = Regex("""<td[^>]*>(.*?)</td>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

        fun isLublinPointId(pointId: String?): Boolean =
            pointId != null && pointId.startsWith(POINT_PREFIX)

        fun encodePointId(sector: String, streetId: Int, buildingKey: String): String {
            val b64 = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(buildingKey.toByteArray(StandardCharsets.UTF_8))
            return "$POINT_PREFIX$sector:$streetId:$b64"
        }

        fun decodePointId(pointId: String): Triple<String, Int, String>? {
            if (!pointId.startsWith(POINT_PREFIX)) return null
            val parts = pointId.removePrefix(POINT_PREFIX).split(":")
            if (parts.size != 3) return null
            val stId = parts[1].toIntOrNull() ?: return null
            return runCatching {
                val bKey = String(Base64.getUrlDecoder().decode(parts[2]), StandardCharsets.UTF_8)
                Triple(parts[0], stId, bKey)
            }.getOrNull()
        }

        internal fun parseScheduleHtml(pointId: String, html: String): FetchedSchedule {
            val pickups = mutableListOf<Triple<LocalDate, WasteFraction, String>>()
            val seen = mutableSetOf<Pair<LocalDate, WasteFraction>>()

            for (rowMatch in ROW_REGEX.findAll(html)) {
                val cells = CELL_REGEX.findAll(rowMatch.groupValues[1])
                    .map { it.groupValues[1].replace(Regex("<[^>]+>"), " ").trim() }
                    .toList()
                if (cells.size < 5) continue
                val fraction = EcoHarmonogramClient.mapFractionName(cells[3]) ?: continue
                val date = runCatching { LocalDate.parse(cells[4].trim()) }.getOrNull() ?: continue
                if (seen.add(date to fraction)) {
                    pickups.add(Triple(date, fraction, "Z"))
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

        private fun formatDisplayStreet(raw: String): String =
            raw.lowercase(java.util.Locale("pl", "PL"))
                .split(" ")
                .joinToString(" ") { w ->
                    w.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase(java.util.Locale("pl", "PL")) else ch.toString() }
                }

        private val defaultClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
