package pl.modpady.app.data.remote

import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.domain.model.WasteFraction
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.zip.Inflater
import kotlin.math.abs
import kotlin.math.hypot

data class ParsedPdfSchedule(
    val addressLine: String?,
    val generatedDate: LocalDate?,
    val horizonStart: LocalDate?,
    val horizonEnd: LocalDate?,
    val pickups: List<Pair<LocalDate, WasteFraction>>,
)

/**
 * Ultralight, zero-dependency pure-Kotlin parser for Warszawa 19115 multi-month schedule PDFs.
 *
 * Parses standard PDF 1.4 objects + FlateDecode streams using JVM's built-in `Inflater`,
 * decodes Identity-H Polish fonts via `/ToUnicode` CMaps, dynamically calibrates `/ImX` XObject
 * fraction icons from each page's bottom legend, and extracts exact `(LocalDate, WasteFraction)`
 * coordinates across all month columns and year rollovers (e.g. Dec 2026 -> Jan 2027).
 */
object WarszawaPdfParser {

    private data class PdfObj(
        val id: Int,
        val header: String,
        val streamBytes: ByteArray?,
    )

    private data class TextItem(
        val x: Float,
        val y: Float,
        val text: String,
    )

    private data class ImageDraw(
        val name: String,
        val width: Float,
        val height: Float,
        val x: Float,
        val y: Float,
    )

    private data class MonthColumn(
        val x: Float,
        val month: Int,
        val year: Int,
        val days: MutableList<Pair<Float, Int>> = mutableListOf(),
    )

    private val yearRegex = Regex("""\b(20\d{2})(?:/(20\d{2}))?\b""")
    private val genDateRegex = Regex("""(\d{2})\.(\d{2})\.(20\d{2})""")
    private val objHeaderRegex = Regex("""(\d+)\s+0\s+obj\b""")
    private val refRegex = Regex("""(\d+)\s+0\s+R""")
    private val fontEntryRegex = Regex("""/(F\d+)\s+(\d+)\s+0\s+R""")
    private val toUnicodeRefRegex = Regex("""/ToUnicode\s+(\d+)\s+0\s+R""")
    private val contentsRefRegex = Regex("""/Contents\s+(\d+)\s+0\s+R""")
    private val contentsArrayRegex = Regex("""/Contents\s*\[([^\]]+)]""")
    private val resourcesRefRegex = Regex("""/Resources\s+(\d+)\s+0\s+R""")
    private val fontDictRefRegex = Regex("""/Font\s+(\d+)\s+0\s+R""")
    private val fontDictInlineRegex = Regex("""/Font\s*<<([^>]+)>>""")
    private val kidsRegex = Regex("""/Kids\s*\[([^\]]+)]""")

    fun parse(pdfBytes: ByteArray): ParsedPdfSchedule {
        if (pdfBytes.size < 16 || String(pdfBytes, 0, 4, StandardCharsets.ISO_8859_1) != "%PDF") {
            throw IllegalArgumentException("Nieprawidłowy nagłówek pliku PDF z 19115")
        }

        val objects = parseObjects(pdfBytes)
        val pageIds = findOrderedPageIds(objects)
        if (pageIds.isEmpty()) {
            throw IllegalArgumentException("Plik PDF nie zawiera stron z harmonogramem")
        }

        var addressLine: String? = null
        var generatedDate: LocalDate? = null
        var headerStartYear: Int? = null

        var currentYear: Int? = null
        var prevMonth: Int? = null
        var horizonStart: LocalDate? = null
        var horizonEnd: LocalDate? = null
        val pickupSet = LinkedHashSet<Pair<LocalDate, WasteFraction>>()

        for (pageId in pageIds) {
            val pageObj = objects[pageId] ?: continue
            val fontCmaps = loadPageFontCmaps(pageObj, objects)
            val contentBytes = loadPageContentStream(pageObj, objects) ?: continue

            val (texts, images) = parseContentStream(contentBytes, fontCmaps)

            // 1. Metadata (year range, address line, generated date)
            for (t in texts) {
                val trimmed = t.text.trim()
                if (trimmed.isEmpty()) continue
                if (t.y > 745f && headerStartYear == null) {
                    yearRegex.find(trimmed)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let {
                        headerStartYear = it
                    }
                }
                if (t.y in 732f..748f && addressLine == null) {
                    addressLine = trimmed
                }
                if (t.y < 52f && generatedDate == null && trimmed.contains("Wygenerowano")) {
                    genDateRegex.find(trimmed)?.let { m ->
                        val d = m.groupValues[1].toIntOrNull()
                        val mo = m.groupValues[2].toIntOrNull()
                        val y = m.groupValues[3].toIntOrNull()
                        if (d != null && mo != null && y != null) {
                            generatedDate = runCatching { LocalDate.of(y, mo, d) }.getOrNull()
                        }
                    }
                }
            }

            // 2. Dynamic per-page legend mapping (/ImX -> WasteFraction)
            val legendMap = buildLegendMap(texts, images)

            // 3. Detect month headers on this page
            val monthHeaders = texts
                .filter { it.y in 690f..722f }
                .mapNotNull { t -> parsePolishMonth(t.text)?.let { m -> t.x to m } }
                .sortedBy { it.first }

            val columns = mutableListOf<MonthColumn>()
            for ((colX, month) in monthHeaders) {
                val year = when {
                    currentYear != null && prevMonth != null -> {
                        if (month < prevMonth) currentYear + 1 else currentYear
                    }
                    currentYear != null -> currentYear
                    else -> {
                        val gd = generatedDate
                        when {
                            gd != null && month < gd.monthValue && gd.monthValue >= 11 && month <= 2 ->
                                gd.year + 1
                            gd != null -> gd.year
                            else -> headerStartYear ?: LocalDate.now(POLAND_ZONE).year
                        }
                    }
                }
                currentYear = year
                prevMonth = month
                columns.add(MonthColumn(colX, month, year))
            }
            if (columns.isEmpty()) continue

            // 4. Collect day rows in each column
            for (t in texts) {
                if (t.y !in 72f..695f) continue
                val trimmed = t.text.trim()
                if (trimmed.isEmpty() || trimmed.length > 2 || !trimmed.all { it.isDigit() }) continue
                val day = trimmed.toIntOrNull() ?: continue
                if (day !in 1..31) continue

                val col = columns.minByOrNull { abs(it.x - t.x) } ?: continue
                if (abs(col.x - t.x) <= 20f) {
                    col.days.add(t.y to day)
                    runCatching { LocalDate.of(col.year, col.month, day) }.getOrNull()?.let { d ->
                        horizonStart = if (horizonStart == null || d.isBefore(horizonStart)) d else horizonStart
                        horizonEnd = if (horizonEnd == null || d.isAfter(horizonEnd)) d else horizonEnd
                    }
                }
            }

            // 5. Map 13x13 schedule icons to (date, fraction)
            for (img in images) {
                if (img.y !in 72f..695f || img.width !in 9f..20f || img.height !in 9f..20f) continue
                val fraction = legendMap[img.name] ?: continue
                val col = findColumnForIcon(columns, img.x) ?: continue
                val nearestRow = col.days.minByOrNull { abs(it.first - img.y) } ?: continue
                if (abs(nearestRow.first - img.y) <= 10f) {
                    runCatching { LocalDate.of(col.year, col.month, nearestRow.second) }
                        .getOrNull()
                        ?.let { date -> pickupSet.add(date to fraction) }
                }
            }
        }

        val sortedPickups = pickupSet.sortedWith(
            compareBy<Pair<LocalDate, WasteFraction>> { it.first }.thenBy { it.second.sortRank }
        )

        return ParsedPdfSchedule(
            addressLine = addressLine,
            generatedDate = generatedDate,
            horizonStart = horizonStart,
            horizonEnd = horizonEnd,
            pickups = sortedPickups,
        )
    }

    private fun parseObjects(raw: ByteArray): Map<Int, PdfObj> {
        val latin = String(raw, StandardCharsets.ISO_8859_1)
        val result = HashMap<Int, PdfObj>(128)
        val matches = objHeaderRegex.findAll(latin).toList()

        for (i in matches.indices) {
            val m = matches[i]
            val id = m.groupValues[1].toIntOrNull() ?: continue
            val start = m.range.last + 1
            val searchLimit = if (i + 1 < matches.size) matches[i + 1].range.first else latin.length
            val endObjIdx = latin.indexOf("endobj", start).takeIf { it in start..searchLimit }
                ?: searchLimit

            val streamKeywordIdx = latin.indexOf("stream", start)
                .takeIf { it in start until endObjIdx }

            if (streamKeywordIdx != null) {
                val header = latin.substring(start, streamKeywordIdx)
                var dataStart = streamKeywordIdx + "stream".length
                if (dataStart < raw.size && raw[dataStart] == '\r'.code.toByte()) dataStart++
                if (dataStart < raw.size && raw[dataStart] == '\n'.code.toByte()) dataStart++
                val endStreamIdx = latin.indexOf("endstream", dataStart)
                    .takeIf { it in dataStart..endObjIdx }
                    ?: endObjIdx
                var dataEnd = endStreamIdx
                while (dataEnd > dataStart && (raw[dataEnd - 1] == '\n'.code.toByte() || raw[dataEnd - 1] == '\r'.code.toByte())) {
                    dataEnd--
                }
                val slice = raw.copyOfRange(dataStart, dataEnd)
                val decoded = if (header.contains("/FlateDecode")) {
                    inflateSafe(slice)
                } else {
                    slice
                }
                result[id] = PdfObj(id, header, decoded)
            } else {
                val header = latin.substring(start, endObjIdx)
                result[id] = PdfObj(id, header, null)
            }
        }
        return result
    }

    private fun findOrderedPageIds(objects: Map<Int, PdfObj>): List<Int> {
        // Follow /Type /Pages -> /Kids for exact page order
        val pagesRoot = objects.values.firstOrNull {
            it.header.contains("/Type /Pages") && !it.header.contains("/Parent")
        } ?: objects.values.firstOrNull { it.header.contains("/Type /Pages") }

        val ordered = mutableListOf<Int>()
        if (pagesRoot != null) {
            collectKids(pagesRoot, objects, ordered, HashSet())
        }
        if (ordered.isEmpty()) {
            // Fallback: all /Type /Page objects sorted by object ID
            objects.values
                .filter { it.header.contains("/Type /Page") && !it.header.contains("/Type /Pages") }
                .sortedBy { it.id }
                .forEach { ordered.add(it.id) }
        }
        return ordered
    }

    private fun collectKids(
        node: PdfObj,
        objects: Map<Int, PdfObj>,
        out: MutableList<Int>,
        visited: MutableSet<Int>,
    ) {
        if (!visited.add(node.id)) return
        if (node.header.contains("/Type /Page") && !node.header.contains("/Type /Pages")) {
            out.add(node.id)
            return
        }
        val kidsMatch = kidsRegex.find(node.header) ?: return
        for (ref in refRegex.findAll(kidsMatch.groupValues[1])) {
            val childId = ref.groupValues[1].toIntOrNull() ?: continue
            val child = objects[childId] ?: continue
            collectKids(child, objects, out, visited)
        }
    }

    private fun loadPageContentStream(pageObj: PdfObj, objects: Map<Int, PdfObj>): ByteArray? {
        contentsRefRegex.find(pageObj.header)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { id ->
            return objects[id]?.streamBytes
        }
        contentsArrayRegex.find(pageObj.header)?.groupValues?.getOrNull(1)?.let { arr ->
            val out = ByteArrayOutputStream()
            for (ref in refRegex.findAll(arr)) {
                val id = ref.groupValues[1].toIntOrNull() ?: continue
                objects[id]?.streamBytes?.let {
                    out.write(it)
                    out.write('\n'.code)
                }
            }
            return out.toByteArray()
        }
        return null
    }

    private fun loadPageFontCmaps(
        pageObj: PdfObj,
        objects: Map<Int, PdfObj>,
    ): Map<String, Map<Int, String>> {
        val result = HashMap<String, Map<Int, String>>()
        val resourcesText = resourcesRefRegex.find(pageObj.header)
            ?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?.let { objects[it]?.header }
            ?: pageObj.header

        val fontDictText = fontDictRefRegex.find(resourcesText)
            ?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?.let { objects[it]?.header }
            ?: fontDictInlineRegex.find(resourcesText)?.groupValues?.getOrNull(1)
            ?: return result

        for (m in fontEntryRegex.findAll(fontDictText)) {
            val fontName = m.groupValues[1]
            val fontObjId = m.groupValues[2].toIntOrNull() ?: continue
            val fontObj = objects[fontObjId] ?: continue
            val toUnicodeId = toUnicodeRefRegex.find(fontObj.header)
                ?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: continue
            val stream = objects[toUnicodeId]?.streamBytes ?: continue
            val cmap = parseToUnicodeCmap(String(stream, StandardCharsets.ISO_8859_1))
            if (cmap.isNotEmpty()) {
                result[fontName] = cmap
            }
        }
        return result
    }

    private fun parseToUnicodeCmap(cmapText: String): Map<Int, String> {
        val cmap = HashMap<Int, String>(128)
        val bfCharBlock = Regex("""beginbfchar(.*?)endbfchar""", RegexOption.DOT_MATCHES_ALL)
        val pairRe = Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>""")
        for (block in bfCharBlock.findAll(cmapText)) {
            for (pair in pairRe.findAll(block.groupValues[1])) {
                val cid = pair.groupValues[1].toIntOrNull(16) ?: continue
                val decoded = decodeUtf16Hex(pair.groupValues[2]) ?: continue
                cmap[cid] = decoded
            }
        }

        val bfRangeBlock = Regex("""beginbfrange(.*?)endbfrange""", RegexOption.DOT_MATCHES_ALL)
        val rangeSimple = Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>""")
        val rangeArray = Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>\s*\[([^\]]+)]""")
        val hexRe = Regex("""<([0-9A-Fa-f]+)>""")

        for (block in bfRangeBlock.findAll(cmapText)) {
            val body = block.groupValues[1]
            for (r in rangeSimple.findAll(body)) {
                val start = r.groupValues[1].toIntOrNull(16) ?: continue
                val end = r.groupValues[2].toIntOrNull(16) ?: continue
                val dst = r.groupValues[3].toIntOrNull(16) ?: continue
                for (code in start..end) {
                    val cp = dst + (code - start)
                    cmap[code] = String(Character.toChars(cp))
                }
            }
            for (r in rangeArray.findAll(body)) {
                val start = r.groupValues[1].toIntOrNull(16) ?: continue
                hexRe.findAll(r.groupValues[3]).forEachIndexed { offset, h ->
                    val decoded = decodeUtf16Hex(h.groupValues[1]) ?: return@forEachIndexed
                    cmap[start + offset] = decoded
                }
            }
        }
        return cmap
    }

    private fun decodeUtf16Hex(hex: String): String? {
        if (hex.length % 2 != 0) return null
        val bytes = ByteArray(hex.length / 2) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return if (bytes.size % 2 == 0) {
            String(bytes, StandardCharsets.UTF_16BE)
        } else {
            String(bytes, StandardCharsets.ISO_8859_1)
        }
    }

    // Minimal PDF content stream tokenizer supporting literal strings (...), hex strings <...>, arrays [...], names /..., numbers, operators.
    private sealed interface Token {
        data class Num(val value: Float) : Token
        data class Name(val value: String) : Token
        data class Str(val bytes: ByteArray) : Token
        data class Arr(val items: List<Token>) : Token
        data class Op(val name: String) : Token
    }

    private fun parseContentStream(
        data: ByteArray,
        fontCmaps: Map<String, Map<Int, String>>,
    ): Pair<List<TextItem>, List<ImageDraw>> {
        val texts = mutableListOf<TextItem>()
        val images = mutableListOf<ImageDraw>()

        val ctmStack = ArrayDeque<FloatArray>()
        var ctm = floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f)

        var currentFont = ""
        var textX = 0f
        var textY = 0f

        val operands = mutableListOf<Token>()
        val tokens = tokenize(data)

        for (tok in tokens) {
            if (tok !is Token.Op) {
                operands.add(tok)
                continue
            }
            when (tok.name) {
                "q" -> ctmStack.addLast(ctm.copyOf())
                "Q" -> if (ctmStack.isNotEmpty()) ctm = ctmStack.removeLast()
                "cm" -> if (operands.size >= 6) {
                    val m = FloatArray(6) { idx ->
                        (operands[operands.size - 6 + idx] as? Token.Num)?.value ?: 0f
                    }
                    ctm = multiplyMatrix(m, ctm)
                }
                "Do" -> {
                    val name = (operands.lastOrNull() as? Token.Name)?.value
                    if (name != null) {
                        images.add(
                            ImageDraw(
                                name = name,
                                width = hypot(ctm[0], ctm[1]),
                                height = hypot(ctm[2], ctm[3]),
                                x = ctm[4],
                                y = ctm[5],
                            )
                        )
                    }
                }
                "BT" -> {
                    textX = 0f
                    textY = 0f
                }
                "Tf" -> {
                    val name = operands.firstOrNull { it is Token.Name } as? Token.Name
                    if (name != null) currentFont = name.value
                }
                "Td", "TD" -> if (operands.size >= 2) {
                    val dx = (operands[operands.size - 2] as? Token.Num)?.value ?: 0f
                    val dy = (operands[operands.size - 1] as? Token.Num)?.value ?: 0f
                    textX += dx
                    textY += dy
                }
                "Tm" -> if (operands.size >= 6) {
                    textX = (operands[operands.size - 2] as? Token.Num)?.value ?: 0f
                    textY = (operands[operands.size - 1] as? Token.Num)?.value ?: 0f
                }
                "Tj" -> {
                    val s = operands.lastOrNull() as? Token.Str
                    if (s != null) {
                        val decoded = decodePdfBytes(s.bytes, fontCmaps[currentFont])
                        if (decoded.isNotBlank()) {
                            texts.add(TextItem(textX, textY, decoded))
                        }
                    }
                }
                "TJ" -> {
                    val arr = operands.lastOrNull() as? Token.Arr
                    if (arr != null) {
                        val sb = StringBuilder()
                        val cmap = fontCmaps[currentFont]
                        for (item in arr.items) {
                            if (item is Token.Str) {
                                sb.append(decodePdfBytes(item.bytes, cmap))
                            }
                        }
                        val combined = sb.toString()
                        if (combined.isNotBlank()) {
                            texts.add(TextItem(textX, textY, combined))
                        }
                    }
                }
            }
            operands.clear()
        }
        return texts to images
    }

    private fun tokenize(data: ByteArray): List<Token> {
        val out = mutableListOf<Token>()
        var i = 0
        val n = data.size

        fun isWs(b: Int) = b == 0 || b == 9 || b == 10 || b == 12 || b == 13 || b == 32
        fun isDelim(b: Int) = b == '('.code || b == ')'.code || b == '<'.code || b == '>'.code ||
            b == '['.code || b == ']'.code || b == '{'.code || b == '}'.code ||
            b == '/'.code || b == '%'.code

        fun readOne(): Token? {
            while (i < n && isWs(data[i].toInt() and 0xFF)) i++
            if (i >= n) return null
            val b = data[i].toInt() and 0xFF

            // Comment
            if (b == '%'.code) {
                while (i < n && data[i] != '\n'.code.toByte() && data[i] != '\r'.code.toByte()) i++
                return readOne()
            }

            // Literal string (...)
            if (b == '('.code) {
                i++
                val buf = ByteArrayOutputStream()
                var depth = 1
                while (i < n && depth > 0) {
                    val ch = data[i].toInt() and 0xFF
                    when {
                        ch == '\\'.code && i + 1 < n -> {
                            val nxt = data[i + 1].toInt() and 0xFF
                            when (nxt) {
                                'n'.code -> { buf.write('\n'.code); i += 2 }
                                'r'.code -> { buf.write('\r'.code); i += 2 }
                                't'.code -> { buf.write('\t'.code); i += 2 }
                                'b'.code -> { buf.write('\b'.code); i += 2 }
                                'f'.code -> { buf.write(12); i += 2 }
                                '('.code, ')'.code, '\\'.code -> { buf.write(nxt); i += 2 }
                                '\r'.code -> {
                                    i += 2
                                    if (i < n && data[i] == '\n'.code.toByte()) i++
                                }
                                '\n'.code -> i += 2
                                in '0'.code..'7'.code -> {
                                    var oct = nxt - '0'.code
                                    i += 2
                                    repeat(2) {
                                        if (i < n) {
                                            val d = data[i].toInt() and 0xFF
                                            if (d in '0'.code..'7'.code) {
                                                oct = (oct shl 3) + (d - '0'.code)
                                                i++
                                            }
                                        }
                                    }
                                    buf.write(oct and 0xFF)
                                }
                                else -> { buf.write(nxt); i += 2 }
                            }
                        }
                        ch == '('.code -> { depth++; buf.write(ch); i++ }
                        ch == ')'.code -> {
                            depth--
                            if (depth > 0) buf.write(ch)
                            i++
                        }
                        else -> { buf.write(ch); i++ }
                    }
                }
                return Token.Str(buf.toByteArray())
            }

            // Hex string <...> (skip << >> dict delimiters)
            if (b == '<'.code) {
                if (i + 1 < n && data[i + 1] == '<'.code.toByte()) {
                    i += 2
                    return Token.Op("<<")
                }
                i++
                val hex = StringBuilder()
                while (i < n && data[i] != '>'.code.toByte()) {
                    val ch = (data[i].toInt() and 0xFF).toChar()
                    if (!ch.isWhitespace()) hex.append(ch)
                    i++
                }
                if (i < n && data[i] == '>'.code.toByte()) i++
                if (hex.length % 2 == 1) hex.append('0')
                val bytes = ByteArray(hex.length / 2) { idx ->
                    hex.substring(idx * 2, idx * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
                }
                return Token.Str(bytes)
            }

            if (b == '>'.code && i + 1 < n && data[i + 1] == '>'.code.toByte()) {
                i += 2
                return Token.Op(">>")
            }

            // Array [...]
            if (b == '['.code) {
                i++
                val items = mutableListOf<Token>()
                while (i < n) {
                    while (i < n && isWs(data[i].toInt() and 0xFF)) i++
                    if (i < n && data[i] == ']'.code.toByte()) {
                        i++
                        break
                    }
                    val item = readOne() ?: break
                    items.add(item)
                }
                return Token.Arr(items)
            }

            // Name /Foo
            if (b == '/'.code) {
                i++
                val start = i
                while (i < n && !isWs(data[i].toInt() and 0xFF) && !isDelim(data[i].toInt() and 0xFF)) i++
                return Token.Name(String(data, start, i - start, StandardCharsets.ISO_8859_1))
            }

            // Number or operator
            val start = i
            while (i < n && !isWs(data[i].toInt() and 0xFF) && !isDelim(data[i].toInt() and 0xFF)) i++
            if (i == start) {
                i++
                return readOne()
            }
            val word = String(data, start, i - start, StandardCharsets.ISO_8859_1)
            val num = word.toFloatOrNull()
            return if (num != null) Token.Num(num) else Token.Op(word)
        }

        while (i < n) {
            val tok = readOne() ?: break
            out.add(tok)
        }
        return out
    }

    private fun decodePdfBytes(bytes: ByteArray, cmap: Map<Int, String>?): String {
        if (cmap == null) return String(bytes, StandardCharsets.ISO_8859_1)
        if (bytes.size >= 2 && bytes.size % 2 == 0) {
            val sb = StringBuilder(bytes.size / 2)
            var matched = 0
            val total = bytes.size / 2
            var idx = 0
            while (idx + 1 < bytes.size) {
                val cid = ((bytes[idx].toInt() and 0xFF) shl 8) or (bytes[idx + 1].toInt() and 0xFF)
                val mapped = cmap[cid]
                if (mapped != null) {
                    sb.append(mapped)
                    matched++
                }
                idx += 2
            }
            if (matched > 0 && matched * 2 >= total) {
                return sb.toString()
            }
        }
        val sb = StringBuilder(bytes.size)
        for (b in bytes) {
            val code = b.toInt() and 0xFF
            val mapped = cmap[code]
            if (mapped != null) sb.append(mapped)
            else if (code in 32..126) sb.append(code.toChar())
        }
        return sb.toString()
    }

    private fun buildLegendMap(
        texts: List<TextItem>,
        images: List<ImageDraw>,
    ): Map<String, WasteFraction> {
        val map = HashMap<String, WasteFraction>()
        val legendIcons = images
            .filter { it.y in 45f..70f && it.width in 7f..14f && it.height in 7f..14f }
            .sortedBy { it.x }
        val legendTexts = texts.filter { it.y in 45f..70f && it.text.isNotBlank() }

        for (icon in legendIcons) {
            val matched = legendTexts
                .filter { it.x > icon.x && (it.x - icon.x) <= 32f && abs(it.y - icon.y) <= 8f }
                .minByOrNull { it.x - icon.x }
                ?.let { WasteFraction.fromLegendLabel(it.text) }
            if (matched != null) {
                map[icon.name] = matched
            }
        }

        if (map.size < legendIcons.size && legendIcons.size == 8) {
            val canonical = listOf(
                WasteFraction.OP,
                WasteFraction.BK,
                WasteFraction.ZM,
                WasteFraction.MT,
                WasteFraction.OS,
                WasteFraction.WG,
                WasteFraction.OZ,
                WasteFraction.BG,
            )
            legendIcons.zip(canonical).forEach { (icon, frac) ->
                map.putIfAbsent(icon.name, frac)
            }
        }
        return map
    }

    private fun findColumnForIcon(columns: List<MonthColumn>, iconX: Float): MonthColumn? {
        for (i in columns.indices) {
            val left = columns[i].x - 8f
            val right = if (i + 1 < columns.size) columns[i + 1].x - 8f else columns[i].x + 170f
            if (iconX >= left && iconX < right) return columns[i]
        }
        return null
    }

    private fun multiplyMatrix(m1: FloatArray, m2: FloatArray): FloatArray = floatArrayOf(
        m1[0] * m2[0] + m1[1] * m2[2],
        m1[0] * m2[1] + m1[1] * m2[3],
        m1[2] * m2[0] + m1[3] * m2[2],
        m1[2] * m2[1] + m1[3] * m2[3],
        m1[4] * m2[0] + m1[5] * m2[2] + m2[4],
        m1[4] * m2[1] + m1[5] * m2[3] + m2[5],
    )

    private fun inflateSafe(compressed: ByteArray): ByteArray? {
        val inflater = Inflater()
        return try {
            inflater.setInput(compressed)
            val out = ByteArrayOutputStream(compressed.size * 2)
            val buf = ByteArray(4096)
            while (!inflater.finished()) {
                val count = inflater.inflate(buf)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    out.write(buf, 0, count)
                }
            }
            out.toByteArray()
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
    }

    private fun parsePolishMonth(raw: String): Int? {
        val norm = raw.trim().uppercase()
            .replace('Ń', 'N')
            .replace('Ś', 'S')
            .replace('Ź', 'Z')
            .replace('Ż', 'Z')
            .replace('Ą', 'A')
            .replace('Ę', 'E')
            .replace('Ó', 'O')
            .replace('Ł', 'L')
            .replace('Ć', 'C')
        return when (norm) {
            "STYCZEN" -> 1
            "LUTY" -> 2
            "MARZEC" -> 3
            "KWIECIEN" -> 4
            "MAJ" -> 5
            "CZERWIEC" -> 6
            "LIPIEC" -> 7
            "SIERPIEN" -> 8
            "WRZESIEN" -> 9
            "PAZDZIERNIK" -> 10
            "LISTOPAD" -> 11
            "GRUDZIEN" -> 12
            else -> null
        }
    }
}
