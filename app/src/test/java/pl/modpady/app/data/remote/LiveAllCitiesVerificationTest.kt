package pl.modpady.app.data.remote

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import pl.modpady.app.domain.model.SupportedCity
import java.io.File

class LiveAllCitiesVerificationTest {

    private data class CityTestCase(
        val cityQuery: String,
        val expectedCityName: String,
        val expectedIdPrefix: String,
        val streetQueries: List<String>,
    )

    @Test
    fun verifiesEveryActiveAndPlannedCityEndToEndLive() = runBlocking {
        Assume.assumeTrue(
            "Live city verification requires LIVE_CITY_CHECK=1 or -DliveCityCheck=true",
            "true".equals(System.getProperty("liveCityCheck"), ignoreCase = true) ||
                "1" == System.getenv("LIVE_CITY_CHECK")
        )

        val warszawaClient = Warszawa19115Client()
        val wroclawClient = WroclawEkosystemClient()
        val ecoClient = EcoHarmonogramClient()
        val smiecioPlanClient = SmiecioPlanClient()
        val bydgoszczClient = BydgoszczProNaturaClient()
        val torunClient = TorunMpoClient()
        val sosnowiecClient = SosnowiecRemondisClient()
        val lublinClient = LublinKomEkoClient()
        val gliwiceClient = GliwiceXlsxClient()
        val piasecznoClient = PiasecznoClient()

        val resolver = GoogleAddressResolver(
            warszawa19115Client = warszawaClient,
            googleApiKey = "",
            wroclawClient = wroclawClient,
            ecoClient = ecoClient,
            smiecioPlanClient = smiecioPlanClient,
            bydgoszczClient = bydgoszczClient,
            torunClient = torunClient,
            sosnowiecClient = sosnowiecClient,
            lublinClient = lublinClient,
            gliwiceClient = gliwiceClient,
            piasecznoClient = piasecznoClient,
        )

        suspend fun fetchForPointId(apid: String, fallbackStreet: String): FetchedSchedule {
            return when {
                WroclawEkosystemClient.isWroclawPointId(apid) -> wroclawClient.fetchSchedule(apid)
                EcoHarmonogramClient.isEcoPointId(apid) -> ecoClient.fetchSchedule(apid, fallbackStreetName = fallbackStreet)
                SmiecioPlanClient.isSmiecioPlanPointId(apid) -> smiecioPlanClient.fetchSchedule(apid)
                BydgoszczProNaturaClient.isBydgoszczPointId(apid) -> bydgoszczClient.fetchSchedule(apid)
                TorunMpoClient.isTorunPointId(apid) -> torunClient.fetchSchedule(apid)
                SosnowiecRemondisClient.isSosnowiecPointId(apid) -> sosnowiecClient.fetchSchedule(apid)
                LublinKomEkoClient.isLublinPointId(apid) -> lublinClient.fetchSchedule(apid)
                GliwiceXlsxClient.isGliwicePointId(apid) -> gliwiceClient.fetchSchedule(apid)
                PiasecznoClient.isPiasecznoPointId(apid) -> piasecznoClient.fetchSchedule(apid)
                else -> warszawaClient.fetchSchedule(apid, includeNonHousing = false)
            }
        }

        val activeCases = listOf(
            CityTestCase("Warszawa", "Warszawa", "warsaw", listOf("Marszałkowska 1", "Świętokrzyska 12")),
            CityTestCase("Wrocław", "Wrocław", "wroclaw", listOf("Świdnicka 12", "Legnicka 55")),
            CityTestCase("Gdańsk", "Gdańsk", "eco:", listOf("Długa 1", "Grunwaldzka 10")),
            CityTestCase("Kraków", "Kraków", "portal:sp:krakow", listOf("Floriańska 3", "Grodzka 10")),
            CityTestCase("Poznań", "Poznań", "portal:sp:poznan", listOf("Półwiejska 10", "Święty Marcin 10")),
            CityTestCase("Łódź", "Łódź", "portal:sp:lodz", listOf("Piotrkowska 10", "Narutowicza 10")),
            CityTestCase("Katowice", "Katowice", "portal:sp:katowice", listOf("Mariacka 1", "3 Maja 10")),
            CityTestCase("Szczecin", "Szczecin", "portal:sp:szczecin", listOf("Aleja Wojska Polskiego 10", "Jagiellońska 10")),
            CityTestCase("Gdynia", "Gdynia", "portal:sp:gdynia", listOf("Świętojańska 10", "10 Lutego 10")),
            CityTestCase("Bydgoszcz", "Bydgoszcz", "portal:bydgoszcz", listOf("Gdańska 10", "Fordońska 10")),
            CityTestCase("Toruń", "Toruń", "portal:torun", listOf("63. Pułku Piechoty 10", "Szeroka 10")),
            CityTestCase("Rzeszów", "Rzeszów", "eco:", listOf("3 Maja 10", "Lwowska 10", "Rejtana 10")),
            CityTestCase("Opole", "Opole", "eco:", listOf("Krakowska 10", "Ozimska 10", "Katowicka 10")),
            CityTestCase("Bielsko-Biała", "Bielsko-Biała", "eco:", listOf("11 Listopada 10", "Warszawska 10", "Cieszyńska 10")),
            CityTestCase("Lublin", "Lublin", "portal:lublin", listOf("Abrahama Sterna 3", "Krakowskie Przedmieście 10")),
            CityTestCase("Zielona Góra", "Zielona Góra", "portal:sp:zielonagora", listOf("Bohaterów Westerplatte 10", "Wrocławska 10")),
            CityTestCase("Gorzów Wielkopolski", "Gorzów Wielkopolski", "portal:sp:gorzow", listOf("Sikorskiego 10", "Chrobrego 10")),
            CityTestCase("Sosnowiec", "Sosnowiec", "portal:sosnowiec", listOf("1 Maja 10", "Modrzejowska 10")),
            CityTestCase("Gliwice", "Gliwice", "portal:gliwice", listOf("Agrestowa 18-20", "Akademicka 12")),
            CityTestCase("Piaseczno", "Piaseczno", "portal:piaseczno", listOf("Zalesie Dolne", "Józefosław")),
            CityTestCase("Białystok", "Białystok", "eco:", listOf("Lipowa 10", "Sienkiewicza 10")),
            CityTestCase("Częstochowa", "Częstochowa", "eco:", listOf("Aleja Najświętszej Maryi Panny 10", "Krakowska 10")),
            CityTestCase("Tychy", "Tychy", "eco:", listOf("Niepodległości 10", "EduKacji 10")),
            CityTestCase("Bytom", "Bytom", "eco:", listOf("Dworcowa 10", "Katowicka 10")),
            CityTestCase("Zabrze", "Zabrze", "eco:", listOf("Wolności 10", "3 Maja 10")),
            CityTestCase("Sopot", "Sopot", "eco:", listOf("Bohaterów Monte Cassino 10", "Niepodległości 700")),
            CityTestCase("Pruszków", "Pruszków", "eco:", listOf("Wojska Polskiego 10", "Kościuszki 10")),
        )

        val reportLines = mutableListOf<String>()
        val failures = mutableListOf<String>()

        for (case in activeCases) {
            val cityRes = resolver.searchSupportedCities(case.cityQuery)
            val matchedCity: SupportedCity? = cityRes.matches.firstOrNull {
                it.id.startsWith(case.expectedIdPrefix) &&
                    EcoHarmonogramClient.normalize(it.name).contains(EcoHarmonogramClient.normalize(case.expectedCityName))
            }
            if (matchedCity == null) {
                failures.add("${case.cityQuery}: city search failed (matches=${cityRes.matches.take(3).map { "${it.name}:${it.id}" }})")
                continue
            }

            resolver.prepareCityForAddressSearch(matchedCity)

            var passedForCity = false
            var lastDiag = "no suggestions"
            for (streetQ in case.streetQueries) {
                val suggestions = runCatching { resolver.searchAddressesInCity(matchedCity, streetQ) }
                    .onFailure { lastDiag = "search error for '$streetQ': ${it.message}" }
                    .getOrDefault(emptyList())
                if (suggestions.isEmpty()) {
                    lastDiag = "empty suggestions for '$streetQ'"
                    continue
                }
                for (cand in suggestions.take(3)) {
                    val apid = cand.addressPointId
                    if (apid.isNullOrBlank()) {
                        lastDiag = "candidate '${cand.streetAddress}' had blank addressPointId"
                        continue
                    }
                    val draft = runCatching { resolver.resolveSuggestion(cand) }.getOrNull()
                    val resolvedApid = draft?.addressPointId
                    if (draft == null || resolvedApid.isNullOrBlank()) {
                        lastDiag = "resolveSuggestion failed for '${cand.streetAddress}'"
                        continue
                    }
                    val sched = runCatching { fetchForPointId(resolvedApid, draft.streetAddress) }
                        .onFailure { lastDiag = "fetchSchedule failed for '${cand.streetAddress}' ($apid): ${it.message}" }
                        .getOrNull()
                    if (sched != null && sched.pickups.isNotEmpty()) {
                        val minDate = sched.pickups.minOf { it.first }
                        val maxDate = sched.pickups.maxOf { it.first }
                        val fracs = sched.pickups.map { it.second.name }.distinct().sorted().joinToString(",")
                        val line = "PASS | ${matchedCity.name} (${matchedCity.id}) | ${cand.streetAddress} | apid=$apid | pickups=${sched.pickups.size} | range=$minDate..$maxDate | fracs=$fracs"
                        println(line)
                        reportLines.add(line)
                        passedForCity = true
                        break
                    } else if (sched != null) {
                        lastDiag = "0 pickups for '${cand.streetAddress}' ($apid)"
                    }
                }
                if (passedForCity) break
            }

            if (!passedForCity) {
                val failLine = "FAIL | ${case.cityQuery} (${matchedCity.id}) | $lastDiag"
                println(failLine)
                reportLines.add(failLine)
                failures.add(failLine)
            }
        }

        val plannedCities = listOf("Olsztyn", "Kielce", "Radom", "Rybnik", "Legionowo", "Marki")
        for (planned in plannedCities) {
            val res = resolver.searchSupportedCities(planned)
            val flagged = res.unsupportedMajorCityName != null
            reportLines.add("PLANNED | $planned | flaggedUnsupported=$flagged (${res.unsupportedMajorCityName})")
            assertTrue("Expected $planned to flag unsupportedMajorCityName", flagged)
        }

        val outFile = File("/home/ancymon/.gemini/antigravity/brain/eac05d87-a7f4-4271-a4e6-8c265be7d32a/scratch/live_cities_verification.txt")
        outFile.parentFile?.mkdirs()
        outFile.writeText(reportLines.joinToString("\n") + "\n")

        assertFalse("Some active cities failed live verification:\n${failures.joinToString("\n")}", failures.isNotEmpty())
        assertTrue(reportLines.isNotEmpty())
    }
}
