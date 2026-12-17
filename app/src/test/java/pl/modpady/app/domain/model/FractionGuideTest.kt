package pl.modpady.app.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FractionGuideTest {

    @Test
    fun everyWasteFractionHasCompleteCleanPolishSegregationGuide() {
        WasteFraction.entries.forEach { fraction ->
            val info = FractionSegregationGuide.forFraction(fraction)
            assertTrue("Missing container label for $fraction", info.containerLabel.isNotBlank())
            assertTrue("Too few putIn items for $fraction", info.putIn.size >= 4)
            assertTrue("Too few doNotPutIn items for $fraction", info.doNotPutIn.size >= 3)

            val allLines = listOf(info.containerLabel) + info.putIn + info.doNotPutIn
            allLines.forEach { line ->
                assertTrue("Blank guide entry for $fraction", line.isNotBlank())
                assertFalse("Em-dash found in $fraction guide: $line", line.contains('\u2014'))
                assertFalse("En-dash found in $fraction guide: $line", line.contains('\u2013'))
                assertFalse("Emoji found in $fraction guide: $line", containsEmoji(line))
            }
        }
    }

    private fun containsEmoji(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (cp in 0x1F300..0x1FAFF || cp in 0x2600..0x27BF) return true
            i += Character.charCount(cp)
        }
        return false
    }
}
