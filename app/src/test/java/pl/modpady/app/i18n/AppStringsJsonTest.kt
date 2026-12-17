package pl.modpady.app.i18n

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.modpady.app.domain.model.FractionSegregationGuide
import pl.modpady.app.domain.model.PolishDateFormatter
import pl.modpady.app.domain.model.WasteFraction
import java.io.File
import java.time.LocalDate

class AppStringsJsonTest {

    private val strictJson = Json {
        ignoreUnknownKeys = false
        isLenient = false
    }

    private val placeholderRegex = Regex("\\{[a-zA-Z0-9_]+\\}")

    @After
    fun tearDown() {
        AppStringsRepository.resetToDefault()
    }

    private fun resolveLanguageJsonFile(lang: String): File {
        val candidates = listOf(
            File("src/main/assets/i18n/$lang.json"),
            File("app/src/main/assets/i18n/$lang.json"),
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Missing bundled assets/i18n/$lang.json")
    }

    @Test
    fun allSupportedLanguagesParseStrictlyAndValidateLists() {
        assertEquals(listOf("pl", "en", "uk", "tr"), AppStringsRepository.SUPPORTED_LANGUAGES)

        for (lang in AppStringsRepository.SUPPORTED_LANGUAGES) {
            val raw = resolveLanguageJsonFile(lang).readText(Charsets.UTF_8)
            val strictParsed = strictJson.decodeFromString<AppStrings>(raw)
            val repoParsed = AppStringsRepository.parseJson(raw)
            assertEquals("languageCode mismatch for $lang", lang, strictParsed.meta.languageCode)
            assertEquals("mOdpady", strictParsed.app.name)
            assertEquals(strictParsed, repoParsed)

            if (lang == "pl") {
                assertEquals(AppStrings(), repoParsed)
            }

            assertEquals("monthsNominative size for $lang", 12, strictParsed.dates.monthsNominative.size)
            assertEquals("monthsGenitive size for $lang", 12, strictParsed.dates.monthsGenitive.size)
            assertEquals("monthsAbbrev size for $lang", 12, strictParsed.dates.monthsAbbrev.size)
            assertEquals("weekdaysFull size for $lang", 7, strictParsed.dates.weekdaysFull.size)
            assertEquals("weekdaysShort size for $lang", 7, strictParsed.dates.weekdaysShort.size)
            assertEquals("weekdaysCompact size for $lang", 7, strictParsed.dates.weekdaysCompact.size)
            assertEquals("weekdaysHeader size for $lang", 7, strictParsed.calendarGrid.weekdaysHeader.size)
            assertEquals("docWeekdaysShort size for $lang", 7, strictParsed.pdf.docWeekdaysShort.size)

            for (fraction in WasteFraction.entries) {
                val entry = strictParsed.fractions.entryFor(fraction)
                assertTrue("putIn empty/short for $lang.$fraction", entry.putIn.size >= 4)
                assertTrue("doNotPutIn empty/short for $lang.$fraction", entry.doNotPutIn.size >= 3)
            }
        }
    }

    @Test
    fun allBundledTranslationsContainZeroTypographicDashesAndZeroEmoji() {
        for (lang in AppStringsRepository.SUPPORTED_LANGUAGES) {
            val raw = resolveLanguageJsonFile(lang).readText(Charsets.UTF_8)
            assertFalse("$lang.json must not contain em-dash", raw.contains('—'))
            assertFalse("$lang.json must not contain en-dash", raw.contains('–'))
            val hasSurrogateEmoji = raw.any { Character.isSurrogate(it) }
            assertFalse("$lang.json must not contain surrogate emoji", hasSurrogateEmoji)
        }
    }

    @Test
    fun allBundledTranslationsShareKeysAndPlaceholdersWithPolish() {
        val baseTree = Json.parseToJsonElement(resolveLanguageJsonFile("pl").readText(Charsets.UTF_8))
        for (lang in AppStringsRepository.SUPPORTED_LANGUAGES.filter { it != "pl" }) {
            val otherTree = Json.parseToJsonElement(resolveLanguageJsonFile(lang).readText(Charsets.UTF_8))
            assertJsonParity(baseTree, otherTree, lang, "")
        }
    }

    private fun assertJsonParity(
        base: JsonElement,
        other: JsonElement,
        lang: String,
        path: String,
    ) {
        when (base) {
            is JsonObject -> {
                assertTrue("$lang.$path must be object", other is JsonObject)
                val otherObj = other as JsonObject
                assertEquals("Keys mismatch at $lang.$path", base.keys, otherObj.keys)
                for (key in base.keys) {
                    val childPath = if (path.isEmpty()) key else "$path.$key"
                    assertJsonParity(base.getValue(key), otherObj.getValue(key), lang, childPath)
                }
            }
            is JsonArray -> {
                assertTrue("$lang.$path must be array", other is JsonArray)
            }
            is JsonPrimitive -> {
                assertTrue("$lang.$path must be primitive", other is JsonPrimitive)
                val otherPrim = other as JsonPrimitive
                if (base.isString) {
                    assertTrue("$lang.$path must be string", otherPrim.isString)
                    val expectedPlaceholders = placeholderRegex.findAll(base.content).map { it.value }.sorted().toList()
                    val actualPlaceholders = placeholderRegex.findAll(otherPrim.content).map { it.value }.sorted().toList()
                    assertEquals("Placeholder mismatch at $lang.$path", expectedPlaceholders, actualPlaceholders)
                }
            }
        }
    }

    @Test
    fun pluralizationHandlesPolishEnglishUkrainianAndTurkish() {
        // Polish
        AppStringsRepository.setForTesting(AppStringsRepository.parseJson(resolveLanguageJsonFile("pl").readText(Charsets.UTF_8)))
        assertEquals("1 strona", PolishDateFormatter.formatPluralPages(1))
        assertEquals("2 strony", PolishDateFormatter.formatPluralPages(2))
        assertEquals("5 stron", PolishDateFormatter.formatPluralPages(5))
        assertEquals("21 stron", PolishDateFormatter.formatPluralPages(21))
        assertEquals("1 termin", PolishDateFormatter.formatPluralEvents(1))
        assertEquals("2 terminy", PolishDateFormatter.formatPluralEvents(2))
        assertEquals("5 terminów", PolishDateFormatter.formatPluralEvents(5))
        assertEquals("22 terminy", PolishDateFormatter.formatPluralEvents(22))

        // English
        AppStringsRepository.setForTesting(AppStringsRepository.parseJson(resolveLanguageJsonFile("en").readText(Charsets.UTF_8)))
        assertEquals("1 page", PolishDateFormatter.formatPluralPages(1))
        assertEquals("2 pages", PolishDateFormatter.formatPluralPages(2))
        assertEquals("21 pages", PolishDateFormatter.formatPluralPages(21))
        assertEquals("1 date", PolishDateFormatter.formatPluralEvents(1))
        assertEquals("2 dates", PolishDateFormatter.formatPluralEvents(2))
        assertEquals("21 dates", PolishDateFormatter.formatPluralEvents(21))

        // Ukrainian
        AppStringsRepository.setForTesting(AppStringsRepository.parseJson(resolveLanguageJsonFile("uk").readText(Charsets.UTF_8)))
        assertEquals("1 сторінка", PolishDateFormatter.formatPluralPages(1))
        assertEquals("2 сторінки", PolishDateFormatter.formatPluralPages(2))
        assertEquals("5 сторінок", PolishDateFormatter.formatPluralPages(5))
        assertEquals("11 сторінок", PolishDateFormatter.formatPluralPages(11))
        assertEquals("21 сторінка", PolishDateFormatter.formatPluralPages(21))
        assertEquals("1 дата", PolishDateFormatter.formatPluralEvents(1))
        assertEquals("2 дати", PolishDateFormatter.formatPluralEvents(2))
        assertEquals("5 дат", PolishDateFormatter.formatPluralEvents(5))
        assertEquals("21 дата", PolishDateFormatter.formatPluralEvents(21))
        assertEquals("22 записи", PolishDateFormatter.formatPluralEntries(22))
        assertEquals("5 нових дат", PolishDateFormatter.formatPluralTerms(5))

        // Turkish
        AppStringsRepository.setForTesting(AppStringsRepository.parseJson(resolveLanguageJsonFile("tr").readText(Charsets.UTF_8)))
        assertEquals("1 sayfa", PolishDateFormatter.formatPluralPages(1))
        assertEquals("2 sayfa", PolishDateFormatter.formatPluralPages(2))
        assertEquals("5 sayfa", PolishDateFormatter.formatPluralPages(5))
        assertEquals("1 tarih", PolishDateFormatter.formatPluralEvents(1))
        assertEquals("5 tarih", PolishDateFormatter.formatPluralEvents(5))
    }

    @Test
    fun customJsonOverridesPropagateToDomainAndFormatters() {
        val raw = resolveLanguageJsonFile("pl").readText(Charsets.UTF_8)
        val customJson = raw
            .replace("\"displayName\": \"Plastik i metal\"", "\"displayName\": \"Metals and Plastics\"")
            .replace("\"today\": \"Dzisiaj\"", "\"today\": \"Today\"")
            .replace("\"containerLabel\": \"Żółty pojemnik lub worek\"", "\"containerLabel\": \"Yellow bin\"")

        val customStrings = AppStringsRepository.parseJson(customJson)
        AppStringsRepository.setForTesting(customStrings)

        assertEquals("Metals and Plastics", WasteFraction.MT.displayName)
        assertEquals("Yellow bin", FractionSegregationGuide.forFraction(WasteFraction.MT).containerLabel)
        val today = LocalDate.of(2026, 5, 14)
        assertEquals("Today", PolishDateFormatter.relativeCountdown(today, today))
        assertTrue("Value {x}".fmt("x" to 42) == "Value 42")
    }
}
