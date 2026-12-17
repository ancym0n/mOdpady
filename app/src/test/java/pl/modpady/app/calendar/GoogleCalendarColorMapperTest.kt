package pl.modpady.app.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.modpady.app.domain.model.WasteFraction

class GoogleCalendarColorMapperTest {

    private val standardGooglePalette = listOf(
        CalendarColorEntry("1", 0xFF7986CB.toInt()),  // Lavender
        CalendarColorEntry("2", 0xFF33B679.toInt()),  // Sage
        CalendarColorEntry("3", 0xFF8E24AA.toInt()),  // Grape
        CalendarColorEntry("4", 0xFFE67C73.toInt()),  // Flamingo
        CalendarColorEntry("5", 0xFFF6BF26.toInt()),  // Banana
        CalendarColorEntry("6", 0xFFF4511E.toInt()),  // Tangerine
        CalendarColorEntry("7", 0xFF039BE5.toInt()),  // Peacock
        CalendarColorEntry("8", 0xFF616161.toInt()),  // Graphite
        CalendarColorEntry("9", 0xFF3F51B5.toInt()),  // Blueberry
        CalendarColorEntry("10", 0xFF0B8043.toInt()), // Basil
        CalendarColorEntry("11", 0xFFD50000.toInt()), // Tomato
    )

    @Test
    fun mapsAllEightWasteFractionsToExpectedGoogleCalendarColorKeys() {
        assertEquals("10", GoogleCalendarColorMapper.resolveColor(WasteFraction.OS, standardGooglePalette).colorKey)
        assertEquals("7", GoogleCalendarColorMapper.resolveColor(WasteFraction.OP, standardGooglePalette).colorKey)
        assertEquals("5", GoogleCalendarColorMapper.resolveColor(WasteFraction.MT, standardGooglePalette).colorKey)
        assertEquals("8", GoogleCalendarColorMapper.resolveColor(WasteFraction.ZM, standardGooglePalette).colorKey)
        assertEquals("6", GoogleCalendarColorMapper.resolveColor(WasteFraction.BK, standardGooglePalette).colorKey)
        assertEquals("6", GoogleCalendarColorMapper.resolveColor(WasteFraction.BG, standardGooglePalette).colorKey)
        assertEquals("2", GoogleCalendarColorMapper.resolveColor(WasteFraction.OZ, standardGooglePalette).colorKey)
        assertEquals("3", GoogleCalendarColorMapper.resolveColor(WasteFraction.WG, standardGooglePalette).colorKey)

        // Every resolved entry returns the matching palette ARGB int too
        WasteFraction.entries.forEach { frac ->
            val resolved = GoogleCalendarColorMapper.resolveColor(frac, standardGooglePalette)
            assertNotNull(resolved.colorKey)
            val paletteEntry = standardGooglePalette.first { it.colorKey == resolved.colorKey }
            assertEquals(paletteEntry.colorInt, resolved.colorInt)
        }
    }

    @Test
    fun fallsBackToSecondaryPreferredKeyWhenPrimaryKeyIsMissing() {
        // Palette missing "10" (Basil) and "7" (Peacock), keeping "2" (Sage) and "9" (Blueberry)
        val reducedPalette = standardGooglePalette.filterNot { it.colorKey == "10" || it.colorKey == "7" }

        assertEquals("2", GoogleCalendarColorMapper.resolveColor(WasteFraction.OS, reducedPalette).colorKey)
        assertEquals("9", GoogleCalendarColorMapper.resolveColor(WasteFraction.OP, reducedPalette).colorKey)
    }

    @Test
    fun usesPerceptualRgbNearestFallbackForCustomNonGooglePalette() {
        val customPalette = listOf(
            CalendarColorEntry("custom_blue", 0xFF1A73E8.toInt()),
            CalendarColorEntry("custom_yellow", 0xFFF4B400.toInt()),
            CalendarColorEntry("custom_green", 0xFF0F9D58.toInt()),
            CalendarColorEntry("custom_gray", 0xFF5F6368.toInt()),
            CalendarColorEntry("custom_orange", 0xFFE65100.toInt()),
            CalendarColorEntry("custom_purple", 0xFF7B1FA2.toInt()),
        )

        assertEquals("custom_blue", GoogleCalendarColorMapper.resolveColor(WasteFraction.OP, customPalette).colorKey)
        assertEquals("custom_yellow", GoogleCalendarColorMapper.resolveColor(WasteFraction.MT, customPalette).colorKey)
        assertEquals("custom_green", GoogleCalendarColorMapper.resolveColor(WasteFraction.OS, customPalette).colorKey)
        assertEquals("custom_gray", GoogleCalendarColorMapper.resolveColor(WasteFraction.ZM, customPalette).colorKey)
        assertEquals("custom_orange", GoogleCalendarColorMapper.resolveColor(WasteFraction.BK, customPalette).colorKey)
        assertEquals("custom_purple", GoogleCalendarColorMapper.resolveColor(WasteFraction.WG, customPalette).colorKey)
    }

    @Test
    fun fallsBackToDirectFractionArgbWhenAccountHasNoColorsTable() {
        WasteFraction.entries.forEach { frac ->
            val resolved = GoogleCalendarColorMapper.resolveColor(frac, emptyList())
            assertNull(resolved.colorKey)
            assertEquals(frac.indicatorHex.toInt(), resolved.colorInt)
            assertTrue(resolved.colorInt != 0)
        }
    }
}
