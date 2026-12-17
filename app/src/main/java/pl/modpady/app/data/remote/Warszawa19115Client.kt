package pl.modpady.app.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.modpady.app.domain.model.AddressSuggestion
import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.domain.model.WasteFraction
import pl.modpady.app.i18n.AppStringsRepository
import pl.modpady.app.i18n.fmt
import java.io.IOException
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class FetchedSchedule(
    val addressPointId: String,
    val officialFullName: String?,
    val pickups: List<Triple<LocalDate, WasteFraction, String>>, // (date, fraction, "Z" | "NZ")
    val onDemandFractions: List<WasteFraction>,
    val horizonStart: LocalDate,
    val horizonEnd: LocalDate,
    val usedPdf: Boolean,
    val warning: String? = null,
)

class Warszawa19115Exception(val userMessage: String, cause: Throwable? = null) :
    Exception(userMessage, cause)

@Serializable
private data class RawAutocompleteItem(
    @SerialName("fullName") val fullName: String,
    @SerialName("addressPointId") val addressPointId: String,
)

@Serializable
private data class RawFraction(
    @SerialName("id_frakcja") val idFrakcja: String,
)

@Serializable
private data class RawScheduleEntry(
    val data: String? = null,
    val frakcja: RawFraction,
)

@Serializable
private data class RawAjaxGroup(
    val typn: String? = null,
    @SerialName("harmonogramy") val harmonogramy: List<RawScheduleEntry> = emptyList(),
    @SerialName("harmonogramyZ") val harmonogramyZ: List<RawScheduleEntry> = emptyList(),
    @SerialName("harmonogramyN") val harmonogramyN: List<RawScheduleEntry> = emptyList(),
)

@Serializable
private data class RawStatusResponse(
    val status: String? = null,
    val message: String? = null,
    val detail: String? = null,
    val url: String? = null,
)

@Serializable
private data class NominatimItem(
    val lat: String,
    val lon: String,
)

private class InMemoryCookieJar : CookieJar {
    private val store = ConcurrentHashMap<String, MutableList<Cookie>>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val list = store.getOrPut(url.host) { mutableListOf() }
        synchronized(list) {
            for (cookie in cookies) {
                list.removeAll { it.name == cookie.name && it.path == cookie.path }
                list.add(cookie)
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        val list = store[url.host] ?: return emptyList()
        synchronized(list) {
            list.removeAll { it.expiresAt < now }
            return list.filter { it.matches(url) }
        }
    }

    fun clear() = store.clear()
}

private data class PortletEndpoints(
    val ajaxUrl: String,
    val autocompleteUrl: String,
    val downloadUrl: String,
    val generateUrl: String,
    val namespace: String,
    val checkApiUrl: String,
    val createdAtMs: Long = System.currentTimeMillis(),
)

/**
 * Lightweight OkHttp client for Warszawa 19115 waste pickup schedules.
 * Thread-safe Liferay session management with automatic expiry refresh, patron/osiedle/prefix
 * query normalization, exact house-number ranking, full ~80-day PDF parsing, and JSON fallback.
 */
class Warszawa19115Client {

    private val cookieJar = InMemoryCookieJar()
    private val sessionMutex = Mutex()
    private val http: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Volatile
    private var cachedEndpoints: PortletEndpoints? = null

    private val initRegex = Regex(
        """A\.JunkSchedulesFormController\.init\(\s*'([^']+)'\s*,\s*'([^']+)'\s*,\s*'([^']+)'\s*,\s*'([^']+)'\s*,\s*'([^']+)'\s*,\s*'([^']+)'\s*\)"""
    )

    private suspend fun ensureSession(forceRefresh: Boolean = false): PortletEndpoints =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val existing = cachedEndpoints
            if (!forceRefresh && existing != null && (now - existing.createdAtMs) < SESSION_TTL_MS) {
                return@withContext existing
            }
            sessionMutex.withLock {
                val refreshedCheck = cachedEndpoints
                val nowLocked = System.currentTimeMillis()
                if (!forceRefresh && refreshedCheck != null && (nowLocked - refreshedCheck.createdAtMs) < SESSION_TTL_MS) {
                    return@withLock refreshedCheck
                }
                if (forceRefresh) {
                    cookieJar.clear()
                    cachedEndpoints = null
                }

                val html = executeWithRetry {
                    val req = Request.Builder()
                        .url(SCHEDULE_PAGE_URL)
                        .header("User-Agent", USER_AGENT)
                        .get()
                        .build()
                    http.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                        resp.body?.string() ?: throw IOException("Pusta odpowiedź ze strony 19115")
                    }
                }

                val m = initRegex.find(html)
                    ?: throw Warszawa19115Exception(
                        AppStringsRepository.current.syncAndErrors.errorWarsawLayoutOrBreak
                    )

                val ep = PortletEndpoints(
                    ajaxUrl = m.groupValues[1].replace("&amp;", "&"),
                    autocompleteUrl = m.groupValues[2].replace("&amp;", "&"),
                    downloadUrl = m.groupValues[3].replace("&amp;", "&"),
                    generateUrl = m.groupValues[4].replace("&amp;", "&"),
                    namespace = m.groupValues[5],
                    checkApiUrl = m.groupValues[6].replace("&amp;", "&"),
                    createdAtMs = System.currentTimeMillis(),
                )

                // Check API status (TechnicalBreak detection)
                runCatching {
                    val checkReq = Request.Builder()
                        .url(ep.checkApiUrl)
                        .header("User-Agent", USER_AGENT)
                        .get()
                        .build()
                    http.newCall(checkReq).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (body.isNotBlank() && body.trimStart().startsWith("{")) {
                            val st = json.decodeFromString<RawStatusResponse>(body)
                            if (st.status == "TechnicalBreak") {
                                throw Warszawa19115Exception(
                                    AppStringsRepository.current.syncAndErrors.errorWarsawTechBreakSaved
                                )
                            }
                        }
                    }
                }.onFailure {
                    if (it is Warszawa19115Exception) throw it
                }

                cachedEndpoints = ep
                ep
            }
        }

    /**
     * Smart Warszawa 19115 address autocomplete with:
     * - automatic stale-session recovery,
     * - prefix/district/osiedle/patron normalization,
     * - exact house-number ranking (e.g. "Marszałkowska 8" before "Marszałkowska 8A", "10" before "104").
     */
    suspend fun searchAddresses(rawQuery: String): List<AddressSuggestion> =
        withContext(Dispatchers.IO) {
            val variants = buildAddressQueryVariants(rawQuery)
            if (variants.isEmpty()) return@withContext emptyList()

            val wantedNum = extractHouseNumber(rawQuery)
            val wantedPc = postalCodeRegex.find(rawQuery)?.value?.lowercase()

            var ep = ensureSession(false)
            var sessionRefreshed = false

            for (variant in variants) {
                if (variant.length < 3) continue
                val rawItems = try {
                    postAutocomplete(ep, variant)
                } catch (_: Exception) {
                    if (!sessionRefreshed) {
                        sessionRefreshed = true
                        ep = runCatching { ensureSession(true) }.getOrNull() ?: return@withContext emptyList()
                        runCatching { postAutocomplete(ep, variant) }.getOrDefault(emptyList())
                    } else {
                        emptyList()
                    }
                }

                if (rawItems.isNotEmpty()) {
                    val parsed = rawItems.map { parseAutocompleteItem(it) }
                    return@withContext rankSuggestions(parsed, wantedNum, wantedPc)
                }
            }
            emptyList()
        }

    private fun postAutocomplete(ep: PortletEndpoints, query: String): List<RawAutocompleteItem> {
        val body = FormBody.Builder()
            .add("${ep.namespace}name", query)
            .build()
        val req = Request.Builder()
            .url(ep.autocompleteUrl)
            .header("User-Agent", USER_AGENT)
            .post(body)
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val txt = resp.body?.string().orEmpty().trim()
            if (txt.isBlank()) return emptyList()
            if (!txt.startsWith("[")) {
                // Liferay returns HTML when session expired -> trigger refresh
                throw IOException("Unexpected non-JSON autocomplete response")
            }
            return json.decodeFromString<List<RawAutocompleteItem>>(txt)
        }
    }

    suspend fun resolveAddress(streetAddress: String, postalCode: String): AddressSuggestion {
        val cleanStreet = streetAddress.trim()
        val cleanPc = postalCode.trim()
        val wantedNum = extractHouseNumber(cleanStreet)
        val wantedPc = cleanPc.lowercase()

        val candidates = linkedMapOf<String, AddressSuggestion>()
        fun collect(list: List<AddressSuggestion>) {
            for (item in list) {
                candidates.putIfAbsent(item.addressPointId, item)
            }
        }

        if (cleanPc.isNotEmpty()) {
            collect(searchAddresses("$cleanStreet $cleanPc"))
        }
        if (candidates.isEmpty() || (wantedNum != null && candidates.values.none { extractHouseNumber(it.streetAddress) == wantedNum })) {
            collect(searchAddresses(cleanStreet))
        }

        if (candidates.isEmpty()) {
            throw Warszawa19115Exception(
                AppStringsRepository.current.syncAndErrors.errorWarsawAddressNotFound.fmt("street" to cleanStreet)
            )
        }

        return rankSuggestions(candidates.values.toList(), wantedNum, wantedPc.takeIf { it.isNotEmpty() }).first()
    }

    suspend fun fetchSchedule(
        addressPointId: String,
        includeNonHousing: Boolean = false,
    ): FetchedSchedule = withContext(Dispatchers.IO) {
        var ep = ensureSession(false)
        val ajaxElement = try {
            fetchAjaxJson(ep, addressPointId)
        } catch (_: Exception) {
            // Refresh expired Liferay session once and retry
            ep = ensureSession(true)
            fetchAjaxJson(ep, addressPointId)
        }

        val onDemandSet = LinkedHashSet<WasteFraction>()
        val fallbackPickups = mutableListOf<Triple<LocalDate, WasteFraction, String>>()
        var hasHousing = false
        var hasNonHousing = false

        when (ajaxElement) {
            is JsonArray -> {
                val err = AppStringsRepository.current.syncAndErrors
                val groups = json.decodeFromJsonElement<List<RawAjaxGroup>>(ajaxElement)
                for (g in groups) {
                    if (g.typn.equals("x", ignoreCase = true)) {
                        throw Warszawa19115Exception(err.errorWarsawPropertyExcluded)
                    }
                    if (g.typn.equals("y", ignoreCase = true)) {
                        throw Warszawa19115Exception(err.errorWarsawPropertyVerify)
                    }

                    // Support both harmonogramyZ and legacy/unified harmonogramy array cleanly
                    val housingEntries = g.harmonogramyZ.ifEmpty {
                        if (g.harmonogramyN.isEmpty()) g.harmonogramy else emptyList()
                    }
                    if (housingEntries.isNotEmpty()) hasHousing = true
                    if (g.harmonogramyN.isNotEmpty()) hasNonHousing = true

                    for (entry in housingEntries) {
                        val frac = WasteFraction.fromCode(entry.frakcja.idFrakcja) ?: continue
                        val ds = entry.data ?: continue
                        if (ds.startsWith("1900-01-01")) {
                            onDemandSet.add(frac)
                        } else {
                            parseIsoPrefix(ds)?.let { fallbackPickups.add(Triple(it, frac, "Z")) }
                        }
                    }
                    if (includeNonHousing || !hasHousing) {
                        for (entry in g.harmonogramyN) {
                            val frac = WasteFraction.fromCode(entry.frakcja.idFrakcja) ?: continue
                            val ds = entry.data ?: continue
                            if (ds.startsWith("1900-01-01")) {
                                onDemandSet.add(frac)
                            } else {
                                parseIsoPrefix(ds)?.let { fallbackPickups.add(Triple(it, frac, "NZ")) }
                            }
                        }
                    }
                }
            }
            is JsonObject -> {
                val err = AppStringsRepository.current.syncAndErrors
                val st = json.decodeFromJsonElement<RawStatusResponse>(ajaxElement)
                when (st.status) {
                    "TechnicalBreak" -> throw Warszawa19115Exception(err.errorWarsawTechBreakOngoing)
                    "UnsupportedDistrict" -> throw Warszawa19115Exception(
                        err.errorWarsawUnsupportedDistrict.fmt("url" to st.url.orEmpty())
                    )
                    "AdressNotPresent", "NoSchedule" -> throw Warszawa19115Exception(err.errorWarsawNoSchedule)
                    else -> throw Warszawa19115Exception(err.errorWarsawUnavailable)
                }
            }
            else -> throw Warszawa19115Exception(
                AppStringsRepository.current.syncAndErrors.errorWarsawUnexpectedResponse
            )
        }

        if (!hasHousing && !hasNonHousing) {
            throw Warszawa19115Exception(AppStringsRepository.current.syncAndErrors.errorWarsawEmptyPickups)
        }

        val allPickups = mutableListOf<Triple<LocalDate, WasteFraction, String>>()
        var horizonStart: LocalDate? = null
        var horizonEnd: LocalDate? = null
        var usedPdf = false
        var warning: String? = null
        var officialLine: String? = null

        val parts = buildList {
            if (hasHousing) add("Z")
            if (hasNonHousing && (includeNonHousing || !hasHousing)) add("NZ")
        }

        for (part in parts) {
            runCatching { fetchAndParsePdf(ep, addressPointId, part) }
                .onSuccess { parsed ->
                    usedPdf = true
                    if (officialLine == null) officialLine = parsed.addressLine
                    parsed.horizonStart?.let { hs ->
                        horizonStart = if (horizonStart == null || hs.isBefore(horizonStart)) hs else horizonStart
                    }
                    parsed.horizonEnd?.let { he ->
                        horizonEnd = if (horizonEnd == null || he.isAfter(horizonEnd)) he else horizonEnd
                    }
                    for ((d, f) in parsed.pickups) {
                        allPickups.add(Triple(d, f, part))
                    }
                }
                .onFailure {
                    warning = "Pobrano najbliższe terminy z API 19115 (plik PDF był chwilowo niedostępny)."
                }
        }

        // Merge JSON fallback dates if not already covered by PDF
        for (fb in fallbackPickups) {
            if (allPickups.none { it.first == fb.first && it.second == fb.second && it.third == fb.third }) {
                allPickups.add(fb)
            }
        }

        val uniqueSorted = allPickups
            .distinct()
            .sortedWith(
                compareBy<Triple<LocalDate, WasteFraction, String>> { it.first }
                    .thenBy { it.second.sortRank }
                    .thenBy { it.third }
            )

        val today = LocalDate.now(POLAND_ZONE)
        FetchedSchedule(
            addressPointId = addressPointId,
            officialFullName = officialLine,
            pickups = uniqueSorted,
            onDemandFractions = onDemandSet.toList(),
            horizonStart = horizonStart ?: uniqueSorted.firstOrNull()?.first ?: today,
            horizonEnd = horizonEnd ?: uniqueSorted.lastOrNull()?.first ?: today,
            usedPdf = usedPdf,
            warning = warning,
        )
    }

    suspend fun geocodeAddress(
        streetAddress: String,
        postalCode: String,
        district: String,
    ): Pair<Double, Double> = withContext(Dispatchers.IO) {
        val query = if (postalCode.isBlank()) {
            "${streetAddress.trim()}, Warszawa, Polska"
        } else {
            "${streetAddress.trim()}, ${postalCode.trim()} Warszawa, Polska"
        }
        val coords = runCatching {
            val url = HttpUrl.Builder()
                .scheme("https")
                .host("nominatim.openstreetmap.org")
                .addPathSegment("search")
                .addQueryParameter("q", query)
                .addQueryParameter("format", "json")
                .addQueryParameter("limit", "1")
                .addQueryParameter("countrycodes", "pl")
                .build()
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", NOMINATIM_USER_AGENT)
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val txt = resp.body?.string().orEmpty()
                val items = json.decodeFromString<List<NominatimItem>>(txt)
                val first = items.firstOrNull() ?: return@use null
                val lat = first.lat.toDoubleOrNull() ?: return@use null
                val lon = first.lon.toDoubleOrNull() ?: return@use null
                lat to lon
            }
        }.getOrNull()

        coords ?: districtCenterFallback(district)
    }

    private suspend fun fetchAjaxJson(ep: PortletEndpoints, addressPointId: String): JsonElement =
        executeWithRetry {
            val form = FormBody.Builder()
                .add("${ep.namespace}addressPointId", addressPointId)
                .build()
            val req = Request.Builder()
                .url(ep.ajaxUrl)
                .header("User-Agent", USER_AGENT)
                .post(form)
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                val txt = resp.body?.string()?.trim() ?: throw IOException("Pusta odpowiedź ajaxResource")
                if (!txt.startsWith("[") && !txt.startsWith("{")) {
                    throw IOException("Wygasła sesja Warszawa 19115")
                }
                json.parseToJsonElement(txt)
            }
        }

    private suspend fun fetchAndParsePdf(
        ep: PortletEndpoints,
        addressPointId: String,
        buildingType: String,
    ): ParsedPdfSchedule {
        val genUrl = "${ep.generateUrl}&${ep.namespace}type=$buildingType"
        val genResp = executeWithRetry {
            val form = FormBody.Builder()
                .add("${ep.namespace}addressPointId", addressPointId)
                .build()
            val req = Request.Builder()
                .url(genUrl)
                .header("User-Agent", USER_AGENT)
                .post(form)
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                val txt = resp.body?.string().orEmpty()
                json.decodeFromString<RawStatusResponse>(txt)
            }
        }
        val status = genResp.status.orEmpty()
        if (status != "200" && status.toIntOrNull() == null) {
            throw IOException("Serwer 19115 odmówił wygenerowania PDF ($status)")
        }

        val dlUrl = "${ep.downloadUrl}&${ep.namespace}fileName=harmonogram.pdf"
        val pdfBytes = executeWithRetry {
            val req = Request.Builder()
                .url(dlUrl)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                resp.body?.bytes() ?: throw IOException("Pusty plik PDF")
            }
        }
        return WarszawaPdfParser.parse(pdfBytes)
    }

    private suspend fun <T> executeWithRetry(block: () -> T): T {
        val delaysMs = longArrayOf(400L, 1200L, 2500L)
        var lastErr: Throwable? = null
        for (attempt in delaysMs.indices) {
            try {
                return block()
            } catch (e: Warszawa19115Exception) {
                throw e
            } catch (e: Throwable) {
                lastErr = e
                if (attempt + 1 < delaysMs.size) {
                    delay(delaysMs[attempt])
                }
            }
        }
        throw Warszawa19115Exception(
            AppStringsRepository.current.syncAndErrors.errorWarsawOffline,
            lastErr,
        )
    }

    companion object {
        private const val SCHEDULE_PAGE_URL =
            "https://warszawa19115.pl/harmonogramy-wywozu-odpadow"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private const val NOMINATIM_USER_AGENT =
            "mOdpady/1.0 (Android; Municipal waste schedule client)"
        private const val SESSION_TTL_MS = 12 * 60 * 1000L

        private val POLISH_LOCALE = Locale("pl", "PL")
        private val postalCodeRegex = Regex("""\b(\d{2}-\d{3})\b""")
        private val houseNumRegex = Regex("""\b(\d+[A-Za-z]?(?:/\d+[A-Za-z]?)?)\b""")
        private val romanNumeralRegex = Regex("""^[IVXLCDM]+$""", RegexOption.IGNORE_CASE)
        private val streetPrefixRegex = Regex(
            """^\s*(ul\.|ulica|al\.|aleja|aleje|pl\.|plac|os\.|osiedle|skwer|rondo|wybrze[żz]e|bulwar)\s+""",
            RegexOption.IGNORE_CASE,
        )
        private val districtAndNeighborhoodNoiseRegex = Regex(
            """\b(warszawa|polska|mazowieckie|rembert[oó]w|wawer|mokot[oó]w|wola|ochota|praga|ursyn[oó]w|bielany|bemowo|targ[oó]wek|bia[łl]o[łl][ęe]ka|[śs]r[oó]dmie[śs]cie|wilan[oó]w|w[łl]ochy|ursus|weso[łl]a|[żz]oliborz|jelonki|g[oó]rce|chrzan[oó]w|boernerowo|tarchomin|nowodwory|[żz]era[ńn]|kabaty|natolin|imielin|s[łl]u[żz]ew|s[łl]u[żz]ewiec|stegny|sadyba|czerniak[oó]w|siekierki|saska|k[ęe]pa|goc[łl]aw|groch[oó]w|kamionek|br[oó]dno|zacisze|elsner[oó]w|muran[oó]w|powi[śs]le|solec|mir[oó]w|odolany|ko[łl]o|m[łl]yn[oó]w|chomicz[oó]wka|m[łl]ociny|wawrzyszew|wygoda|marysin|anin|mi[ęe]dzylesie|rado[śs][ćc]|falenica|miedzeszyn|nied[źz]wiadek|skorosze|go[łl][ąa]bki|ok[ęe]cie|rak[oó]w|salomea|po[łl]udnie|p[oó][łl]noc|po[łl]udniowe|p[oó][łl]nocne|stary|nowy)\b""",
            RegexOption.IGNORE_CASE,
        )

        /**
         * Normalizes Polish street addresses so Warszawa 19115 autocomplete matches patron streets,
         * abbreviations (Plac -> Pl., Aleje -> Al.), neighborhood suffixes (Jelonki, Tarchomin, etc.),
         * and multi-word street names reliably.
         */
        fun buildAddressQueryVariants(raw: String): List<String> {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return emptyList()
            val out = LinkedHashSet<String>()

            val firstSegment = trimmed.substringBefore(',').trim()
            val prefixMatch = streetPrefixRegex.find(firstSegment)
            val rawPrefix = prefixMatch?.groupValues?.getOrNull(1)?.lowercase(POLISH_LOCALE).orEmpty()
            val noPrefix = streetPrefixRegex.replace(firstSegment, "").trim()

            val cleaned = districtAndNeighborhoodNoiseRegex.replace(noPrefix, "")
                .split(Regex("""\s+"""))
                .filter { it.isNotBlank() }
                .joinToString(" ")
            val withoutPc = postalCodeRegex.replace(cleaned, "")
                .split(Regex("""\s+"""))
                .filter { it.isNotBlank() }
                .joinToString(" ")

            // If user typed "Plac ..." or "Aleje ..." or "Osiedle ...", also include 19115 canonical abbreviations
            if (withoutPc.isNotBlank()) {
                when {
                    rawPrefix.startsWith("pl") -> out.add("Pl. $withoutPc")
                    rawPrefix.startsWith("al") -> out.add("Al. $withoutPc")
                    rawPrefix.startsWith("os") -> out.add("Os. $withoutPc")
                }
            }

            if (cleaned.isNotBlank()) out.add(cleaned)
            if (withoutPc.isNotBlank()) out.add(withoutPc)

            // Handle patron names ("Generała Tadeusza Kościuszki 5" -> "G. ...", "Kościuszki 5")
            val tokens = withoutPc.split(' ').filter { it.isNotBlank() }
            if (tokens.size >= 3 && !tokens[0].endsWith(".") && tokens[0].all { it.isLetter() }) {
                val initial = tokens[0].first().uppercaseChar()
                val rest = tokens.drop(1).joinToString(" ")
                out.add("$initial. $rest")
                out.add(rest)
                if (tokens.size >= 4 && tokens.last().any { it.isDigit() }) {
                    val lastWord = tokens[tokens.size - 2]
                    val houseNum = tokens.last()
                    if (lastWord.length >= 3 && lastWord.all { it.isLetter() }) {
                        out.add("$lastWord $houseNum")
                    }
                }
            } else if (tokens.size == 2 && !tokens[0].endsWith(".") &&
                tokens[0].all { it.isLetter() } && tokens[1].all { it.isLetter() }
            ) {
                val initial = tokens[0].first().uppercaseChar()
                out.add("$initial. ${tokens[1]}")
                out.add(tokens[1])
            }

            // If there is trailing noise after the house number (e.g. "Marszałkowska 8 mieszkanie 4"), keep "Marszałkowska 8"
            val numTokenIdx = tokens.indexOfFirst { it.any { ch -> ch.isDigit() } }
            if (numTokenIdx >= 1 && numTokenIdx < tokens.lastIndex) {
                out.add(tokens.subList(0, numTokenIdx + 1).joinToString(" "))
            }

            if (firstSegment.isNotBlank()) out.add(firstSegment)
            out.add(trimmed)
            return out.toList()
        }

        fun rankSuggestions(
            items: List<AddressSuggestion>,
            wantedHouseNum: String?,
            wantedPostalCode: String?,
        ): List<AddressSuggestion> {
            if (items.size <= 1) return items
            val wantedUpper = wantedHouseNum?.uppercase(POLISH_LOCALE)
            val wantedDigits = wantedUpper?.takeWhile { it.isDigit() }
            return items.sortedWith(
                compareBy<AddressSuggestion> { item ->
                    val itemNum = extractHouseNumber(item.streetAddress)?.uppercase(POLISH_LOCALE)
                    var score = 0
                    if (wantedUpper != null) {
                        when {
                            itemNum == wantedUpper -> score -= 200
                            wantedDigits != null && itemNum != null && itemNum.startsWith(wantedDigits) && itemNum.length <= wantedUpper.length + 1 ->
                                score -= 80
                        }
                    }
                    if (!wantedPostalCode.isNullOrBlank() && item.postalCode.equals(wantedPostalCode, ignoreCase = true)) {
                        score -= 100
                    }
                    score
                }.thenBy { it.streetAddress.length }
            )
        }

        private fun parseAutocompleteItem(item: RawAutocompleteItem): AddressSuggestion {
            val pcMatch = postalCodeRegex.find(item.fullName)
            return if (pcMatch != null) {
                val street = titleCaseStreet(item.fullName.substring(0, pcMatch.range.first).trim())
                val pc = pcMatch.value
                val dist = item.fullName.substring(pcMatch.range.last + 1).trim().ifEmpty { "Warszawa" }
                AddressSuggestion(
                    addressPointId = item.addressPointId,
                    fullName = item.fullName,
                    streetAddress = street,
                    postalCode = pc,
                    district = dist,
                )
            } else {
                AddressSuggestion(
                    addressPointId = item.addressPointId,
                    fullName = item.fullName,
                    streetAddress = titleCaseStreet(item.fullName),
                    postalCode = "",
                    district = "Warszawa",
                )
            }
        }

        private fun titleCaseStreet(raw: String): String =
            raw.split(Regex("""\s+"""))
                .filter { it.isNotBlank() }
                .joinToString(" ") { word ->
                    when {
                        word.any { it.isDigit() } -> word.uppercase(POLISH_LOCALE)
                        romanNumeralRegex.matches(word) && word.length in 1..4 -> word.uppercase(POLISH_LOCALE)
                        else -> word.lowercase(POLISH_LOCALE).replaceFirstChar { it.titlecase(POLISH_LOCALE) }
                    }
                }

        fun extractHouseNumber(s: String): String? {
            val withoutPc = postalCodeRegex.replace(s, "")
            return houseNumRegex.find(withoutPc)?.groupValues?.getOrNull(1)?.uppercase(POLISH_LOCALE)
        }

        private fun parseIsoPrefix(s: String): LocalDate? =
            runCatching { LocalDate.parse(s.trim().take(10)) }.getOrNull()

        fun districtCenterFallback(district: String): Pair<Double, Double> =
            when (district.trim().lowercase(POLISH_LOCALE)) {
                "rembertów", "rembertow" -> 52.2598 to 21.1605
                "wawer" -> 52.2030 to 21.1640
                "wesoła", "wesola" -> 52.2528 to 21.2295
                "mokotów", "mokotow" -> 52.1935 to 21.0458
                "śródmieście", "srodmiescie" -> 52.2297 to 21.0122
                "wola" -> 52.2371 to 20.9718
                "ursynów", "ursynow" -> 52.1411 to 21.0528
                "bielany" -> 52.2889 to 20.9355
                "bemowo" -> 52.2496 to 20.9134
                "praga-południe", "praga-poludnie" -> 52.2385 to 21.0846
                "praga-północ", "praga-polnoc" -> 52.2610 to 21.0355
                "targówek", "targowek" -> 52.2833 to 21.0558
                "białołęka", "bialoleka" -> 52.3261 to 21.0192
                "ochota" -> 52.2122 to 20.9781
                "wilanów", "wilanow" -> 52.1645 to 21.0906
                "ursus" -> 52.1965 to 20.8856
                "włochy", "wlochy" -> 52.1981 to 20.9457
                "żoliborz", "zoliborz" -> 52.2673 to 20.9854
                else -> 52.2297 to 21.0122
            }
    }
}
