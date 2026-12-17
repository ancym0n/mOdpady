package pl.modpady.app.calendar

import pl.modpady.app.domain.model.WasteFraction
import kotlin.math.pow
import kotlin.math.sqrt

/** Raw entry read from Android `CalendarContract.Colors` (COLOR_TYPE = TYPE_EVENT). */
data class CalendarColorEntry(
    val colorKey: String,
    val colorInt: Int,
)

/** Resolved native event color ready to write into `EVENT_COLOR_KEY` and `EVENT_COLOR`. */
data class ResolvedCalendarColor(
    val colorKey: String?,
    val colorInt: Int,
)

/**
 * Maps each Warsaw waste fraction to its best native Google Calendar event color
 * using the account's live `CalendarContract.Colors` palette, with perceptual RGB distance
 * fallback and direct ARGB fallback for local / Outlook calendars without a `Colors` table.
 */
object GoogleCalendarColorMapper {

    /**
     * Standard Google Calendar event color palette reference:
     * "1"  Lavender  #7986CB
     * "2"  Sage      #33B679
     * "3"  Grape     #8E24AA
     * "4"  Flamingo  #E67C73
     * "5"  Banana    #F6BF26
     * "6"  Tangerine #F4511E
     * "7"  Peacock   #039BE5 (bright clear blue)
     * "8"  Graphite  #616161
     * "9"  Blueberry #3F51B5
     * "10" Basil     #0B8043
     * "11" Tomato    #D50000
     */
    fun preferredGoogleKeys(fraction: WasteFraction): List<String> = when (fraction) {
        WasteFraction.OS -> listOf("10", "2")   // Szklo -> Basil green (#0B8043), fallback Sage
        WasteFraction.OP -> listOf("7", "9")    // Papier -> Peacock clear blue (#039BE5), fallback Blueberry
        WasteFraction.MT -> listOf("5")         // Metale i tworzywa -> Banana yellow (#F6BF26)
        WasteFraction.ZM -> listOf("8")         // Zmieszane -> Graphite (#616161)
        WasteFraction.BK -> listOf("6", "4")    // Bio -> Tangerine warm brown-orange (#F4511E)
        WasteFraction.BG -> listOf("6", "11")   // Bio gastr. -> Tangerine / Tomato
        WasteFraction.OZ -> listOf("2", "10")   // Zielone -> Sage light green (#33B679)
        WasteFraction.WG -> listOf("3", "1")    // Gabaryty -> Grape purple (#8E24AA)
    }

    fun targetColorInt(fraction: WasteFraction): Int = when (fraction) {
        WasteFraction.OS -> 0xFF0B8043.toInt()
        WasteFraction.OP -> 0xFF039BE5.toInt()
        WasteFraction.MT -> 0xFFF6BF26.toInt()
        WasteFraction.ZM -> 0xFF616161.toInt()
        WasteFraction.BK -> 0xFFF4511E.toInt()
        WasteFraction.BG -> 0xFFE67C73.toInt()
        WasteFraction.OZ -> 0xFF33B679.toInt()
        WasteFraction.WG -> 0xFF8E24AA.toInt()
    }

    fun fallbackColorInt(fraction: WasteFraction): Int = fraction.indicatorHex.toInt()

    fun resolveColor(
        fraction: WasteFraction,
        availableColors: List<CalendarColorEntry>,
    ): ResolvedCalendarColor {
        if (availableColors.isEmpty()) {
            return ResolvedCalendarColor(
                colorKey = null,
                colorInt = fallbackColorInt(fraction),
            )
        }

        val byKey = availableColors.associateBy { it.colorKey.trim() }
        for (preferredKey in preferredGoogleKeys(fraction)) {
            byKey[preferredKey]?.let { entry ->
                return ResolvedCalendarColor(
                    colorKey = entry.colorKey,
                    colorInt = entry.colorInt,
                )
            }
        }

        // Intelligent fallback: closest perceptual color in the account's available palette
        val target = targetColorInt(fraction)
        val nearest = availableColors.minBy { entry -> perceptualColorDistance(target, entry.colorInt) }
        return ResolvedCalendarColor(
            colorKey = nearest.colorKey,
            colorInt = nearest.colorInt,
        )
    }

    /** Redmean weighted perceptual RGB distance (fast, zero Android Color dependencies for JVM tests). */
    internal fun perceptualColorDistance(c1: Int, c2: Int): Double {
        val r1 = (c1 shr 16) and 0xFF
        val g1 = (c1 shr 8) and 0xFF
        val b1 = c1 and 0xFF
        val r2 = (c2 shr 16) and 0xFF
        val g2 = (c2 shr 8) and 0xFF
        val b2 = c2 and 0xFF

        val rMean = (r1 + r2) / 2.0
        val dr = (r1 - r2).toDouble()
        val dg = (g1 - g2).toDouble()
        val db = (b1 - b2).toDouble()

        val wR = 2.0 + rMean / 256.0
        val wG = 4.0
        val wB = 2.0 + (255.0 - rMean) / 256.0
        return sqrt(wR * dr.pow(2) + wG * dg.pow(2) + wB * db.pow(2))
    }
}
