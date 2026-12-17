package pl.modpady.app.data.remote

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.modpady.app.domain.model.AddressSource
import pl.modpady.app.domain.model.AddressSuggestion

class GoogleAddressResolverTest {

    @Test
    fun suggestsConciseNaturalPolishLocationNames() {
        assertEquals("Kochanowskiego", GoogleAddressResolver.suggestShortLocationName("Jana Kochanowskiego 12"))
        assertEquals("Kochanowskiego", GoogleAddressResolver.suggestShortLocationName("J. Kochanowskiego 12"))
        assertEquals("Marszałkowska 1", GoogleAddressResolver.suggestShortLocationName("Marszałkowska 1"))
        assertEquals("Targowa 45", GoogleAddressResolver.suggestShortLocationName("ul. Targowa 45"))
        assertEquals("Kościuszki", GoogleAddressResolver.suggestShortLocationName("Generała Tadeusza Kościuszki 5"))
    }

    @Test
    fun parsesGooglePlacesAutocompletePredictionsWithPolishDiacritics() {
        val sampleJson = """
            {
              "status": "OK",
              "predictions": [
                {
                  "place_id": "ChIJ_bankowy_3_5",
                  "description": "Plac Bankowy 3/5, 00-950 Śródmieście, Warszawa, Polska",
                  "structured_formatting": {
                    "main_text": "Plac Bankowy 3/5",
                    "secondary_text": "00-950 Śródmieście, Warszawa"
                  }
                }
              ]
            }
        """.trimIndent()

        val results = GoogleAddressResolver.parseGoogleAutocompleteJson(sampleJson)
        assertEquals(1, results.size)
        val first = results.first()
        assertEquals("ChIJ_bankowy_3_5", first.placeId)
        assertEquals("Bankowy 3/5", first.streetAddress)
        assertEquals("00-950", first.postalCode)
        assertEquals("Śródmieście", first.district)
        assertEquals(AddressSource.GOOGLE_PLACES, first.source)
    }

    @Test
    fun parsesGooglePlaceDetailsIntoStreetPostalCodeDistrictAndCoords() {
        val detailsJson = """
            {
              "status": "OK",
              "result": {
                "place_id": "ChIJ_marszalkowska_1",
                "formatted_address": "Marszałkowska 1, 00-624 Warszawa, Polska",
                "address_components": [
                  { "long_name": "1", "short_name": "1", "types": ["street_number"] },
                  { "long_name": "Marszałkowska", "short_name": "Marszałkowska", "types": ["route"] },
                  { "long_name": "Śródmieście", "short_name": "Śródmieście", "types": ["sublocality_level_1", "sublocality"] },
                  { "long_name": "Warszawa", "short_name": "Warszawa", "types": ["locality"] },
                  { "long_name": "00-624", "short_name": "00-624", "types": ["postal_code"] }
                ],
                "geometry": {
                  "location": { "lat": 52.2124, "lng": 21.0218 }
                }
              }
            }
        """.trimIndent()

        val parsed = GoogleAddressResolver.parseGooglePlaceDetailsJson(detailsJson)
        assertNotNull(parsed)
        assertEquals("Marszałkowska 1", parsed!!.streetAddress)
        assertEquals("00-624", parsed.postalCode)
        assertEquals("Śródmieście", parsed.district)
        assertEquals(52.2124, parsed.latitude!!, 0.0001)
        assertEquals(21.0218, parsed.longitude!!, 0.0001)
    }

    @Test
    fun parsesNominatimFallbackSuggestionsCleanlyWithoutGoogleApiKey() {
        val nominatimJson = """
            [
              {
                "display_name": "Targowa 45, Praga-Północ, Warszawa, 03-728, Polska",
                "lat": "52.2535",
                "lon": "21.0369",
                "address": {
                  "road": "Targowa",
                  "house_number": "45",
                  "postcode": "03-728",
                  "suburb": "Praga-Północ",
                  "city": "Warszawa"
                }
              }
            ]
        """.trimIndent()

        val suggestions = GoogleAddressResolver.parseNominatimSuggestionsJson(nominatimJson)
        assertEquals(1, suggestions.size)
        val first = suggestions.first()
        assertEquals("Targowa 45", first.streetAddress)
        assertEquals("03-728", first.postalCode)
        assertEquals("Praga-Północ", first.district)
        assertEquals(AddressSource.FALLBACK_GEOCODE, first.source)
    }

    @Test
    fun normalizesPatronStreetsForWarszawa19115AutoMatching() {
        val variants = Warszawa19115Client.buildAddressQueryVariants("ul. Jana Kochanowskiego 12, Bielany")
        assertTrue(variants.contains("Jana Kochanowskiego 12"))
        assertTrue(variants.contains("J. Kochanowskiego 12"))
        assertTrue(variants.contains("Kochanowskiego 12"))

        val multiWordVariants = Warszawa19115Client.buildAddressQueryVariants("Generała Tadeusza Kościuszki 5")
        assertTrue(multiWordVariants.contains("Kościuszki 5"))
    }

    @Test
    fun safelyHandlesShortQueryWithEmptyGoogleApiKey() = runTest {
        val resolver = GoogleAddressResolver(
            warszawa19115Client = Warszawa19115Client(),
            googleApiKey = "",
        )
        val res = resolver.searchSuggestions("Ma")
        assertTrue(res.isEmpty())
    }

    @Test
    fun parsesPhotonDiacriticInsensitiveResponseAndDeduplicatesCandidates() {
        val photonJson = """
            {
              "features": [
                {
                  "geometry": { "coordinates": [20.9113, 52.2283] },
                  "properties": {
                    "street": "Świętokrzyska",
                    "housenumber": "12",
                    "postcode": "00-049",
                    "district": "Śródmieście",
                    "city": "Warszawa"
                  }
                },
                {
                  "geometry": { "coordinates": [20.9113, 52.2283] },
                  "properties": {
                    "street": "Świętokrzyska",
                    "housenumber": "12",
                    "postcode": "00-049",
                    "district": "Śródmieście",
                    "city": "Warszawa"
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = GoogleAddressResolver.parsePhotonSuggestionsJson(photonJson, "swietokrzyska 12")
        val deduped = GoogleAddressResolver.deduplicateSuggestions(parsed)
        assertEquals(1, deduped.size)
        assertEquals("Świętokrzyska 12", deduped.first().streetAddress)
        assertEquals("00-049", deduped.first().postalCode)
        assertEquals("Śródmieście", deduped.first().district)
        assertEquals(52.2283, deduped.first().latitude!!, 0.0001)
    }

    @Test
    fun stripsNeighborhoodsPrefixesAndRanksExactHouseNumbersFirst() {
        val alejeVariants = Warszawa19115Client.buildAddressQueryVariants("Aleje Jerozolimskie 100")
        assertTrue(alejeVariants.contains("Al. Jerozolimskie 100"))
        assertTrue(alejeVariants.contains("Jerozolimskie 100"))

        val placVariants = Warszawa19115Client.buildAddressQueryVariants("Plac Bankowy 3/5")
        assertTrue(placVariants.contains("Pl. Bankowy 3/5"))
        assertTrue(placVariants.contains("Bankowy 3/5"))

        val neighborhoodVariants = Warszawa19115Client.buildAddressQueryVariants("Człuchowska 10 Jelonki Bemowo")
        assertTrue(neighborhoodVariants.contains("Człuchowska 10"))

        val ranked = Warszawa19115Client.rankSuggestions(
            items = listOf(
                AddressSuggestion("1", "CZŁUCHOWSKA 104 01-360 Bemowo", "Człuchowska 104", "01-360", "Bemowo"),
                AddressSuggestion("2", "CZŁUCHOWSKA 10A 01-100 Wola", "Człuchowska 10A", "01-100", "Wola"),
                AddressSuggestion("3", "CZŁUCHOWSKA 10 01-100 Wola", "Człuchowska 10", "01-100", "Wola"),
            ),
            wantedHouseNum = "10",
            wantedPostalCode = null,
        )
        assertEquals("Człuchowska 10", ranked.first().streetAddress)
    }
}
