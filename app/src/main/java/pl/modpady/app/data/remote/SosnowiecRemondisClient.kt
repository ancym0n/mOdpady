package pl.modpady.app.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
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
private data class RemondisYear(
    val id: String = "",
    val value: String = "",
)

@Serializable
private data class RemondisStreet(
    val id: Int = 0,
    val value: String = "",
)

@Serializable
private data class RemondisNumber(
    val id: String = "",
    val value: String = "",
    val token: String = "",
)

@Serializable
private data class RemondisReportResponse(
    val status: String = "",
    val filePath: String = "",
)

/**
 * Native HTTP client for Remondis Sosnowiec (`mksi-sosnowiec.remondis.pl/harmonogram`).
 */
class SosnowiecRemondisClient(
    private val http: OkHttpClient = defaultClient,
) {
    private val streetsMutex = Mutex()
    @Volatile
    private var cachedStreets: List<RemondisStreet> = emptyList()
    @Volatile
    private var streetsFetchedAtMs: Long = 0L
    private val numbersCache = ConcurrentHashMap<Int, List<RemondisNumber>>()

    suspend fun prepareCatalog() {
        runCatching { getStreetsCatalog() }
    }

    private suspend fun getStreetsCatalog(): List<RemondisStreet> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (cachedStreets.isNotEmpty() && now - streetsFetchedAtMs < CATALOG_TTL_MS) {
            return@withContext cachedStreets
        }
        streetsMutex.withLock {
            val recheck = System.currentTimeMillis()
            if (cachedStreets.isNotEmpty() && recheck - streetsFetchedAtMs < CATALOG_TTL_MS) {
                return@withContext cachedStreets
            }
            val raw = getText("$BASE_URL/addresses/streets/$CITY_ID_NUM")
            val parsed = json.decodeFromString<List<RemondisStreet>>(raw)
            cachedStreets = parsed
            streetsFetchedAtMs = System.currentTimeMillis()
            parsed
        }
    }

    suspend fun searchInCity(rawStreetQuery: String): List<AddressSuggestion> = withContext(Dispatchers.IO) {
        val clean = rawStreetQuery.trim()
        if (clean.length < 2) return@withContext emptyList()

        val stripped = clean
            .replace(Regex("""(?i)\bsosnow[a-zćłóśźż]+\b"""), "")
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
            val n = EcoHarmonogramClient.normalize(st.value)
            val words = n.split(" ").filter { it.isNotBlank() }
            val score = when {
                n == streetWanted -> 100
                n.startsWith(streetWanted) -> 85
                words.any { it.startsWith(streetWanted) } -> 75
                n.contains(streetWanted) -> 55
                else -> 0
            }
            if (score == 0) null else st to score
        }.sortedWith(compareByDescending<Pair<RemondisStreet, Int>> { it.second }.thenBy { it.first.value.length })
            .take(3)

        val out = mutableListOf<AddressSuggestion>()
        for ((street, _) in matched) {
            val numbers = fetchNumbers(street.id)
            val ranked = if (wantedNum != null) {
                val wn = wantedNum.lowercase()
                numbers.sortedByDescending { num ->
                    val ln = num.value.trim().lowercase()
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
            val prettyStreet = formatDisplayStreet(street.value)
            for (num in ranked) {
                val line = "$prettyStreet ${num.value.trim()}"
                out.add(
                    AddressSuggestion(
                        addressPointId = encodePointId(street.id, num.id),
                        fullName = "$line, Sosnowiec",
                        streetAddress = line,
                        postalCode = "",
                        district = "Sosnowiec",
                        source = AddressSource.MUNICIPAL_PORTAL,
                    )
                )
            }
        }
        out.distinctBy { it.addressPointId }.take(8)
    }

    suspend fun fetchSchedule(encodedPointId: String): FetchedSchedule = withContext(Dispatchers.IO) {
        val (streetId, numberId) = decodePointId(encodedPointId)
            ?: throw Warszawa19115Exception("Nieprawidłowy identyfikator adresu dla Sosnowca.")

        val yearsRaw = getText("$BASE_URL/years")
        val years = json.decodeFromString<List<RemondisYear>>(yearsRaw)
        val today = LocalDate.now(POLAND_ZONE)
        val activeYear = years.firstOrNull { it.value.trim() == today.year.toString() }
            ?: years.firstOrNull()
            ?: throw Warszawa19115Exception("Brak aktywnego roku harmonogramu dla Sosnowca.")

        val numbers = fetchNumbers(streetId, forceRefresh = true)
        val numEntry = numbers.firstOrNull { it.id == numberId }
            ?: throw Warszawa19115Exception("Nie znaleziono numeru posesji w bazie Sosnowca.")

        val url = "$BASE_URL/reports".toHttpUrl().newBuilder()
            .addQueryParameter("type", "html")
            .addQueryParameter("id", numEntry.id)
            .addQueryParameter("responseType", "json")
            .addQueryParameter("token", numEntry.token)
            .addQueryParameter("yearId", activeYear.id)
            .build()
        val reportMetaRaw = getText(url.toString())
        val reportMeta = json.decodeFromString<RemondisReportResponse>(reportMetaRaw)
        val rawPath = reportMeta.filePath.trim()
        if (rawPath.isBlank()) {
            throw Warszawa19115Exception("Serwis Sosnowca nie zwrócił tabeli harmonogramu.")
        }
        val reportUrl = if (rawPath.startsWith("http://", ignoreCase = true) || rawPath.startsWith("https://", ignoreCase = true)) {
            rawPath
        } else {
            BASE_URL.toHttpUrl().resolve(rawPath)?.toString()
                ?: throw Warszawa19115Exception("Nieprawidłowy adres raportu dla Sosnowca.")
        }

        val html = getText(reportUrl)
        val yearInt = activeYear.value.trim().toIntOrNull() ?: today.year
        parseReportHtml(encodedPointId, html, yearInt)
    }

    private fun fetchNumbers(streetId: Int, forceRefresh: Boolean = false): List<RemondisNumber> {
        if (!forceRefresh) {
            numbersCache[streetId]?.let { return it }
        }
        val raw = runCatching { getText("$BASE_URL/addresses/numbers/$CITY_ID_NUM/$streetId") }.getOrNull().orEmpty()
        if (raw.isBlank()) return emptyList()
        val parsed = runCatching { json.decodeFromString<List<RemondisNumber>>(raw) }.getOrDefault(emptyList())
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
                throw Warszawa19115Exception("Serwis Remondis Sosnowiec zwrócił błąd HTTP ${resp.code}.")
            }
            return resp.body?.string().orEmpty()
        }
    }

    companion object {
        private const val BASE_URL = "https://mksi-sosnowiec.remondis.pl/harmonogram"
        private const val CITY_ID_NUM = 72
        private const val USER_AGENT = "mOdpady/1.0"
        private const val CATALOG_TTL_MS = 12L * 60L * 60L * 1000L
        const val CITY_ID = "portal:sosnowiec"
        const val POINT_PREFIX = "sos:"

        val CITY = SupportedCity(
            id = CITY_ID,
            name = "Sosnowiec",
            district = "Sosnowiec",
            province = "Śląskie",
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

        private val TABLE_TEMPLATE_REGEX = Regex("""<div class="tableTemplate"[^>]*>(.*?)</div>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val THEAD_TH_REGEX = Regex("""<th[^>]*>(.*?)</th>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val TR_REGEX = Regex("""<tr[^>]*>(.*?)</tr>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val TD_REGEX = Regex("""<td[^>]*>(.*?)</td>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

        fun isSosnowiecPointId(pointId: String?): Boolean =
            pointId != null && pointId.startsWith(POINT_PREFIX)

        fun encodePointId(streetId: Int, numberId: String): String = "$POINT_PREFIX$streetId:$numberId"

        fun decodePointId(pointId: String): Pair<Int, String>? {
            if (!pointId.startsWith(POINT_PREFIX)) return null
            val parts = pointId.removePrefix(POINT_PREFIX).split(":")
            if (parts.size != 2) return null
            val stId = parts[0].toIntOrNull() ?: return null
            val numId = parts[1].takeIf { it.isNotBlank() } ?: return null
            return stId to numId
        }

        internal fun parseReportHtml(pointId: String, html: String, fallbackYear: Int): FetchedSchedule {
            val tableHtml = TABLE_TEMPLATE_REGEX.find(html)?.groupValues?.getOrNull(1) ?: html
            val yearInTitle = Regex("""\b(20\d{2})\s*roku""").find(tableHtml)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: fallbackYear

            val theadEnd = tableHtml.indexOf("</thead>", ignoreCase = true).takeIf { it >= 0 } ?: tableHtml.length
            val headRows = TR_REGEX.findAll(tableHtml.substring(0, theadEnd)).toList()
            val colHeadersRaw = if (headRows.isNotEmpty()) {
                THEAD_TH_REGEX.findAll(headRows.last().groupValues[1])
                    .map { it.groupValues[1].replace(Regex("<[^>]+>"), " ").trim() }
                    .toList()
            } else {
                emptyList()
            }

            val pickups = mutableListOf<Triple<LocalDate, WasteFraction, String>>()
            val seen = mutableSetOf<Pair<LocalDate, WasteFraction>>()

            val tbodyStart = tableHtml.indexOf("<tbody", ignoreCase = true).takeIf { it >= 0 } ?: theadEnd
            for (rowMatch in TR_REGEX.findAll(tableHtml.substring(tbodyStart))) {
                val cells = TD_REGEX.findAll(rowMatch.groupValues[1])
                    .map { it.groupValues[1].replace(Regex("<[^>]+>"), " ").trim() }
                    .toList()
                if (cells.size < 2) continue
                val monthNum = POLISH_MONTHS[EcoHarmonogramClient.normalize(cells[0])] ?: continue
                for (colIdx in 1 until minOf(cells.size, colHeadersRaw.size)) {
                    val headerText = colHeadersRaw[colIdx]
                    if (headerText.contains("dez", ignoreCase = true)) continue
                    val fraction = EcoHarmonogramClient.mapFractionName(headerText) ?: continue
                    val dayTokens = cells[colIdx].split(',', ';', ' ').mapNotNull { it.trim().toIntOrNull() }
                    for (day in dayTokens) {
                        val date = runCatching { LocalDate.of(yearInTitle, monthNum, day) }.getOrNull() ?: continue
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
