package pl.modpady.app.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.modpady.app.domain.model.AddressSource
import pl.modpady.app.domain.model.AddressSuggestion
import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.domain.model.WasteFraction
import pl.modpady.app.i18n.AppStringsRepository
import pl.modpady.app.i18n.fmt
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class WroclawStreetOption(
    val id: String,
    val label: String,
    val cleanName: String,
)

/**
 * Native HTTP client for Ekosystem Wrocław (`ekosystem.wroc.pl`),
 * covering all 2,272 Wrocław streets with official ISO pickup dates and waste fractions.
 */
class WroclawEkosystemClient(
    private val http: OkHttpClient = defaultClient,
) {
    private val streetsMutex = Mutex()
    @Volatile
    private var cachedStreets: List<WroclawStreetOption> = emptyList()
    @Volatile
    private var streetsFetchedAtMs: Long = 0L
    private val numbersCache = ConcurrentHashMap<String, List<Pair<String, String>>>()

    suspend fun prepareCatalog() {
        runCatching { getStreetsCatalog() }
    }

    suspend fun getStreetsCatalog(): List<WroclawStreetOption> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (cachedStreets.isNotEmpty() && now - streetsFetchedAtMs < CATALOG_TTL_MS) {
            return@withContext cachedStreets
        }
        streetsMutex.withLock {
            val recheck = System.currentTimeMillis()
            if (cachedStreets.isNotEmpty() && recheck - streetsFetchedAtMs < CATALOG_TTL_MS) {
                return@withContext cachedStreets
            }
            val req = Request.Builder()
                .url(SCHEDULE_PAGE_URL)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            val html = http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw Warszawa19115Exception(
                        AppStringsRepository.current.syncAndErrors.errorWroclawHttp.fmt("code" to resp.code)
                    )
                }
                resp.body?.string().orEmpty()
            }
            val parsed = parseStreetOptionsFromHtml(html)
            cachedStreets = parsed
            streetsFetchedAtMs = System.currentTimeMillis()
            parsed
        }
    }

    /**
     * Searches Wrocław addresses when query starts with "Wrocław"/"Wroclaw" or uses a Wrocław postal code (50-..54-).
     */
    suspend fun searchAddress(rawQuery: String): List<AddressSuggestion> = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        val norm = EcoHarmonogramClient.normalize(query)
        val isWroclawQuery = norm.startsWith("wroclaw") ||
            norm.contains(" wroclaw") ||
            Regex("""\b5[0-4]-\d{3}\b""").containsMatchIn(query)
        if (!isWroclawQuery) return@withContext emptyList()

        searchInCity(query)
    }

    /**
     * Searches Wrocław streets directly without requiring the "Wrocław" prefix in the query.
     */
    suspend fun searchInCity(rawStreetQuery: String): List<AddressSuggestion> = withContext(Dispatchers.IO) {
        val stripped = rawStreetQuery
            .trim()
            .replace(Regex("""(?i)\bwroc[łl]aw\b"""), "")
            .replace(Regex("""\b5[0-4]-\d{3}\b"""), "")
            .replace(Regex("""^\s*(ul\.|ulica|al\.|aleja|pl\.|plac|os\.|osiedle|skwer)\s+""", RegexOption.IGNORE_CASE), "")
            .replace(",", " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (stripped.length < 2) return@withContext emptyList()

        val wantedNum = Warszawa19115Client.extractHouseNumber(stripped)
        val streetWanted = stripped.replace(Regex("""\s+\d+[a-zA-Z]?(/\d+[a-zA-Z]?)?$"""), "").trim()
        val normStreetWanted = EcoHarmonogramClient.normalize(streetWanted)
        if (normStreetWanted.length < 2) return@withContext emptyList()

        val streets = runCatching { getStreetsCatalog() }.getOrDefault(emptyList())
        val matchedStreets = streets.mapNotNull { st ->
            val n = EcoHarmonogramClient.normalize(st.cleanName)
            val words = n.split(" ").filter { it.isNotBlank() }
            val score = when {
                n == normStreetWanted -> 100
                n.startsWith(normStreetWanted) -> 85
                words.any { it.startsWith(normStreetWanted) } -> 75
                n.contains(normStreetWanted) -> 60
                else -> 0
            }
            if (score == 0) null else st to score
        }.sortedWith(compareByDescending<Pair<WroclawStreetOption, Int>> { it.second }.thenBy { it.first.cleanName.length })
            .take(3)

        val out = mutableListOf<AddressSuggestion>()
        for ((streetOpt, _) in matchedStreets) {
            val numbers = runCatching { fetchNumbersForStreet(streetOpt.id) }.getOrDefault(emptyList())
            val rankedNums = if (wantedNum != null) {
                val wn = wantedNum.lowercase()
                numbers.sortedByDescending { (_, label) ->
                    val ln = label.trim().lowercase()
                    when {
                        ln == wn -> 100
                        ln.startsWith(wn) -> 60
                        else -> 0
                    }
                }.filter { (_, label) ->
                    label.trim().lowercase().startsWith(wn) || label.trim().lowercase() == wn
                }.ifEmpty { numbers.take(3) }
            } else {
                numbers.take(4)
            }

            for ((numId, numLabel) in rankedNums.take(5)) {
                val addr = "${streetOpt.cleanName} ${numLabel.trim()}"
                out.add(
                    AddressSuggestion(
                        addressPointId = encodePointId(numId),
                        fullName = "$addr, Wrocław",
                        streetAddress = addr,
                        postalCode = "",
                        district = "Wrocław",
                        source = AddressSource.WROCLAW_EKOSYSTEM,
                    )
                )
            }
        }
        out.take(8)
    }

    suspend fun fetchSchedule(encodedPointId: String): FetchedSchedule = withContext(Dispatchers.IO) {
        val err = AppStringsRepository.current.syncAndErrors
        val numberId = decodePointId(encodedPointId)
            ?: throw Warszawa19115Exception(err.errorWroclawInvalidId)

        val body = FormBody.Builder()
            .add("action", "waste_disposal_form_get_schedule")
            .add("id_numeru", numberId)
            .build()
        val req = Request.Builder()
            .url(AJAX_URL)
            .header("User-Agent", USER_AGENT)
            .post(body)
            .build()
        val raw = http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw Warszawa19115Exception(err.errorWroclawFetchHttp.fmt("code" to resp.code))
            }
            resp.body?.string().orEmpty()
        }

        val parsed = parseScheduleResponse(encodedPointId, raw)
        if (parsed.pickups.isEmpty()) {
            throw Warszawa19115Exception(err.errorWroclawEmptyPickups)
        }
        parsed
    }

    private fun fetchNumbersForStreet(streetId: String): List<Pair<String, String>> {
        numbersCache[streetId]?.let { return it }
        val body = FormBody.Builder()
            .add("action", "waste_disposal_form_get_street_numbers")
            .add("id_ulicy", streetId)
            .build()
        val req = Request.Builder()
            .url(AJAX_URL)
            .header("User-Agent", USER_AGENT)
            .post(body)
            .build()
        val raw = http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            resp.body?.string().orEmpty()
        }
        val parsed = OPTION_REGEX.findAll(raw).map { m ->
            m.groupValues[1] to m.groupValues[2].trim()
        }.toList()
        if (parsed.isNotEmpty()) {
            numbersCache[streetId] = parsed
        }
        return parsed
    }

    companion object {
        private const val SCHEDULE_PAGE_URL = "https://ekosystem.wroc.pl/gospodarowanie-odpadami/harmonogram-wywozu-odpadow/"
        private const val AJAX_URL = "https://ekosystem.wroc.pl/wp-admin/admin-ajax.php"
        private const val USER_AGENT = "mOdpady/1.0"
        private const val CATALOG_TTL_MS = 24L * 60L * 60L * 1000L
        const val POINT_PREFIX = "wroclaw:"

        private val OPTION_REGEX = Regex("""<option[^>]*value=["'](\d+)["'][^>]*>([^<]+)</option>""")
        private val KIEDY_REGEX = Regex("""kiedy_(\d+)=(\d{4}-\d{2}-\d{2})""")
        private val CO_REGEX = Regex("""co_(\d+)=([^&"'\\<\s]+)""")

        fun isWroclawPointId(pointId: String?): Boolean =
            pointId != null && pointId.startsWith(POINT_PREFIX)

        fun encodePointId(numberId: String): String = "$POINT_PREFIX$numberId"

        fun decodePointId(pointId: String): String? =
            if (pointId.startsWith(POINT_PREFIX)) pointId.removePrefix(POINT_PREFIX).takeIf { it.isNotBlank() } else null

        internal fun parseStreetOptionsFromHtml(html: String): List<WroclawStreetOption> =
            OPTION_REGEX.findAll(html).mapNotNull { m ->
                val id = m.groupValues[1]
                val rawLabel = m.groupValues[2].trim()
                if (rawLabel.isBlank() || rawLabel.startsWith("Wybierz", ignoreCase = true)) return@mapNotNull null
                val cleanName = rawLabel
                    .replace(Regex(""",\s*(ul\.|al\.|pl\.|os\.|skwer|bulw\.|rondo)$""", RegexOption.IGNORE_CASE), "")
                    .trim()
                WroclawStreetOption(id = id, label = rawLabel, cleanName = cleanName)
            }.toList()

        fun parseScheduleResponse(pointId: String, rawJson: String): FetchedSchedule {
            val unescaped = rawJson
                .replace("\\/", "/")
                .replace("&#038;", "&")
                .replace("&amp;", "&")

            val datesByIdx = mutableMapOf<String, LocalDate>()
            for (m in KIEDY_REGEX.findAll(unescaped)) {
                val date = runCatching { LocalDate.parse(m.groupValues[2]) }.getOrNull() ?: continue
                datesByIdx[m.groupValues[1]] = date
            }

            val pickups = mutableListOf<Triple<LocalDate, WasteFraction, String>>()
            val seen = mutableSetOf<Pair<LocalDate, WasteFraction>>()
            for (m in CO_REGEX.findAll(unescaped)) {
                val idx = m.groupValues[1]
                val date = datesByIdx[idx] ?: continue
                val fraction = EcoHarmonogramClient.mapFractionName(m.groupValues[2]) ?: continue
                if (seen.add(date to fraction)) {
                    pickups.add(Triple(date, fraction, "Z"))
                }
            }

            pickups.sortWith(compareBy<Triple<LocalDate, WasteFraction, String>> { it.first }.thenBy { it.second.sortRank })
            val today = LocalDate.now(POLAND_ZONE)
            val horizonStart = pickups.minOfOrNull { it.first } ?: today
            val horizonEnd = pickups.maxOfOrNull { it.first } ?: today.plusMonths(3)

            return FetchedSchedule(
                addressPointId = pointId,
                officialFullName = null,
                pickups = pickups,
                onDemandFractions = emptyList(),
                horizonStart = horizonStart,
                horizonEnd = horizonEnd,
                usedPdf = false,
            )
        }

        private val defaultClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
