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
import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.domain.model.WasteFraction
import pl.modpady.app.i18n.AppStringsRepository
import pl.modpady.app.i18n.fmt
import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@Serializable
data class EcoTown(
    val id: String = "",
    val communityId: String = "",
    val name: String = "",
    val district: String = "",
    val province: String = "",
    val schedulePeriodId: Int = 1,
)

@Serializable
private data class EcoTownsResponse(
    val towns: List<EcoTown> = emptyList(),
)

@Serializable
private data class EcoSchedulePeriod(
    val id: String = "",
    val startDate: String = "",
    val endDate: String = "",
)

@Serializable
private data class EcoSchedulePeriodsResponse(
    val schedulePeriods: List<EcoSchedulePeriod> = emptyList(),
)

@Serializable
data class EcoStreet(
    val id: String = "",
    val name: String = "",
    val region: String = "",
    val numbers: String = "",
    val numberFrom: String = "",
    val numberTo: String = "",
    val sides: String = "",
)

@Serializable
private data class EcoStreetsResponse(
    val streets: List<EcoStreet> = emptyList(),
)

@Serializable
private data class EcoScheduleRow(
    val id: String = "",
    val month: String = "",
    val days: String = "",
    val year: String = "",
    val scheduleDescriptionId: String = "",
)

@Serializable
private data class EcoScheduleDescription(
    val id: String = "",
    val name: String = "",
    val description: String = "",
)

@Serializable
private data class EcoSchedulesResponse(
    val schedules: List<EcoScheduleRow> = emptyList(),
    val scheduleDescription: List<EcoScheduleDescription> = emptyList(),
)

/**
 * Native HTTP client for Poland's EcoHarmonogram platform (`ecoharmonogram.pl/api/api.php`),
 * covering ~6,896 Polish cities, towns, and gminas (including Gdańsk, Białystok, Częstochowa,
 * Tychy, Sopot, Bytom, Zabrze, Pruszków, and thousands of municipalities across all 16 voivodeships).
 */
class EcoHarmonogramClient(
    private val http: OkHttpClient = defaultEcoClient,
) {
    private val townsMutex = Mutex()
    @Volatile
    private var cachedTowns: List<EcoTown> = emptyList()
    @Volatile
    private var townsFetchedAtMs: Long = 0L

    private val streetsCache = ConcurrentHashMap<String, List<EcoStreet>>()
    private val periodCache = ConcurrentHashMap<String, String>()
    private val expandedStreetsCache = ConcurrentHashMap<String, List<EcoStreet>>()

    suspend fun getTownCatalog(): List<EcoTown> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (cachedTowns.isNotEmpty() && now - townsFetchedAtMs < CATALOG_TTL_MS) {
            return@withContext cachedTowns
        }
        townsMutex.withLock {
            val recheck = System.currentTimeMillis()
            if (cachedTowns.isNotEmpty() && recheck - townsFetchedAtMs < CATALOG_TTL_MS) {
                return@withContext cachedTowns
            }
            val raw = getApi("action" to "getTowns")
            val parsed = json.decodeFromString<EcoTownsResponse>(raw).towns
                .filter { t ->
                    t.id.isNotBlank() &&
                        t.name.isNotBlank() &&
                        t.schedulePeriodId > 0 &&
                        !t.province.contains("test", ignoreCase = true) &&
                        !t.district.contains("test", ignoreCase = true)
                }
            val merged = buildList {
                // Inject verified major EcoHarmonogram cities that use community-scoped portals (e.g. Gdańsk commId=108)
                EXTRA_VERIFIED_TOWNS.forEach { extra ->
                    if (parsed.none { it.id == extra.id }) add(extra)
                }
                addAll(parsed)
            }
            cachedTowns = merged
            townsFetchedAtMs = System.currentTimeMillis()
            merged
        }
    }

    suspend fun prepareTown(townId: String): List<EcoStreet> = withContext(Dispatchers.IO) {
        val periodId = resolveActivePeriodId(townId) ?: return@withContext emptyList()
        fetchStreetsCached(townId, periodId)
    }

    /**
     * Searches EcoHarmonogram when a query contains a Polish city/town name and a street
     * (either "Gdańsk Długa 5" or "Długa 5, Gdańsk").
     * Never intercepts capital "Warszawa" or "Wrocław" queries (handled by their dedicated official clients).
     */
    suspend fun searchAddress(rawQuery: String): List<AddressSuggestion> = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        if (query.length < 4) return@withContext emptyList()

        val normQuery = normalize(query)
        // Always reserve capital Warsaw and Wrocław for their dedicated official clients
        if (normQuery.startsWith("warszaw") || normQuery.startsWith("wroclaw")) {
            return@withContext emptyList()
        }

        val catalog = runCatching { getTownCatalog() }.getOrDefault(emptyList())
        if (catalog.isEmpty()) return@withContext emptyList()

        val matchedPair = matchTownAndStreet(query, catalog) ?: return@withContext emptyList()
        val (town, streetQuery) = matchedPair
        if (streetQuery.length < 2) return@withContext emptyList()

        searchInTown(town, streetQuery)
    }

    /**
     * City-scoped street & house-number search with prefix normalization and multi-ID street expansion.
     */
    suspend fun searchInTown(town: EcoTown, rawStreetQuery: String): List<AddressSuggestion> = withContext(Dispatchers.IO) {
        val periodId = resolveActivePeriodId(town.id) ?: return@withContext emptyList()
        val streets = fetchStreetsCached(town.id, periodId)
        if (streets.isEmpty()) return@withContext emptyList()

        val townLabel = if (town.district.isNotBlank() && !town.district.equals(town.name, ignoreCase = true)) {
            "${town.name} (gm. ${town.district})"
        } else {
            town.name
        }

        val trimmed = rawStreetQuery.trim()
        if (trimmed.isBlank()) {
            if (streets.size <= 10) {
                return@withContext streets.map { st ->
                    val firstId = st.id.substringBefore(',').trim()
                    val streetDisplay = st.name.trim().ifBlank { town.name }
                    AddressSuggestion(
                        addressPointId = encodePointId(town.id, firstId),
                        fullName = "$streetDisplay, $townLabel",
                        streetAddress = formatStreetWithMeta(streetDisplay, null, st, includeMeta = false),
                        postalCode = "",
                        district = town.name,
                        source = AddressSource.ECO_HARMONOGRAM,
                    )
                }
            }
            return@withContext emptyList()
        }

        val minLen = if (streets.size <= 30) 1 else 2
        if (trimmed.length < minLen) return@withContext emptyList()

        val wantedNum = Warszawa19115Client.extractHouseNumber(trimmed)
        val streetNameOnly = stripStreetPrefix(stripHouseNumber(trimmed))
        val normStreetWanted = normalize(streetNameOnly)
        if (normStreetWanted.length < minLen) return@withContext emptyList()

        var candidates = streets.mapNotNull { st ->
            val score = scoreStreetMatch(st, normStreetWanted, wantedNum)
            if (score <= 0) null else st to score
        }
            .sortedWith(compareByDescending<Pair<EcoStreet, Int>> { it.second }.thenBy { it.first.name.length })
            .take(6)

        if (candidates.isEmpty() || streets.none { it.name.isNotBlank() }) {
            val directHits = fetchExpandedStreetEntries(town.id, periodId, streetNameOnly, wantedNum)
                .ifEmpty {
                    val lastWord = streetNameOnly.split(" ").lastOrNull().orEmpty()
                    if (lastWord.length >= 3 && !lastWord.equals(streetNameOnly, ignoreCase = true)) {
                        fetchExpandedStreetEntries(town.id, periodId, lastWord, wantedNum)
                    } else {
                        emptyList()
                    }
                }
            if (directHits.isNotEmpty()) {
                candidates = directHits
                    .map { it to maxOf(scoreStreetMatch(it, normStreetWanted, wantedNum), 50) }
                    .sortedWith(compareByDescending<Pair<EcoStreet, Int>> { it.second }.thenBy { it.first.name.length })
                    .take(6)
            }
        }

        if (candidates.isEmpty()) return@withContext emptyList()

        val exactStreetTop = candidates.first().second >= 100
        val maxExpand = if (exactStreetTop) 1 else 2
        var expandedCount = 0
        val out = LinkedHashMap<String, AddressSuggestion>()

        for ((st, _) in candidates) {
            if (st.id.contains(',') && expandedCount < maxExpand) {
                expandedCount++
                val expanded = fetchExpandedStreetEntries(town.id, periodId, st.name, wantedNum)
                if (expanded.isNotEmpty()) {
                    val ranked = expanded
                        .map { it to scoreExpandedEntry(it, wantedNum) }
                        .sortedByDescending { it.second }
                        .take(5)
                    val multipleZones = ranked.size > 1
                    for ((entry, _) in ranked) {
                        val entryId = entry.id.substringBefore(',').trim()
                        if (entryId.isBlank()) continue
                        val pointId = encodePointId(town.id, entryId)
                        val displayStreet = formatStreetWithMeta(
                            baseName = entry.name.trim().ifBlank { town.name },
                            wantedNum = wantedNum,
                            st = entry,
                            includeMeta = multipleZones,
                        )
                        out.putIfAbsent(
                            pointId,
                            AddressSuggestion(
                                addressPointId = pointId,
                                fullName = "$displayStreet, $townLabel",
                                streetAddress = displayStreet,
                                postalCode = "",
                                district = town.name,
                                source = AddressSource.ECO_HARMONOGRAM,
                            )
                        )
                    }
                    continue
                }
            }

            val firstId = st.id.substringBefore(',').trim()
            if (firstId.isBlank()) continue
            val pointId = encodePointId(town.id, firstId)
            val displayStreet = formatStreetWithMeta(
                baseName = st.name.trim().ifBlank { town.name },
                wantedNum = wantedNum,
                st = st,
                includeMeta = false,
            )
            out.putIfAbsent(
                pointId,
                AddressSuggestion(
                    addressPointId = pointId,
                    fullName = "$displayStreet, $townLabel",
                    streetAddress = displayStreet,
                    postalCode = "",
                    district = town.name,
                    source = AddressSource.ECO_HARMONOGRAM,
                )
            )
        }
        out.values.take(8)
    }

    suspend fun fetchSchedule(
        encodedPointId: String,
        fallbackStreetName: String? = null,
    ): FetchedSchedule = withContext(Dispatchers.IO) {
        val err = AppStringsRepository.current.syncAndErrors
        val (townId, streetId) = decodePointId(encodedPointId)
            ?: throw Warszawa19115Exception(err.errorEcoInvalidId)

        val periodId = resolveActivePeriodId(townId)
            ?: throw Warszawa19115Exception(err.errorEcoNoActivePeriod)

        var raw = getApi(
            "action" to "getSchedules",
            "streetId" to streetId,
            "schedulePeriodId" to periodId,
        )

        // Auto-heal streetId if municipality rolled over to a new schedule year/period
        if (raw.isBlank() && !fallbackStreetName.isNullOrBlank()) {
            val streets = fetchStreetsCached(townId, periodId)
            val normWanted = normalize(stripHouseNumber(fallbackStreetName))
            val healedStreet = streets.firstOrNull { normalize(it.name) == normWanted }
                ?: streets.firstOrNull { normalize(it.name).contains(normWanted) }
            if (healedStreet != null) {
                val healedId = healedStreet.id.substringBefore(',').trim()
                raw = getApi(
                    "action" to "getSchedules",
                    "streetId" to healedId,
                    "schedulePeriodId" to periodId,
                )
            }
        }

        if (raw.isBlank()) {
            throw Warszawa19115Exception(err.errorEcoNoSchedule)
        }

        parseSchedulesJson(encodedPointId, raw)
    }

    private suspend fun resolveActivePeriodId(townId: String): String? {
        periodCache[townId]?.let { return it }
        val raw = getApi("action" to "getSchedulePeriods", "townId" to townId)
        if (raw.isBlank()) return null
        val periods = json.decodeFromString<EcoSchedulePeriodsResponse>(raw).schedulePeriods
        if (periods.isEmpty()) return null
        val today = LocalDate.now(POLAND_ZONE)
        val active = periods.firstOrNull { p ->
            val start = runCatching { LocalDate.parse(p.startDate) }.getOrNull()
            val end = runCatching { LocalDate.parse(p.endDate) }.getOrNull()
            start != null && end != null && !today.isBefore(start) && !today.isAfter(end)
        }
        val resolved = (active ?: periods.maxByOrNull { it.endDate })?.id
        if (!resolved.isNullOrBlank()) {
            periodCache[townId] = resolved
        }
        return resolved
    }

    private suspend fun fetchExpandedStreetEntries(
        townId: String,
        periodId: String,
        streetName: String,
        wantedNum: String?,
    ): List<EcoStreet> {
        val cacheKey = "$townId:$periodId:${streetName.lowercase()}:${wantedNum.orEmpty().lowercase()}"
        expandedStreetsCache[cacheKey]?.let { return it }

        if (wantedNum != null) {
            val rawWithNum = runCatching {
                getApi(
                    "action" to "getStreets",
                    "townId" to townId,
                    "schedulePeriodId" to periodId,
                    "streetName" to streetName,
                    "number" to wantedNum,
                )
            }.getOrDefault("")
            if (rawWithNum.isNotBlank()) {
                val withNum = runCatching { json.decodeFromString<EcoStreetsResponse>(rawWithNum).streets }
                    .getOrDefault(emptyList())
                if (withNum.isNotEmpty()) {
                    expandedStreetsCache[cacheKey] = withNum
                    return withNum
                }
            }
        }

        val allKey = "$townId:$periodId:${streetName.lowercase()}:"
        expandedStreetsCache[allKey]?.let {
            expandedStreetsCache[cacheKey] = it
            return it
        }

        val rawAll = runCatching {
            getApi(
                "action" to "getStreets",
                "townId" to townId,
                "schedulePeriodId" to periodId,
                "streetName" to streetName,
            )
        }.getOrDefault("")
        val parsedAll = if (rawAll.isNotBlank()) {
            runCatching { json.decodeFromString<EcoStreetsResponse>(rawAll).streets }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        if (parsedAll.isNotEmpty()) {
            expandedStreetsCache[allKey] = parsedAll
            expandedStreetsCache[cacheKey] = parsedAll
        }
        return parsedAll
    }

    private suspend fun fetchStreetsCached(townId: String, periodId: String): List<EcoStreet> {
        val key = "$townId:$periodId"
        streetsCache[key]?.let { return it }
        val raw = getApi(
            "action" to "getStreets",
            "townId" to townId,
            "schedulePeriodId" to periodId,
        )
        if (raw.isBlank()) return emptyList()
        val streets = json.decodeFromString<EcoStreetsResponse>(raw).streets
        streetsCache[key] = streets
        return streets
    }

    private fun getApi(vararg params: Pair<String, String>): String {
        val urlBuilder = API_URL.toHttpUrl().newBuilder()
        params.forEach { (k, v) -> urlBuilder.addQueryParameter(k, v) }
        val req = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw Warszawa19115Exception(
                    AppStringsRepository.current.syncAndErrors.errorEcoHttp.fmt("code" to resp.code)
                )
            }
            return (resp.body?.string().orEmpty()).trimStart('\uFEFF').trim()
        }
    }

    companion object {
        private const val API_URL = "https://ecoharmonogram.pl/api/api.php"
        private const val USER_AGENT = "mOdpady/1.0"
        private const val CATALOG_TTL_MS = 24L * 60L * 60L * 1000L
        const val POINT_PREFIX = "eco:"

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

        /** Verified major Polish EcoHarmonogram portals scoped by communityId. */
        val EXTRA_VERIFIED_TOWNS = listOf(
            EcoTown(
                id = "2149",
                communityId = "108",
                name = "Gdańsk",
                district = "Gdańsk",
                province = "Pomorskie",
                schedulePeriodId = 1,
            ),
            EcoTown(
                id = "1119",
                communityId = "60",
                name = "Rzeszów",
                district = "Rzeszów",
                province = "Podkarpackie",
                schedulePeriodId = 1,
            ),
            EcoTown(
                id = "1731",
                communityId = "75",
                name = "Opole",
                district = "Opole",
                province = "Opolskie",
                schedulePeriodId = 2,
            ),
            EcoTown(
                id = "10280",
                communityId = "389",
                name = "Bielsko-Biała",
                district = "Bielsko-Biała",
                province = "Śląskie",
                schedulePeriodId = 2,
            ),
        )

        fun isEcoPointId(pointId: String?): Boolean =
            pointId != null && pointId.startsWith(POINT_PREFIX)

        fun encodePointId(townId: String, streetId: String): String =
            "$POINT_PREFIX$townId:$streetId"

        fun decodePointId(pointId: String): Pair<String, String>? {
            if (!pointId.startsWith(POINT_PREFIX)) return null
            val parts = pointId.removePrefix(POINT_PREFIX).split(":")
            if (parts.size < 2 || parts[0].isBlank() || parts[1].isBlank()) return null
            return parts[0] to parts[1]
        }

        fun parseSchedulesJson(pointId: String, rawJson: String): FetchedSchedule {
            val clean = rawJson.trimStart('\uFEFF').trim()
            val payload = json.decodeFromString<EcoSchedulesResponse>(clean)
            val descById = payload.scheduleDescription.associateBy { it.id }

            val pickups = mutableListOf<Triple<LocalDate, WasteFraction, String>>()
            val seen = mutableSetOf<Pair<LocalDate, WasteFraction>>()

            for (row in payload.schedules) {
                val desc = descById[row.scheduleDescriptionId] ?: continue
                val fraction = mapFractionName(desc.name) ?: continue
                val year = row.year.trim().toIntOrNull() ?: continue
                val month = row.month.trim().toIntOrNull() ?: continue
                if (month !in 1..12) continue

                val dayTokens = row.days.split(';', ',', ' ').mapNotNull { it.trim().toIntOrNull() }
                for (day in dayTokens) {
                    val date = runCatching { LocalDate.of(year, month, day) }.getOrNull() ?: continue
                    if (seen.add(date to fraction)) {
                        pickups.add(Triple(date, fraction, "Z"))
                    }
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

        /** Maps diverse Polish municipal EcoHarmonogram fraction labels to unified WasteFraction. */
        fun mapFractionName(rawName: String): WasteFraction? {
            val n = normalize(rawName)
            if (n.isBlank()) return null
            if (n.contains("platnosc") || n.contains("oplat") || n.contains("pszok") || n.contains("aptek") || n.contains("mycie")) {
                return null
            }
            return when {
                n.contains("zmieszan") || n.contains("resztkow") || n.contains("niesegreg") || n.contains("pozostal") || n.contains("czarn") -> WasteFraction.ZM
                n.contains("tworzyw") || n.contains("plastik") || n.contains("metal") || n.contains("zolt") -> WasteFraction.MT
                n.contains("papier") || n.contains("tektur") || n.contains("makulatur") || n.contains("niebiesk") -> WasteFraction.OP
                n.contains("szkl") || n.contains("pojemnik zielon") || n.contains("worek zielon") || n.contains("zielonym") -> WasteFraction.OS
                n.contains("gabaryt") || n.contains("mebl") || n.contains("elektro") -> WasteFraction.WG
                n.contains("zielon") || n.contains("traw") || n.contains("choink") || n.contains("lisc") -> WasteFraction.OZ
                n.contains("gastronom") -> WasteFraction.BG
                n.contains("bio") || n.contains("kuchenn") || n.contains("brazow") -> WasteFraction.BK
                else -> null
            }
        }

        private val streetPrefixRegex =
            Regex("""^\s*(ul\.|ulica|al\.|aleja|aleje|pl\.|plac|os\.|osiedle|skwer)\s+""", RegexOption.IGNORE_CASE)

        internal fun stripStreetPrefix(s: String): String =
            streetPrefixRegex.replace(s.trim(), "").trim()

        private fun formatStreetWithMeta(
            baseName: String,
            wantedNum: String?,
            st: EcoStreet,
            includeMeta: Boolean,
        ): String = buildString {
            append(baseName)
            if (wantedNum != null) {
                append(" ")
                append(wantedNum)
            } else if (st.numbers.isNotBlank()) {
                append(" (")
                append(st.numbers.trim().take(24))
                append(")")
            } else if (st.numberFrom.isNotBlank() && st.numberTo.isNotBlank()) {
                append(" (${st.numberFrom}-${st.numberTo})")
            } else if (st.numberFrom.isNotBlank()) {
                append(" (od ${st.numberFrom})")
            }
            if (includeMeta) {
                val extra = st.sides.trim().takeIf { it.isNotBlank() }
                    ?: st.region.trim().takeIf { it.isNotBlank() }
                if (!extra.isNullOrBlank()) {
                    append(" · ")
                    append(extra.take(28))
                }
            }
        }

        internal fun matchTownAndStreet(query: String, catalog: List<EcoTown>): Pair<EcoTown, String>? {
            matchTownAndStreetPrefix(query, catalog)?.let { return it }

            // Also support "Street 12, City" format (comma or trailing town name)
            val byNormName = catalog.groupBy { normalize(it.name) }
            if (query.contains(',')) {
                val parts = query.split(',').map { it.trim() }.filter { it.isNotBlank() }
                if (parts.size >= 2) {
                    val lastTownNorm = normalize(parts.last())
                    val hits = byNormName[lastTownNorm]
                    if (!hits.isNullOrEmpty()) {
                        val best = rankHomonymTowns(hits).first()
                        val streetPart = parts.dropLast(1).joinToString(" ").trim()
                        if (streetPart.isNotBlank()) return best to streetPart
                    }
                    val firstTownNorm = normalize(parts.first())
                    val firstHits = byNormName[firstTownNorm]
                    if (!firstHits.isNullOrEmpty()) {
                        val best = rankHomonymTowns(firstHits).first()
                        val streetPart = parts.drop(1).joinToString(" ").trim()
                        if (streetPart.isNotBlank()) return best to streetPart
                    }
                }
            }

            val clean = query.replace(",", " ").replace(Regex("""\s+"""), " ").trim()
            val words = clean.split(" ").filter { it.isNotBlank() }
            if (words.size >= 2) {
                for (wordCount in minOf(3, words.size - 1) downTo 1) {
                    val tailTownNorm = normalize(words.takeLast(wordCount).joinToString(" "))
                    val hits = byNormName[tailTownNorm]
                    if (!hits.isNullOrEmpty()) {
                        val best = rankHomonymTowns(hits).first()
                        val rest = words.dropLast(wordCount).joinToString(" ").trim()
                        if (rest.isNotBlank()) return best to rest
                    }
                }
            }
            return null
        }

        private fun rankHomonymTowns(hits: List<EcoTown>): List<EcoTown> =
            hits.sortedWith(
                compareByDescending<EcoTown> { it.district.equals(it.name, ignoreCase = true) }
                    .thenBy { it.id.toIntOrNull() ?: Int.MAX_VALUE }
            )

        internal fun matchTownAndStreetPrefix(query: String, catalog: List<EcoTown>): Pair<EcoTown, String>? {
            val clean = query.replace(",", " ").replace(Regex("""\s+"""), " ").trim()
            val words = clean.split(" ").filter { it.isNotBlank() }
            if (words.size < 2) return null

            val byNormName = catalog.groupBy { normalize(it.name) }

            // Try 3-word, 2-word, then 1-word Polish town prefixes (e.g. "Zielona Góra", "Bielsko-Biała", "Gdańsk")
            for (wordCount in minOf(3, words.size - 1) downTo 1) {
                val candidateTownNorm = normalize(words.take(wordCount).joinToString(" "))
                val hits = byNormName[candidateTownNorm]
                if (!hits.isNullOrEmpty()) {
                    val best = rankHomonymTowns(hits).first()
                    val rest = words.drop(wordCount).joinToString(" ").trim()
                    if (rest.isNotBlank()) return best to rest
                }
            }
            return null
        }

        internal fun scoreExpandedEntry(entry: EcoStreet, wantedNum: String?): Int {
            var score = 0
            if (wantedNum != null) {
                val wn = wantedNum.lowercase()
                val numInt = wn.filter { it.isDigit() }.toIntOrNull()
                if (entry.numbers.isNotBlank()) {
                    val tokens = entry.numbers.split(',', ';', ' ').map { it.trim().lowercase() }.filter { it.isNotBlank() }
                    when {
                        wn in tokens -> score += 60
                        tokens.any { it.startsWith(wn) } -> score += 30
                    }
                }
                if (score == 0 && numInt != null) {
                    val from = entry.numberFrom.filter { it.isDigit() }.toIntOrNull()
                    val to = entry.numberTo.filter { it.isDigit() }.toIntOrNull()
                    when {
                        from != null && to != null && numInt in from..to -> score += 50
                        from != null && to == null && numInt == from -> score += 45
                        from != null && to == null && numInt > from -> score += 15
                    }
                }
                if (entry.numberFrom.trim().equals(wn, ignoreCase = true) ||
                    entry.numberTo.trim().equals(wn, ignoreCase = true)
                ) {
                    score += 20
                }
            }
            if (entry.numbers.isNotBlank() || entry.numberFrom.isNotBlank() || entry.region.isNotBlank() || entry.sides.isNotBlank()) {
                score += 5
            }
            return score
        }

        internal fun scoreStreetMatch(street: EcoStreet, normStreetWanted: String, wantedNum: String?): Int {
            val cleanTarget = stripStreetPrefix(street.name)
            val normName = normalize(cleanTarget).ifBlank { normalize(street.name) }
            val normRaw = normalize(street.name)
            val normRegion = normalize(street.region)
            val words = normName.split(" ").filter { it.isNotBlank() }

            var score = when {
                normName == normStreetWanted || normRaw == normStreetWanted -> 100
                normName.startsWith(normStreetWanted) || normRaw.startsWith(normStreetWanted) -> 85
                words.any { it.startsWith(normStreetWanted) } -> 75
                normName.contains(normStreetWanted) || normRaw.contains(normStreetWanted) -> 60
                normRegion.isNotBlank() && normRegion.contains(normStreetWanted) -> 45
                else -> 0
            }
            if (score == 0) return 0

            if (wantedNum != null) {
                score += (scoreExpandedEntry(street, wantedNum) / 2)
            }
            return score
        }

        private fun stripHouseNumber(s: String): String =
            s.replace(Regex("""\s+\d+[a-zA-Z]?(/\d+[a-zA-Z]?)?$"""), "").trim()

        internal fun normalize(input: String): String {
            val lower = input.lowercase(Locale("pl", "PL")).replace('ł', 'l')
            val nfd = Normalizer.normalize(lower, Normalizer.Form.NFD)
            return nfd.replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
                .replace(Regex("""[^a-z0-9\s-]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
        }

        private val defaultEcoClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
