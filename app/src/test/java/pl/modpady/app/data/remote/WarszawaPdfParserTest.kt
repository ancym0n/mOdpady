package pl.modpady.app.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.modpady.app.domain.model.WasteFraction
import java.time.LocalDate

class WarszawaPdfParserTest {

    private fun loadFixture(name: String): ByteArray =
        requireNotNull(javaClass.classLoader?.getResourceAsStream("fixtures/$name")) {
            "Missing test fixture: fixtures/$name"
        }.use { it.readBytes() }

    @Test
    fun parsesMultiFractionSameDayMarszalkowskaPdf() {
        val parsed = WarszawaPdfParser.parse(loadFixture("marszalkowska_1.pdf"))

        assertNotNull(parsed.addressLine)
        assertTrue(parsed.addressLine!!.contains("Marszałkowska", ignoreCase = true))
        assertNotNull(parsed.horizonStart)
        assertNotNull(parsed.horizonEnd)
        assertTrue("Expected >= 20 pickups, got ${parsed.pickups.size}", parsed.pickups.size >= 20)

        val nov24 = parsed.pickups.filter { it.first == LocalDate.of(2026, 11, 24) }.map { it.second }
        assertTrue(nov24.containsAll(listOf(WasteFraction.OP, WasteFraction.MT, WasteFraction.ZM)))

        val dec1 = parsed.pickups.filter { it.first == LocalDate.of(2026, 12, 1) }.map { it.second }
        assertTrue(dec1.containsAll(listOf(WasteFraction.OP, WasteFraction.MT, WasteFraction.OS, WasteFraction.ZM)))
    }

    @Test
    fun extractsHorizonDatesSpanningYearRollover() {
        val parsed = WarszawaPdfParser.parse(loadFixture("marszalkowska_1.pdf"))
        assertEquals(LocalDate.of(2026, 11, 24), parsed.horizonStart)
        assertTrue(parsed.horizonEnd!!.year >= 2027)
    }

    @Test
    fun normalizesPatronStreetAddressFor19115() {
        val variants = Warszawa19115Client.buildAddressQueryVariants(
            "ul. Jana Kochanowskiego 12, Bielany, Warszawa"
        )
        assertTrue(variants.contains("Jana Kochanowskiego 12"))
        assertTrue(variants.contains("J. Kochanowskiego 12"))
        assertTrue(variants.contains("Kochanowskiego 12"))

        val multiWord = Warszawa19115Client.buildAddressQueryVariants(
            "Generała Tadeusza Kościuszki 5, Warszawa"
        )
        assertTrue(multiWord.contains("Kościuszki 5"))
    }
}
