package pl.modpady.app.data.remote

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.modpady.app.domain.model.CityProviderType
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.SupportedCity
import pl.modpady.app.domain.model.WasteFraction
import pl.modpady.app.domain.model.isMunicipalPortalPointId
import java.time.LocalDate

class PolandAllCitiesTest {

    @Test
    fun parsesSmiecioPlanJsonAndPointIdsCleanly() {
        val encoded = SmiecioPlanClient.encodePointId("krakow", "FLORIANA", "3")
        assertTrue(SmiecioPlanClient.isSmiecioPlanPointId(encoded))
        assertTrue(isMunicipalPortalPointId(encoded))
        val decoded = SmiecioPlanClient.decodePointId(encoded)
        assertNotNull(decoded)
        assertEquals("krakow", decoded!!.first)
        assertEquals("FLORIANA", decoded.second)
        assertEquals("3", decoded.third)

        val sampleJson = """
            {
              "city": "krakow",
              "address": "Floriańska 3, Kraków",
              "schedules": [
                {
                  "waste_type": "mixed",
                  "building_type": "multi",
                  "dates": ["2026-12-21", "2026-12-28"]
                },
                {
                  "waste_type": "segregated",
                  "waste_subtype": "paper",
                  "building_type": "multi",
                  "dates": ["2026-12-22"]
                },
                {
                  "waste_type": "segregated",
                  "waste_subtype": "plastic",
                  "building_type": "multi",
                  "dates": ["2026-12-24"]
                },
                {
                  "waste_type": "segregated",
                  "waste_subtype": "glass",
                  "building_type": "multi",
                  "dates": ["2026-12-23"]
                }
              ]
            }
        """.trimIndent()

        val schedule = SmiecioPlanClient.parseScheduleJson(encoded, sampleJson)
        assertEquals(5, schedule.pickups.size)
        assertTrue(schedule.pickups.any { it.second == WasteFraction.ZM && it.first == LocalDate.of(2026, 12, 21) })
        assertTrue(schedule.pickups.any { it.second == WasteFraction.OP && it.first == LocalDate.of(2026, 12, 22) })
        assertTrue(schedule.pickups.any { it.second == WasteFraction.MT && it.first == LocalDate.of(2026, 12, 24) })
        assertTrue(schedule.pickups.any { it.second == WasteFraction.OS && it.first == LocalDate.of(2026, 12, 23) })

        assertEquals(WasteFraction.ZM, EcoHarmonogramClient.mapFractionName("Pojemnik czarny"))
        assertEquals(WasteFraction.MT, EcoHarmonogramClient.mapFractionName("Pojemnik z żółtą klapą"))
        assertEquals(WasteFraction.OP, EcoHarmonogramClient.mapFractionName("Pojemnik niebieski"))
        assertEquals(WasteFraction.OS, EcoHarmonogramClient.mapFractionName("Pojemnik zielony"))
        assertEquals(WasteFraction.BK, EcoHarmonogramClient.mapFractionName("Pojemnik brązowy"))
        assertEquals(null, EcoHarmonogramClient.mapFractionName("Pojemnik czarny (mycie pojemnika)"))
    }

    @Test
    fun parsesTorunHtmlAndMapsFractions() {
        val pointId = TorunMpoClient.encodePointId("397", "10")
        assertTrue(TorunMpoClient.isTorunPointId(pointId))
        val html = """
            <a href="#ko">Zmieszane</a>
            <div id="ko" class="tab-pane"><p>Brak terminów</p></div>
            <div id="tw" class="tab-pane"><table><tr><td>2026-12-21</td></tr></table></div>
            <div id="pa" class="tab-pane"><table><tr><td>2026-12-22</td></tr></table></div>
            <div id="sz" class="tab-pane"><table><tr><td>2026-12-23</td></tr></table></div>
            <div id="bi" class="tab-pane"><table><tr><td>2026-12-24</td></tr></table></div>
        """.trimIndent()

        val schedule = TorunMpoClient.parseScheduleHtml(pointId, html)
        assertEquals(4, schedule.pickups.size)
        assertFalse(schedule.pickups.any { it.second == WasteFraction.ZM })
        assertTrue(schedule.pickups.any { it.second == WasteFraction.MT })
        assertTrue(schedule.pickups.any { it.second == WasteFraction.OP })
        assertTrue(schedule.pickups.any { it.second == WasteFraction.OS })
        assertTrue(schedule.pickups.any { it.second == WasteFraction.BK })
        assertTrue(GitHubUpdateChecker.isNewerVersion("v1.1.0", "1.0.0"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("v1.1.0", "1.1.0"))
    }

    @Test
    fun parsesSosnowiecAndLublinSchedulesCorrectly() {
        val sosId = SosnowiecRemondisClient.encodePointId(51, "10")
        assertTrue(SosnowiecRemondisClient.isSosnowiecPointId(sosId))
        val sosHtml = """
            <table>
              <thead>
                <tr>
                  <th>Miesiąc</th>
                  <th>Zmieszane odpady komunalne</th>
                  <th>Metale i tworzywa sztuczne</th>
                  <th>Bioodpady</th>
                </tr>
              </thead>
              <tbody>
                <tr>
                  <td>Grudzień</td>
                  <td>18, 28</td>
                  <td>21</td>
                  <td>22</td>
                </tr>
              </tbody>
            </table>
        """.trimIndent()
        val sosSchedule = SosnowiecRemondisClient.parseReportHtml(sosId, sosHtml, 2026)
        assertEquals(4, sosSchedule.pickups.size)

        val lubId = LublinKomEkoClient.encodePointId("a", 10, "3")
        assertTrue(LublinKomEkoClient.isLublinPointId(lubId))
        val lubHtml = """
            <table>
              <tr><td>Sektor A</td><td>Abrahama Sterna</td><td>3</td><td>Papier</td><td>2026-12-19</td></tr>
              <tr><td>Sektor A</td><td>Abrahama Sterna</td><td>3</td><td>Zmieszane</td><td>2026-12-21</td></tr>
            </table>
        """.trimIndent()
        val lubSchedule = LublinKomEkoClient.parseScheduleHtml(lubId, lubHtml)
        assertEquals(2, lubSchedule.pickups.size)
    }

    @Test
    fun parsesPiasecznoAndPortalPointIdentification() {
        val piaId = PiasecznoClient.encodePointId("zalesie-dolne")
        assertTrue(PiasecznoClient.isPiasecznoPointId(piaId))
        val loc = LocationModel(
            id = "loc-pia-1",
            name = "Dom",
            streetAddress = "Zalesie Dolne",
            postalCode = "",
            district = "Piaseczno",
            addressPointId = piaId,
        )
        assertFalse(loc.isWarsawProvider)
        assertEquals("Piaseczno", loc.cityDisplayName)

        val (fraction, dates) = PiasecznoClient.parseEventPage(
            "https://odpady.piaseczno.eu/odbior/papier/",
            "<h1>Papier</h1><p>30 listopada 2026, 11 stycznia 2027</p>",
        )
        assertEquals(WasteFraction.OP, fraction)
        assertTrue(dates.contains(LocalDate.of(2026, 11, 30)))
        assertTrue(dates.contains(LocalDate.of(2027, 1, 11)))
    }

    @Test
    fun cityRankingPrioritizesMajorCitiesOverVillageHomonyms() {
        val fakeCatalog = listOf(
            GoogleAddressResolver.WARSAW_CITY,
            GoogleAddressResolver.WROCLAW_CITY,
            SmiecioPlanClient.SUPPORTED_CITIES.first { it.id == "portal:sp:lodz" },
            SupportedCity("eco:9991", "Łódź", "Stęszew", "Wielkopolskie", CityProviderType.ECO_HARMONOGRAM, ecoTownId = "9991"),
            SupportedCity("eco:1731", "Opole", "Opole", "Opolskie", CityProviderType.ECO_HARMONOGRAM, ecoTownId = "1731", isFeatured = true),
            SupportedCity("eco:9992", "Opole", "Parzęczew", "Łódzkie", CityProviderType.ECO_HARMONOGRAM, ecoTownId = "9992"),
        )

        val lodzResult = GoogleAddressResolver.filterAndRankCities("lodz", fakeCatalog)
        assertEquals("portal:sp:lodz", lodzResult.matches.first().id)

        val opoleResult = GoogleAddressResolver.filterAndRankCities("opole", fakeCatalog)
        assertEquals("eco:1731", opoleResult.matches.first().id)

        val kielceResult = GoogleAddressResolver.filterAndRankCities("kielce", fakeCatalog)
        assertEquals("Kielce", kielceResult.unsupportedMajorCityName)
    }
}
