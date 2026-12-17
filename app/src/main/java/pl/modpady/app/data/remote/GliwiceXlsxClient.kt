package pl.modpady.app.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import javax.xml.parsers.SAXParserFactory
import pl.modpady.app.domain.model.AddressSource
import pl.modpady.app.domain.model.AddressSuggestion
import pl.modpady.app.domain.model.CityProviderType
import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.domain.model.SupportedCity
import pl.modpady.app.domain.model.WasteFraction
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

data class GliwiceAddressEntry(
    val normKey: String,
    val displayAddress: String,
    val district: String,
    val pickupsByYear: Map<Int, List<Pair<LocalDate, WasteFraction>>>,
)

/**
 * Native client for Gliwice (`segreguj.gliwice.eu`), decoding official 2026/2027 XLSX schedule workbooks
 * with pure JVM `ZipInputStream` + `XmlPullParser` and holiday pickup-day shifts.
 */
class GliwiceXlsxClient(
    private val http: OkHttpClient = defaultClient,
) {
    private val catalogMutex = Mutex()
    @Volatile
    private var cachedEntries: Map<String, GliwiceAddressEntry> = emptyMap()
    @Volatile
    private var fetchedAtMs: Long = 0L

    suspend fun prepareCatalog() {
        runCatching { getEntriesCatalog() }
    }

    suspend fun getEntriesCatalog(): Map<String, GliwiceAddressEntry> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (cachedEntries.isNotEmpty() && now - fetchedAtMs < CATALOG_TTL_MS) {
            return@withContext cachedEntries
        }
        catalogMutex.withLock {
            val recheck = System.currentTimeMillis()
            if (cachedEntries.isNotEmpty() && recheck - fetchedAtMs < CATALOG_TTL_MS) {
                return@withContext cachedEntries
            }
            val pageHtml = getBytes(PAGE_URL).toString(StandardCharsets.UTF_8)
            val currentYear = LocalDate.now(POLAND_ZONE).year
            val xlsxUrls = XLSX_REGEX.findAll(pageHtml)
                .map { it.value }
                .distinct()
                .filter { url ->
                    val yr = Regex("""(20\d{2})""").findAll(url).lastOrNull()?.groupValues?.get(1)?.toIntOrNull()
                    yr != null && yr >= currentYear
                }
                .toList()
                .ifEmpty {
                    listOf(
                        "https://segreguj.gliwice.eu/wp-content/uploads/2026/12/Kopia-Harmonogram_Gliwice_Zabudowa_Wielorodzinna_2026.xlsx",
                        "https://segreguj.gliwice.eu/wp-content/uploads/2026/12/Harmonogram_Gliwice_Zabudowa_Wielorodzinna_2027.xlsx",
                    )
                }

            val merged = mutableMapOf<String, MutableMap<Int, MutableList<Pair<LocalDate, WasteFraction>>>>()
            val displayByNorm = mutableMapOf<String, String>()
            val districtByNorm = mutableMapOf<String, String>()

            for (url in xlsxUrls) {
                val bytes = runCatching { getBytes(url) }.getOrNull() ?: continue
                val year = Regex("""(20\d{2})""").findAll(url).lastOrNull()?.groupValues?.get(1)?.toIntOrNull()
                    ?: LocalDate.now(POLAND_ZONE).year
                val parsed = parseWorkbook(bytes, year)
                for (entry in parsed) {
                    displayByNorm.putIfAbsent(entry.normKey, entry.displayAddress)
                    if (entry.district.isNotBlank()) {
                        districtByNorm.putIfAbsent(entry.normKey, entry.district)
                    }
                    val yrMap = merged.getOrPut(entry.normKey) { mutableMapOf() }
                    val list = yrMap.getOrPut(year) { mutableListOf() }
                    entry.pickupsByYear[year]?.let { list.addAll(it) }
                }
            }

            val built = merged.mapValues { (normKey, yrMap) ->
                GliwiceAddressEntry(
                    normKey = normKey,
                    displayAddress = displayByNorm[normKey].orEmpty(),
                    district = districtByNorm[normKey].orEmpty(),
                    pickupsByYear = yrMap,
                )
            }
            if (built.isNotEmpty()) {
                cachedEntries = built
                fetchedAtMs = System.currentTimeMillis()
            }
            built
        }
    }

    suspend fun searchInCity(rawStreetQuery: String): List<AddressSuggestion> = withContext(Dispatchers.IO) {
        val clean = rawStreetQuery.trim()
        if (clean.length < 2) return@withContext emptyList()

        val stripped = EcoHarmonogramClient.normalize(
            clean
                .replace(Regex("""(?i)\bgliwic[ea]\b"""), "")
                .replace(Regex("""^\s*(ul\.|ulica|al\.|aleja|pl\.|plac|os\.|osiedle)\s+""", RegexOption.IGNORE_CASE), "")
        )
        if (stripped.length < 2) return@withContext emptyList()

        val catalog = runCatching { getEntriesCatalog() }.getOrDefault(emptyMap())
        catalog.values
            .mapNotNull { entry ->
                val score = when {
                    entry.normKey == stripped -> 100
                    entry.normKey.startsWith(stripped) -> 85
                    entry.normKey.split(" ").any { it.startsWith(stripped) } -> 75
                    entry.normKey.contains(stripped) -> 55
                    else -> 0
                }
                if (score == 0) null else entry to score
            }
            .sortedWith(compareByDescending<Pair<GliwiceAddressEntry, Int>> { it.second }.thenBy { it.first.displayAddress.length })
            .take(8)
            .map { (entry, _) ->
                val dist = entry.district.takeIf { it.isNotBlank() }?.let { "Gliwice · $it" } ?: "Gliwice"
                AddressSuggestion(
                    addressPointId = encodePointId(entry.normKey),
                    fullName = "${entry.displayAddress}, Gliwice",
                    streetAddress = entry.displayAddress,
                    postalCode = "",
                    district = dist,
                    source = AddressSource.MUNICIPAL_PORTAL,
                )
            }
    }

    suspend fun fetchSchedule(encodedPointId: String): FetchedSchedule = withContext(Dispatchers.IO) {
        val normKey = decodePointId(encodedPointId)
            ?: throw Warszawa19115Exception("Nieprawidłowy identyfikator adresu dla Gliwic.")
        val catalog = getEntriesCatalog()
        val entry = catalog[normKey]
            ?: catalog.values.firstOrNull { it.normKey.contains(normKey) }
            ?: throw Warszawa19115Exception("Nie znaleziono harmonogramu dla tego adresu w Gliwicach.")

        val today = LocalDate.now(POLAND_ZONE)
        val horizonStart = today.minusDays(7)
        val horizonEnd = today.plusMonths(4)

        val seen = mutableSetOf<Pair<LocalDate, WasteFraction>>()
        val pickups = mutableListOf<Triple<LocalDate, WasteFraction, String>>()
        for ((_, list) in entry.pickupsByYear) {
            for ((date, fraction) in list) {
                if (!date.isBefore(horizonStart) && !date.isAfter(horizonEnd) && seen.add(date to fraction)) {
                    pickups.add(Triple(date, fraction, "Z"))
                }
            }
        }
        pickups.sortWith(compareBy<Triple<LocalDate, WasteFraction, String>> { it.first }.thenBy { it.second.sortRank })
        FetchedSchedule(
            addressPointId = encodedPointId,
            officialFullName = entry.displayAddress,
            pickups = pickups,
            onDemandFractions = emptyList(),
            horizonStart = pickups.minOfOrNull { it.first } ?: today,
            horizonEnd = pickups.maxOfOrNull { it.first } ?: horizonEnd,
            usedPdf = false,
        )
    }

    private fun getBytes(url: String): ByteArray {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw Warszawa19115Exception("Serwis Gliwic zwrócił błąd HTTP ${resp.code}.")
            }
            return resp.body?.bytes() ?: ByteArray(0)
        }
    }

    companion object {
        private const val PAGE_URL = "https://segreguj.gliwice.eu/harmonogram-wywozu/"
        private const val USER_AGENT = "mOdpady/1.0"
        private const val CATALOG_TTL_MS = 24L * 60L * 60L * 1000L
        const val CITY_ID = "portal:gliwice"
        const val POINT_PREFIX = "gli:"

        val CITY = SupportedCity(
            id = CITY_ID,
            name = "Gliwice",
            district = "Gliwice",
            province = "Śląskie",
            provider = CityProviderType.MUNICIPAL_PORTAL,
            isFeatured = true,
        )

        private val XLSX_REGEX = Regex("""https://segreguj\.gliwice\.eu/wp-content/uploads/[^\s"']+\.xlsx""", RegexOption.IGNORE_CASE)
        private val EXCEL_EPOCH = LocalDate.of(1899, 12, 30)

        private val POLISH_WEEKDAYS = mapOf(
            "poniedzialek" to DayOfWeek.MONDAY,
            "wtorek" to DayOfWeek.TUESDAY,
            "sroda" to DayOfWeek.WEDNESDAY,
            "czwartek" to DayOfWeek.THURSDAY,
            "piatek" to DayOfWeek.FRIDAY,
            "sobota" to DayOfWeek.SATURDAY,
            "niedziela" to DayOfWeek.SUNDAY,
        )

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

        fun isGliwicePointId(pointId: String?): Boolean =
            pointId != null && pointId.startsWith(POINT_PREFIX)

        fun encodePointId(normKey: String): String {
            val b64 = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(normKey.toByteArray(StandardCharsets.UTF_8))
            return "$POINT_PREFIX$b64"
        }

        fun decodePointId(pointId: String): String? {
            if (!pointId.startsWith(POINT_PREFIX)) return null
            return runCatching {
                String(Base64.getUrlDecoder().decode(pointId.removePrefix(POINT_PREFIX)), StandardCharsets.UTF_8)
            }.getOrNull()?.takeIf { it.isNotBlank() }
        }

        internal fun normalizeAddressKey(raw: String): String =
            EcoHarmonogramClient.normalize(raw)
                .replace(Regex("""\b(tbs|zbm|wspolnota|spoldzielnia)\b"""), "")
                .replace(Regex("""\s+"""), " ")
                .trim()

        private const val MAX_ZIP_ENTRY_BYTES = 24 * 1024 * 1024

        private fun readBoundedEntry(zis: ZipInputStream): ByteArray {
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val n = zis.read(buf)
                if (n <= 0) break
                total += n
                if (total > MAX_ZIP_ENTRY_BYTES) {
                    throw IllegalStateException("ZIP entry exceeds size limit.")
                }
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }

        internal fun parseWorkbook(xlsxBytes: ByteArray, year: Int): List<GliwiceAddressEntry> {
            val files = mutableMapOf<String, ByteArray>()
            ZipInputStream(ByteArrayInputStream(xlsxBytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (!entry.isDirectory) {
                        files[entry.name] = readBoundedEntry(zis)
                    }
                }
            }

            val sharedStrings = files["xl/sharedStrings.xml"]?.let(::parseSharedStrings).orEmpty()
            val relsById = files["xl/_rels/workbook.xml.rels"]?.let(::parseWorkbookRels).orEmpty()
            val sheetRefs = files["xl/workbook.xml"]?.let(::parseWorkbookSheets).orEmpty()
            val yearStart = LocalDate.of(year, 1, 1)
            val yearEnd = LocalDate.of(year, 12, 31)

            // Sheet 1: Wywozy za Święta (fraction -> (origDate -> shiftedDate))
            val shifts = mutableMapOf<WasteFraction, MutableMap<LocalDate, LocalDate>>()
            var currentShiftFraction: WasteFraction? = null
            val firstSheetPath = sheetRefs.firstOrNull()?.second?.let { relsById[it] } ?: "xl/worksheets/sheet1.xml"
            files[firstSheetPath]?.let { sheet1 ->
                for (row in parseSheetRows(sheet1, sharedStrings)) {
                    val rowJoined = row.joinToString(" ")
                    val maybeFrac = EcoHarmonogramClient.mapFractionName(rowJoined)
                    if (maybeFrac != null) {
                        currentShiftFraction = maybeFrac
                    }
                    val serialDates = row.mapNotNull { parseExcelDate(it) }
                    if (serialDates.size >= 2) {
                        val frac = currentShiftFraction ?: WasteFraction.ZM
                        shifts.getOrPut(frac) { mutableMapOf() }[serialDates[0]] = serialDates[1]
                    }
                }
            }

            val addressPickups = mutableMapOf<String, MutableList<Pair<LocalDate, WasteFraction>>>()
            val displayMap = mutableMapOf<String, String>()
            val districtMap = mutableMapOf<String, String>()

            sheetRefs.forEachIndexed { idx, (sheetName, rId) ->
                val resolvedPath = rId?.let { relsById[it] } ?: "xl/worksheets/sheet${idx + 1}.xml"
                val sheetBytes = files[resolvedPath] ?: return@forEachIndexed
                val normTitle = EcoHarmonogramClient.normalize(sheetName)
                if (normTitle.contains("mycie") || normTitle.contains("swiet") || normTitle.contains("tekst")) {
                    return@forEachIndexed
                }
                val rows = parseSheetRows(sheetBytes, sharedStrings)
                if (rows.size < 3) return@forEachIndexed

                when {
                    normTitle.contains("zmiesz") -> {
                        for (row in rows.drop(2)) {
                            val rawAddr = row.getOrNull(1)?.trim().orEmpty()
                            if (rawAddr.length < 2) continue
                            val normKey = normalizeAddressKey(rawAddr)
                            displayByRow(normKey, rawAddr, row.getOrNull(2), displayMap, districtMap)
                            val days = parseWeekdays(row.getOrNull(4).orEmpty())
                            val expanded = expandWeekdaysInRange(yearStart, yearEnd, days, shifts[WasteFraction.ZM])
                            addressPickups.getOrPut(normKey) { mutableListOf() }.addAll(expanded.map { it to WasteFraction.ZM })
                        }
                    }
                    normTitle.contains("segreg") -> {
                        for (row in rows.drop(2)) {
                            val rawAddr = row.getOrNull(1)?.trim().orEmpty()
                            if (rawAddr.length < 2) continue
                            val frac = EcoHarmonogramClient.mapFractionName(row.getOrNull(3).orEmpty()) ?: continue
                            val normKey = normalizeAddressKey(rawAddr)
                            displayByRow(normKey, rawAddr, row.getOrNull(2), displayMap, districtMap)
                            val days = parseWeekdays(row.getOrNull(4).orEmpty())
                            val expanded = expandWeekdaysInRange(yearStart, yearEnd, days, shifts[frac])
                            addressPickups.getOrPut(normKey) { mutableListOf() }.addAll(expanded.map { it to frac })
                        }
                    }
                    normTitle.contains("bio") -> {
                        val headerRow = rows[1]
                        for (row in rows.drop(2)) {
                            val rawAddr = row.getOrNull(1)?.trim().orEmpty()
                            if (rawAddr.length < 2) continue
                            val normKey = normalizeAddressKey(rawAddr)
                            displayByRow(normKey, rawAddr, row.getOrNull(2), displayMap, districtMap)
                            for (colIdx in 3 until minOf(row.size, headerRow.size)) {
                                val cellVal = row[colIdx].trim()
                                val monthHead = EcoHarmonogramClient.normalize(headerRow[colIdx])
                                if (cellVal.isBlank()) continue
                                if (monthHead.contains("marzec") && monthHead.contains("listopad")) {
                                    val days = parseWeekdays(cellVal)
                                    val expanded = expandWeekdaysInRange(
                                        LocalDate.of(year, 3, 1),
                                        LocalDate.of(year, 11, 30),
                                        days,
                                        shifts[WasteFraction.BK],
                                    )
                                    addressPickups.getOrPut(normKey) { mutableListOf() }.addAll(expanded.map { it to WasteFraction.BK })
                                } else {
                                    val mNum = POLISH_MONTHS[monthHead] ?: continue
                                    for (d in parseDayTokens(cellVal)) {
                                        val date = runCatching { LocalDate.of(year, mNum, d) }.getOrNull() ?: continue
                                        val shifted = shifts[WasteFraction.BK]?.get(date) ?: date
                                        addressPickups.getOrPut(normKey) { mutableListOf() }.add(shifted to WasteFraction.BK)
                                    }
                                }
                            }
                        }
                    }
                    normTitle.contains("gabaryt") -> {
                        val headerRow = rows[1]
                        for (row in rows.drop(2)) {
                            val rawAddr = row.getOrNull(1)?.trim().orEmpty()
                            if (rawAddr.length < 2) continue
                            val normKey = normalizeAddressKey(rawAddr)
                            displayByRow(normKey, rawAddr, row.getOrNull(2), displayMap, districtMap)
                            for (colIdx in 3 until minOf(row.size, headerRow.size)) {
                                val mNum = POLISH_MONTHS[EcoHarmonogramClient.normalize(headerRow[colIdx])] ?: continue
                                val targetYear = if (colIdx == 3 && mNum == 12) year - 1 else year
                                for (d in parseDayTokens(row[colIdx])) {
                                    val date = runCatching { LocalDate.of(targetYear, mNum, d) }.getOrNull() ?: continue
                                    addressPickups.getOrPut(normKey) { mutableListOf() }.add(date to WasteFraction.WG)
                                }
                            }
                        }
                    }
                }
            }

            return addressPickups.entries.map { (normKey, list) ->
                GliwiceAddressEntry(
                    normKey = normKey,
                    displayAddress = displayMap[normKey].orEmpty(),
                    district = districtMap[normKey].orEmpty(),
                    pickupsByYear = mapOf(year to list),
                )
            }
        }

        private fun displayByRow(
            normKey: String,
            rawAddr: String,
            rawDistrict: String?,
            displayMap: MutableMap<String, String>,
            districtMap: MutableMap<String, String>,
        ) {
            displayMap.putIfAbsent(normKey, formatAddress(rawAddr))
            val dist = rawDistrict?.trim().orEmpty()
            if (dist.isNotBlank()) {
                districtMap.putIfAbsent(normKey, formatAddress(dist))
            }
        }

        private fun formatAddress(raw: String): String =
            raw.trim()
                .replace(Regex("""\s+"""), " ")
                .lowercase(java.util.Locale("pl", "PL"))
                .split(" ")
                .joinToString(" ") { w ->
                    w.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase(java.util.Locale("pl", "PL")) else ch.toString() }
                }

        private fun parseWeekdays(text: String): Set<DayOfWeek> =
            EcoHarmonogramClient.normalize(text)
                .split(',', ';', ' ')
                .mapNotNull { POLISH_WEEKDAYS[it.trim()] }
                .toSet()

        private fun parseDayTokens(text: String): List<Int> =
            text.split(',', ';', ' ').mapNotNull { token ->
                token.trim().toIntOrNull()?.takeIf { it in 1..31 }
            }

        private fun expandWeekdaysInRange(
            start: LocalDate,
            end: LocalDate,
            weekdays: Set<DayOfWeek>,
            shifts: Map<LocalDate, LocalDate>?,
        ): List<LocalDate> {
            if (weekdays.isEmpty()) return emptyList()
            val out = mutableListOf<LocalDate>()
            var cur = start
            while (!cur.isAfter(end)) {
                if (cur.dayOfWeek in weekdays) {
                    out.add(shifts?.get(cur) ?: cur)
                }
                cur = cur.plusDays(1)
            }
            return out
        }

        private fun parseExcelDate(token: String): LocalDate? {
            val serial = token.trim().toDoubleOrNull()?.toLong() ?: return null
            if (serial !in 45000L..48000L) return null
            return EXCEL_EPOCH.plusDays(serial)
        }

        private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
            val out = mutableListOf<String>()
            val parser = SAXParserFactory.newInstance().newSAXParser()
            parser.parse(InputSource(InputStreamReader(ByteArrayInputStream(xmlBytes), StandardCharsets.UTF_8)), object : DefaultHandler() {
                private var inSi = false
                private var inT = false
                private val buf = StringBuilder()

                override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes?) {
                    val tag = localName?.takeIf { it.isNotEmpty() } ?: qName
                    when (tag) {
                        "si" -> { inSi = true; buf.setLength(0) }
                        "t" -> if (inSi) inT = true
                    }
                }

                override fun characters(ch: CharArray, start: Int, length: Int) {
                    if (inSi && inT) buf.append(ch, start, length)
                }

                override fun endElement(uri: String?, localName: String?, qName: String) {
                    val tag = localName?.takeIf { it.isNotEmpty() } ?: qName
                    when (tag) {
                        "t" -> inT = false
                        "si" -> { out.add(buf.toString()); inSi = false }
                    }
                }
            })
            return out
        }

        private fun parseWorkbookRels(xmlBytes: ByteArray): Map<String, String> {
            val out = mutableMapOf<String, String>()
            val parser = SAXParserFactory.newInstance().newSAXParser()
            parser.parse(InputSource(InputStreamReader(ByteArrayInputStream(xmlBytes), StandardCharsets.UTF_8)), object : DefaultHandler() {
                override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes?) {
                    val tag = localName?.takeIf { it.isNotEmpty() } ?: qName
                    if (tag == "Relationship") {
                        val id = attributes?.getValue("Id").orEmpty()
                        val target = attributes?.getValue("Target").orEmpty().trimStart('/')
                        if (id.isNotBlank() && target.isNotBlank()) {
                            out[id] = if (target.startsWith("xl/")) target else "xl/$target"
                        }
                    }
                }
            })
            return out
        }

        private fun parseWorkbookSheets(xmlBytes: ByteArray): List<Pair<String, String?>> {
            val out = mutableListOf<Pair<String, String?>>()
            val parser = SAXParserFactory.newInstance().newSAXParser()
            parser.parse(InputSource(InputStreamReader(ByteArrayInputStream(xmlBytes), StandardCharsets.UTF_8)), object : DefaultHandler() {
                override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes?) {
                    val tag = localName?.takeIf { it.isNotEmpty() } ?: qName
                    if (tag == "sheet") {
                        val name = attributes?.getValue("name") ?: return
                        val rId = attributes.getValue("r:id") ?: attributes.getValue("id")
                        out.add(name to rId)
                    }
                }
            })
            return out
        }

        private fun parseSheetRows(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
            val rows = mutableListOf<List<String>>()
            val parser = SAXParserFactory.newInstance().newSAXParser()
            parser.parse(InputSource(InputStreamReader(ByteArrayInputStream(xmlBytes), StandardCharsets.UTF_8)), object : DefaultHandler() {
                private var curRow: MutableList<String>? = null
                private var curCellIdx = 0
                private var curCellType: String? = null
                private var inV = false
                private var inInlineT = false
                private val vBuf = StringBuilder()

                override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes?) {
                    val tag = localName?.takeIf { it.isNotEmpty() } ?: qName
                    when (tag) {
                        "row" -> curRow = mutableListOf()
                        "c" -> {
                            val ref = attributes?.getValue("r").orEmpty()
                            curCellIdx = colIndexFromRef(ref)
                            curCellType = attributes?.getValue("t")
                            vBuf.setLength(0)
                        }
                        "v" -> inV = true
                        "t" -> if (curCellType == "inlineStr") inInlineT = true
                    }
                }

                override fun characters(ch: CharArray, start: Int, length: Int) {
                    if (inV || inInlineT) vBuf.append(ch, start, length)
                }

                override fun endElement(uri: String?, localName: String?, qName: String) {
                    val tag = localName?.takeIf { it.isNotEmpty() } ?: qName
                    when (tag) {
                        "v" -> inV = false
                        "t" -> inInlineT = false
                        "c" -> {
                            val row = curRow
                            if (row != null) {
                                val rawVal = vBuf.toString()
                                val text = if (curCellType == "s") {
                                    sharedStrings.getOrNull(rawVal.toIntOrNull() ?: -1).orEmpty()
                                } else {
                                    rawVal
                                }
                                while (row.size <= curCellIdx) row.add("")
                                row[curCellIdx] = text
                            }
                        }
                        "row" -> {
                            curRow?.let { if (it.any { cell -> cell.isNotBlank() }) rows.add(it) }
                            curRow = null
                        }
                    }
                }
            })
            return rows
        }

        private fun colIndexFromRef(ref: String): Int {
            var idx = 0
            for (ch in ref) {
                if (ch in 'A'..'Z') {
                    idx = idx * 26 + (ch - 'A' + 1)
                } else {
                    break
                }
            }
            return (idx - 1).coerceAtLeast(0)
        }

        private val defaultClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
