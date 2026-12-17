package pl.modpady.app.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.modpady.app.domain.model.CityProviderType
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.SupportedCity
import pl.modpady.app.domain.model.WasteFraction
import java.time.LocalDate

class PolandProvidersTest {

    @Test
    fun ecoHarmonogramMapsFractionsAndIgnoresPaymentReminders() {
        assertEquals(WasteFraction.ZM, EcoHarmonogramClient.mapFractionName("ODPADY ZMIESZANE"))
        assertEquals(WasteFraction.ZM, EcoHarmonogramClient.mapFractionName("RESZTKOWE"))
        assertEquals(WasteFraction.MT, EcoHarmonogramClient.mapFractionName("METALE I TWORZYWA SZTUCZNE"))
        assertEquals(WasteFraction.OP, EcoHarmonogramClient.mapFractionName("PAPIER I TEKTURA"))
        assertEquals(WasteFraction.OS, EcoHarmonogramClient.mapFractionName("SZKŁO"))
        assertEquals(WasteFraction.BK, EcoHarmonogramClient.mapFractionName("ODPADY BIO"))
        assertEquals(WasteFraction.OZ, EcoHarmonogramClient.mapFractionName("ODPADY ZIELONE"))
        assertEquals(WasteFraction.WG, EcoHarmonogramClient.mapFractionName("WIELKOGABARYTOWE"))
        assertNull(EcoHarmonogramClient.mapFractionName("TERMINY PŁATNOŚCI"))
    }

    @Test
    fun ecoHarmonogramParsesMultiDayScheduleJsonCleanly() {
        val sampleJson = """
            {
              "schedules": [
                {"id": "1", "month": "11", "days": "25;30", "year": "2026", "scheduleDescriptionId": "10"},
                {"id": "2", "month": "12", "days": "2", "year": "2026", "scheduleDescriptionId": "11"},
                {"id": "3", "month": "12", "days": "15", "year": "2026", "scheduleDescriptionId": "12"}
              ],
              "scheduleDescription": [
                {"id": "10", "name": "PAPIER"},
                {"id": "11", "name": "METALE I TWORZYWA SZTUCZNE"},
                {"id": "12", "name": "TERMINY PŁATNOŚCI"}
              ]
            }
        """.trimIndent()

        val fetched = EcoHarmonogramClient.parseSchedulesJson("eco:2149:1001", sampleJson)
        assertEquals(3, fetched.pickups.size)
        assertEquals(LocalDate.of(2026, 11, 25), fetched.pickups[0].first)
        assertEquals(WasteFraction.OP, fetched.pickups[0].second)
        assertEquals(LocalDate.of(2026, 11, 30), fetched.pickups[1].first)
        assertEquals(LocalDate.of(2026, 12, 2), fetched.pickups[2].first)
        assertEquals(WasteFraction.MT, fetched.pickups[2].second)
    }

    @Test
    fun ecoHarmonogramMatchesSingleAndMultiWordTownPrefixes() {
        val catalog = listOf(
            EcoTown(id = "2149", name = "Gdańsk", district = "Gdańsk", province = "Pomorskie"),
            EcoTown(id = "3436", name = "Zielona Góra", district = "Zielona Góra", province = "Lubuskie"),
            EcoTown(id = "1917", name = "Białystok", district = "Białystok", province = "Podlaskie"),
        )
        val m1 = EcoHarmonogramClient.matchTownAndStreetPrefix("Gdansk Dluga 5", catalog)
        assertEquals("2149", m1?.first?.id)
        assertEquals("Dluga 5", m1?.second)

        val m2 = EcoHarmonogramClient.matchTownAndStreetPrefix("Zielona Góra Bohaterów Westerplatte 10", catalog)
        assertEquals("3436", m2?.first?.id)
        assertEquals("Bohaterów Westerplatte 10", m2?.second)
    }

    @Test
    fun ecoHarmonogramMatchesCityLastAndStreetPrefixesCleanly() {
        val catalog = listOf(
            EcoTown(id = "2149", name = "Gdańsk", district = "Gdańsk", province = "Pomorskie"),
            EcoTown(id = "3964", name = "Pruszków", district = "Pruszków", province = "Mazowieckie"),
            EcoTown(id = "5610", name = "Pruszków", district = "Blizanów", province = "Wielkopolskie"),
        )
        val first = EcoHarmonogramClient.matchTownAndStreet("Gdansk Dluga 5", catalog)
        assertEquals("2149", first?.first?.id)
        assertEquals("Dluga 5", first?.second)

        val commaReversed = EcoHarmonogramClient.matchTownAndStreet("Dluga 5, Gdansk", catalog)
        assertEquals("2149", commaReversed?.first?.id)
        assertEquals("Dluga 5", commaReversed?.second)

        val spaceReversed = EcoHarmonogramClient.matchTownAndStreet("Komorowska 10 Pruszkow", catalog)
        assertEquals("3964", spaceReversed?.first?.id)
        assertEquals("Komorowska 10", spaceReversed?.second)

        val streetNiepodleglosci = EcoStreet(id = "1", name = "Aleja Niepodległości", numberFrom = "647", numberTo = "649")
        val streetDluga = EcoStreet(id = "2", name = "Długa", numbers = "1, 2, 5")
        assertTrue(EcoHarmonogramClient.scoreStreetMatch(streetDluga, "dluga", "5") > 0)
        assertTrue(EcoHarmonogramClient.scoreStreetMatch(streetNiepodleglosci, "niepodleglosci", "648") >= 75)
    }

    @Test
    fun filterAndRankCitiesSupportsMajorCitiesHomonymsAndUnsupportedGate() {
        val catalog = listOf(
            GoogleAddressResolver.WARSAW_CITY,
            GoogleAddressResolver.WROCLAW_CITY,
            SmiecioPlanClient.SUPPORTED_CITIES.first { it.id == "portal:sp:krakow" },
            SmiecioPlanClient.SUPPORTED_CITIES.first { it.id == "portal:sp:lodz" },
            SupportedCity("eco:2149", "Gdańsk", "Gdańsk", "Pomorskie", CityProviderType.ECO_HARMONOGRAM, "2149", isFeatured = true),
            SupportedCity("eco:5610", "Pruszków", "Blizanów", "Wielkopolskie", CityProviderType.ECO_HARMONOGRAM, "5610"),
            SupportedCity("eco:3964", "Pruszków", "Pruszków", "Mazowieckie", CityProviderType.ECO_HARMONOGRAM, "3964", isFeatured = true),
            SupportedCity("eco:957", "Łódź", "Stęszew", "Wielkopolskie", CityProviderType.ECO_HARMONOGRAM, "957"),
        )

        val gdansk = GoogleAddressResolver.filterAndRankCities("gdansk", catalog)
        assertEquals("Gdańsk", gdansk.matches.first().name)
        assertNull(gdansk.unsupportedMajorCityName)

        val krakow = GoogleAddressResolver.filterAndRankCities("krakow", catalog)
        assertEquals("portal:sp:krakow", krakow.matches.first().id)
        assertNull(krakow.unsupportedMajorCityName)

        val kielce = GoogleAddressResolver.filterAndRankCities("kielce", catalog)
        assertTrue(kielce.matches.isEmpty())
        assertEquals("Kielce", kielce.unsupportedMajorCityName)

        val lodz = GoogleAddressResolver.filterAndRankCities("lodz", catalog)
        assertEquals("portal:sp:lodz", lodz.matches.first().id)
        assertEquals("Łódź", lodz.matches.first().district)
        assertNull(lodz.unsupportedMajorCityName)

        val pruszkow = GoogleAddressResolver.filterAndRankCities("pruszkow", catalog)
        assertEquals("Pruszków", pruszkow.matches.first().district)
        assertEquals("eco:3964", pruszkow.matches.first().id)

        val warsaw = GoogleAddressResolver.filterAndRankCities("warsz", catalog)
        assertEquals(CityProviderType.WARSAW_19115, warsaw.matches.first().provider)
        assertNull(warsaw.unsupportedMajorCityName)

        val wroclaw = GoogleAddressResolver.filterAndRankCities("wroc", catalog)
        assertEquals(CityProviderType.WROCLAW_EKOSYSTEM, wroclaw.matches.first().provider)
        assertNull(wroclaw.unsupportedMajorCityName)
    }

    @Test
    fun wroclawParsesStreetOptionsAndScheduleDatesCleanly() {
        val html = """
            <select>
              <option value="0">Wybierz ulicę</option>
              <option value="953">Legnicka, ul.</option>
              <option value="103">3 Maja, ul.</option>
            </select>
        """.trimIndent()
        val streets = WroclawEkosystemClient.parseStreetOptionsFromHtml(html)
        assertEquals(2, streets.size)
        assertEquals("Legnicka", streets[0].cleanName)

        val ajaxJson = """{"null":0,"wiadomosc":"<a href=\"https:\/\/ekosystem.wroc.pl\/download\/?action=pdf&#038;kiedy_1=2026-11-25&#038;co_1=zmieszane&#038;kiedy_2=2026-12-01&#038;co_2=BIO&#038;kiedy_3=2026-12-01&#038;co_3=tworzywa\">PDF<\/a>"}"""
        val parsed = WroclawEkosystemClient.parseScheduleResponse("wroclaw:726083", ajaxJson)
        assertEquals(3, parsed.pickups.size)
        assertEquals(LocalDate.of(2026, 11, 25), parsed.pickups[0].first)
        assertEquals(WasteFraction.ZM, parsed.pickups[0].second)
        assertEquals(LocalDate.of(2026, 12, 1), parsed.pickups[1].first)
        assertEquals(WasteFraction.MT, parsed.pickups[1].second)
        assertEquals(WasteFraction.BK, parsed.pickups[2].second)
    }

    @Test
    fun locationModelFormatsNonWarsawCitiesWithoutAppendingWarszawa() {
        val wroc = LocationModel(
            id = "loc-w",
            name = "Dom",
            postalCode = "53-673",
            streetAddress = "Legnicka 16",
            district = "Wrocław",
            addressPointId = "wroclaw:726083",
        )
        assertFalse(wroc.isWarsawProvider)
        assertEquals("Wrocław", wroc.cityDisplayName)
        assertEquals("Legnicka 16, 53-673 Wrocław", wroc.fullAddressLine)

        val waw = LocationModel(
            id = "loc-waw",
            name = "Dom",
            postalCode = "00-624",
            streetAddress = "Marszałkowska 1",
            district = "Śródmieście",
            addressPointId = "123456",
        )
        assertTrue(waw.isWarsawProvider)
        assertEquals("Warszawa", waw.cityDisplayName)
        assertEquals("Marszałkowska 1, 00-624 Warszawa, Śródmieście", waw.fullAddressLine)
    }
}
