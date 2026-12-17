package pl.modpady.app.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.modpady.app.domain.model.AddressSource
import pl.modpady.app.domain.model.AddressSuggestion
import pl.modpady.app.domain.model.CityProviderType
import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.domain.model.SupportedCity
import pl.modpady.app.domain.model.WasteFraction
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@Serializable
data class BydgoszczStreet(
    val id: String = "",
    val street: String = "",
)

@Serializable
data class BydgoszczAddressPoint(
    val id: String = "",
    val buildingNumber: String = "",
    val buildingType: String = "",
    val name: String? = null,
)

@Serializable
private data class BydgoszczTrashEntry(
    val days: List<String> = emptyList(),
    val type: String = "",
)

@Serializable
private data class BydgoszczMonthSchedule(
    val month: String = "",
    val schedule: List<BydgoszczTrashEntry> = emptyList(),
)

@Serializable
private data class BydgoszczScheduleResponse(
    val id: String = "",
    val year: Int = 2026,
    val street: String = "",
    val buildingNumber: String = "",
    val city: String = "",
    val trashSchedule: List<BydgoszczMonthSchedule> = emptyList(),
)

/**
 * Native HTTP client for ProNatura Bydgoszcz AWS JSON API (`streets` -> `address-points` -> `trash-schedule`).
 */
class BydgoszczProNaturaClient(
    private val http: OkHttpClient = defaultClient,
) {
    private val streetsMutex = Mutex()
    @Volatile
    private var cachedStreets: List<BydgoszczStreet> = emptyList()
    @Volatile
    private var fetchedAtMs: Long = 0L
    private val pointsCache = ConcurrentHashMap<String, List<BydgoszczAddressPoint>>()

    suspend fun prepareCatalog() {
        runCatching { getStreetsCatalog() }
    }

    suspend fun getStreetsCatalog(): List<BydgoszczStreet> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (cachedStreets.isNotEmpty() && now - fetchedAtMs < CATALOG_TTL_MS) {
            return@withContext cachedStreets
        }
        streetsMutex.withLock {
            val recheck = System.currentTimeMillis()
            if (cachedStreets.isNotEmpty() && recheck - fetchedAtMs < CATALOG_TTL_MS) {
                return@withContext cachedStreets
            }
            val raw = getText("$BASE_URL/streets")
            val parsed = json.decodeFromString<List<BydgoszczStreet>>(raw)
            cachedStreets = parsed
            fetchedAtMs = System.currentTimeMillis()
            parsed
        }
    }

    suspend fun searchInCity(rawStreetQuery: String): List<AddressSuggestion> = withContext(Dispatchers.IO) {
        val clean = rawStreetQuery.trim()
        if (clean.length < 2) return@withContext emptyList()

        val stripped = clean
            .replace(Regex("""(?i)\bbydgoszcz[ay]?\b"""), "")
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
        val matchedStreets = streets.mapNotNull { st ->
            val n = EcoHarmonogramClient.normalize(st.street)
            val words = n.split(" ").filter { it.isNotBlank() }
            val score = when {
                n == streetWanted -> 100
                n.startsWith(streetWanted) -> 85
                words.any { it.startsWith(streetWanted) } -> 75
                n.contains(streetWanted) -> 55
                else -> 0
            }
            if (score == 0) null else st to score
        }.sortedWith(compareByDescending<Pair<BydgoszczStreet, Int>> { it.second }.thenBy { it.first.street.length })
            .take(3)

        val out = mutableListOf<AddressSuggestion>()
        for ((street, _) in matchedStreets) {
            val points = fetchPoints(street.id)
            val ranked = if (wantedNum != null) {
                val wn = wantedNum.lowercase()
                points.sortedByDescending { pt ->
                    val bn = pt.buildingNumber.trim().lowercase()
                    when {
                        bn == wn -> 100
                        bn.startsWith(wn) -> 70
                        bn.contains(wn) -> 40
                        else -> 0
                    }
                }.take(4)
            } else {
                points.take(4)
            }
            val prettyStreet = formatDisplayStreet(street.street)
            for (pt in ranked) {
                val num = pt.buildingNumber.trim()
                val line = if (num.isNotBlank()) "$prettyStreet $num" else prettyStreet
                out.add(
                    AddressSuggestion(
                        addressPointId = encodePointId(pt.id),
                        fullName = "$line, Bydgoszcz",
                        streetAddress = line,
                        postalCode = "",
                        district = "Bydgoszcz",
                        source = AddressSource.MUNICIPAL_PORTAL,
                    )
                )
            }
        }
        out.distinctBy { it.addressPointId }.take(8)
    }

    suspend fun fetchSchedule(encodedPointId: String): FetchedSchedule = withContext(Dispatchers.IO) {
        val addressId = decodePointId(encodedPointId)
            ?: throw Warszawa19115Exception("Nieprawidłowy identyfikator adresu dla Bydgoszczy.")
        val raw = getText("$BASE_URL/trash-schedule/$addressId")
        parseScheduleJson(encodedPointId, raw)
    }

    private fun fetchPoints(streetId: String): List<BydgoszczAddressPoint> {
        pointsCache[streetId]?.let { return it }
        val raw = runCatching { getText("$BASE_URL/address-points/$streetId") }.getOrNull().orEmpty()
        if (raw.isBlank()) return emptyList()
        val parsed = runCatching { json.decodeFromString<List<BydgoszczAddressPoint>>(raw) }.getOrDefault(emptyList())
        if (parsed.isNotEmpty()) {
            pointsCache[streetId] = parsed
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
                throw Warszawa19115Exception("Serwis ProNatura Bydgoszcz zwrócił błąd HTTP ${resp.code}.")
            }
            return resp.body?.string().orEmpty().trim()
        }
    }

    companion object {
        private const val BASE_URL = "https://zs5cv4ng75.execute-api.eu-central-1.amazonaws.com/prod"
        private const val USER_AGENT = "mOdpady/1.0"
        private const val CATALOG_TTL_MS = 24L * 60L * 60L * 1000L
        const val CITY_ID = "portal:bydgoszcz"
        const val POINT_PREFIX = "byd:"

        val CITY = SupportedCity(
            id = CITY_ID,
            name = "Bydgoszcz",
            district = "Bydgoszcz",
            province = "Kujawsko-Pomorskie",
            provider = CityProviderType.MUNICIPAL_PORTAL,
            isFeatured = true,
        )

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

        private val POLISH_MONTHS = mapOf(
            "styczen" to 1,
            "luty" to 2,
            "marzec" to 3,
            "kwiecien" to 4,
            "maj" to 5,
            "czerwiec" to 6,
            "lipiec" to 7,
            "sierpien" to 8,
            "wrzesien" to 9,
            "pazdziernik" to 10,
            "listopad" to 11,
            "grudzien" to 12,
        )

        fun isBydgoszczPointId(pointId: String?): Boolean =
            pointId != null && pointId.startsWith(POINT_PREFIX)

        fun encodePointId(addressId: String): String = "$POINT_PREFIX$addressId"

        fun decodePointId(pointId: String): String? =
            if (pointId.startsWith(POINT_PREFIX)) pointId.removePrefix(POINT_PREFIX).takeIf { it.isNotBlank() } else null

        internal fun parseScheduleJson(pointId: String, rawJson: String): FetchedSchedule {
            val parsed = json.decodeFromString<BydgoszczScheduleResponse>(rawJson)
            val pickups = mutableListOf<Triple<LocalDate, WasteFraction, String>>()
            val seen = mutableSetOf<Pair<LocalDate, WasteFraction>>()

            for (monthBlock in parsed.trashSchedule) {
                val monthNum = POLISH_MONTHS[EcoHarmonogramClient.normalize(monthBlock.month)] ?: continue
                for (entry in monthBlock.schedule) {
                    val fraction = EcoHarmonogramClient.mapFractionName(entry.type) ?: continue
                    for (dayToken in entry.days) {
                        val day = dayToken.trim().toIntOrNull() ?: continue
                        val date = runCatching { LocalDate.of(parsed.year, monthNum, day) }.getOrNull() ?: continue
                        if (seen.add(date to fraction)) {
                            pickups.add(Triple(date, fraction, "Z"))
                        }
                    }
                }
            }

            pickups.sortWith(compareBy<Triple<LocalDate, WasteFraction, String>> { it.first }.thenBy { it.second.sortRank })
            val today = LocalDate.now(POLAND_ZONE)
            return FetchedSchedule(
                addressPointId = pointId,
                officialFullName = listOf(parsed.street, parsed.buildingNumber).filter { it.isNotBlank() }.joinToString(" ").takeIf { it.isNotBlank() },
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
