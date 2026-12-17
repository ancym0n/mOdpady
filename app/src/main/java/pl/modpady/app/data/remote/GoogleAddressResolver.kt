package pl.modpady.app.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.modpady.app.domain.model.AddressSource
import pl.modpady.app.domain.model.AddressSuggestion
import pl.modpady.app.domain.model.CityProviderType
import pl.modpady.app.domain.model.CitySearchResult
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.ResolvedLocationDraft
import pl.modpady.app.domain.model.SupportedCity
import pl.modpady.app.domain.model.isMunicipalPortalPointId
import java.util.Locale
import java.util.concurrent.TimeUnit

@Serializable
private data class GoogleAutocompleteResponse(
    val status: String = "",
    val predictions: List<GooglePrediction> = emptyList(),
)

@Serializable
private data class GooglePrediction(
    @SerialName("place_id") val placeId: String = "",
    val description: String = "",
    @SerialName("structured_formatting") val structuredFormatting: GoogleStructuredFormatting? = null,
)

@Serializable
private data class GoogleStructuredFormatting(
    @SerialName("main_text") val mainText: String = "",
    @SerialName("secondary_text") val secondaryText: String = "",
)

@Serializable
private data class GooglePlaceDetailsResponse(
    val status: String = "",
    val result: GooglePlaceResult? = null,
)

@Serializable
private data class GoogleGeocodeResponse(
    val status: String = "",
    val results: List<GooglePlaceResult> = emptyList(),
)

@Serializable
private data class GooglePlaceResult(
    @SerialName("place_id") val placeId: String? = null,
    @SerialName("formatted_address") val formattedAddress: String = "",
    @SerialName("address_components") val addressComponents: List<GoogleAddressComponent> = emptyList(),
    val geometry: GoogleGeometry? = null,
)

@Serializable
private data class GoogleAddressComponent(
    @SerialName("long_name") val longName: String = "",
    @SerialName("short_name") val shortName: String = "",
    val types: List<String> = emptyList(),
)

@Serializable
private data class GoogleGeometry(
    val location: GoogleLatLng? = null,
)

@Serializable
private data class GoogleLatLng(
    val lat: Double,
    val lng: Double,
)

@Serializable
private data class NominatimSearchItem(
    @SerialName("display_name") val displayName: String = "",
    val lat: String = "",
    val lon: String = "",
    val address: NominatimAddress? = null,
)

@Serializable
private data class NominatimAddress(
    val road: String? = null,
    @SerialName("house_number") val houseNumber: String? = null,
    val postcode: String? = null,
    val suburb: String? = null,
    @SerialName("city_district") val cityDistrict: String? = null,
    val quarter: String? = null,
    val city: String? = null,
)

@Serializable
private data class PhotonResponse(
    val features: List<PhotonFeature> = emptyList(),
)

@Serializable
private data class PhotonFeature(
    val geometry: PhotonGeometry? = null,
    val properties: PhotonProperties? = null,
)

@Serializable
private data class PhotonGeometry(
    val coordinates: List<Double> = emptyList(), // [lon, lat]
)

@Serializable
private data class PhotonProperties(
    val name: String? = null,
    val street: String? = null,
    val housenumber: String? = null,
    val postcode: String? = null,
    val district: String? = null,
    val locality: String? = null,
    val city: String? = null,
    val countrycode: String? = null,
)

data class ParsedGoogleAddress(
    val placeId: String?,
    val formattedAddress: String,
    val streetAddress: String,
    val postalCode: String,
    val district: String,
    val latitude: Double?,
    val longitude: Double?,
)

/**
 * Multi-stage Warsaw address search and resolution engine:
 * 1. Google Places / Geocoding (when API key configured),
 * 2. Official Warszawa 19115 autocomplete (with prefix/osiedle/patron normalization & exact house-number ranking),
 * 3. Diacritic-insensitive Photon (Komoot OSM) + Nominatim fallback that restores full Polish
 *    diacritics (e.g. "swietokrzyska 12" -> "Świętokrzyska 12, 00-049 Śródmieście") and automatically
 *    re-links the official Warszawa 19115 `addressPointId`.
 */
class GoogleAddressResolver(
    private val warszawa19115Client: Warszawa19115Client,
    private val googleApiKey: String,
    private val http: OkHttpClient = defaultHttpClient,
    private val wroclawClient: WroclawEkosystemClient = WroclawEkosystemClient(),
    private val ecoClient: EcoHarmonogramClient = EcoHarmonogramClient(),
    private val smiecioPlanClient: SmiecioPlanClient = SmiecioPlanClient(),
    private val bydgoszczClient: BydgoszczProNaturaClient = BydgoszczProNaturaClient(),
    private val torunClient: TorunMpoClient = TorunMpoClient(),
    private val sosnowiecClient: SosnowiecRemondisClient = SosnowiecRemondisClient(),
    private val lublinClient: LublinKomEkoClient = LublinKomEkoClient(),
    private val gliwiceClient: GliwiceXlsxClient = GliwiceXlsxClient(),
    private val piasecznoClient: PiasecznoClient = PiasecznoClient(),
) {
    suspend fun preloadCityCatalog(): Boolean =
        runCatching { ecoClient.getTownCatalog().isNotEmpty() }.getOrDefault(false)

    suspend fun searchSupportedCities(rawQuery: String): CitySearchResult = withContext(Dispatchers.IO) {
        val ecoTowns = runCatching { ecoClient.getTownCatalog() }.getOrNull()
        val catalogLoaded = ecoTowns != null && ecoTowns.isNotEmpty()
        if (ecoTowns == null) {
            return@withContext filterAndRankCities(rawQuery, PORTAL_AND_FEATURED_CITIES, catalogLoaded = false)
        }

        val featuredIds = FEATURED_ECO_TOWN_IDS
        val allCities = buildList {
            add(WARSAW_CITY)
            add(WROCLAW_CITY)
            addAll(PORTAL_CITIES)
            for (town in ecoTowns) {
                val normName = EcoHarmonogramClient.normalize(town.name)
                if ((normName == "warszawa" || normName == "wroclaw") &&
                    town.district.equals(town.name, ignoreCase = true)
                ) {
                    continue
                }
                add(
                    SupportedCity(
                        id = "eco:${town.id}",
                        name = town.name.trim(),
                        district = town.district.trim(),
                        province = town.province.trim(),
                        provider = CityProviderType.ECO_HARMONOGRAM,
                        ecoTownId = town.id,
                        isFeatured = town.id in featuredIds,
                    )
                )
            }
        }
        filterAndRankCities(rawQuery, allCities, catalogLoaded = catalogLoaded)
    }

    suspend fun prepareCityForAddressSearch(city: SupportedCity) {
        when (city.provider) {
            CityProviderType.WROCLAW_EKOSYSTEM -> wroclawClient.prepareCatalog()
            CityProviderType.ECO_HARMONOGRAM ->
                city.ecoTownId?.let { runCatching { ecoClient.prepareTown(it) } }
            CityProviderType.MUNICIPAL_PORTAL -> when (city.id) {
                BydgoszczProNaturaClient.CITY_ID -> bydgoszczClient.prepareCatalog()
                TorunMpoClient.CITY_ID -> torunClient.prepareCatalog()
                SosnowiecRemondisClient.CITY_ID -> sosnowiecClient.prepareCatalog()
                LublinKomEkoClient.CITY_ID -> lublinClient.prepareCatalog()
                GliwiceXlsxClient.CITY_ID -> gliwiceClient.prepareCatalog()
                PiasecznoClient.CITY_ID -> piasecznoClient.prepareCatalog()
            }
            CityProviderType.WARSAW_19115 -> Unit
        }
    }

    suspend fun searchAddressesInCity(
        city: SupportedCity,
        rawStreetQuery: String,
    ): List<AddressSuggestion> = withContext(Dispatchers.IO) {
        val query = rawStreetQuery.trim()
        when (city.provider) {
            CityProviderType.WARSAW_19115 -> {
                val cleaned = query
                    .replace(Regex("""(?i)\bwarszaw[ayąę]?\b"""), "")
                    .replace(",", " ")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                if (cleaned.length < 3) return@withContext emptyList()
                searchWarsawAddresses(cleaned)
            }
            CityProviderType.WROCLAW_EKOSYSTEM -> wroclawClient.searchInCity(query)
            CityProviderType.ECO_HARMONOGRAM -> {
                val townId = city.ecoTownId ?: return@withContext emptyList()
                val town = EcoTown(
                    id = townId,
                    name = city.name,
                    district = city.district,
                    province = city.province,
                )
                ecoClient.searchInTown(town, query)
            }
            CityProviderType.MUNICIPAL_PORTAL -> when {
                SmiecioPlanClient.citySlugForId(city.id) != null -> {
                    val slug = SmiecioPlanClient.citySlugForId(city.id)!!
                    smiecioPlanClient.searchInCity(slug, city.name, query)
                }
                city.id == BydgoszczProNaturaClient.CITY_ID -> bydgoszczClient.searchInCity(query)
                city.id == TorunMpoClient.CITY_ID -> torunClient.searchInCity(query)
                city.id == SosnowiecRemondisClient.CITY_ID -> sosnowiecClient.searchInCity(query)
                city.id == LublinKomEkoClient.CITY_ID -> lublinClient.searchInCity(query)
                city.id == GliwiceXlsxClient.CITY_ID -> gliwiceClient.searchInCity(query)
                city.id == PiasecznoClient.CITY_ID -> piasecznoClient.searchInCity(query)
                else -> emptyList()
            }
        }
    }

    suspend fun inferCityForLocation(location: LocationModel): SupportedCity? = withContext(Dispatchers.IO) {
        val apid = location.addressPointId
        when {
            location.isWarsawProvider -> WARSAW_CITY
            WroclawEkosystemClient.isWroclawPointId(apid) -> WROCLAW_CITY
            SmiecioPlanClient.isSmiecioPlanPointId(apid) -> {
                val slug = SmiecioPlanClient.decodePointId(apid.orEmpty())?.first
                SmiecioPlanClient.SUPPORTED_CITIES.firstOrNull { it.id == "portal:sp:$slug" }
            }
            BydgoszczProNaturaClient.isBydgoszczPointId(apid) -> BydgoszczProNaturaClient.CITY
            TorunMpoClient.isTorunPointId(apid) -> TorunMpoClient.CITY
            SosnowiecRemondisClient.isSosnowiecPointId(apid) -> SosnowiecRemondisClient.CITY
            LublinKomEkoClient.isLublinPointId(apid) -> LublinKomEkoClient.CITY
            GliwiceXlsxClient.isGliwicePointId(apid) -> GliwiceXlsxClient.CITY
            PiasecznoClient.isPiasecznoPointId(apid) -> PiasecznoClient.CITY
            EcoHarmonogramClient.isEcoPointId(apid) -> {
                val townId = EcoHarmonogramClient.decodePointId(apid.orEmpty())?.first
                    ?: return@withContext null
                val fromCatalog = runCatching { ecoClient.getTownCatalog() }
                    .getOrDefault(emptyList())
                    .firstOrNull { it.id == townId }
                if (fromCatalog != null) {
                    SupportedCity(
                        id = "eco:${fromCatalog.id}",
                        name = fromCatalog.name,
                        district = fromCatalog.district,
                        province = fromCatalog.province,
                        provider = CityProviderType.ECO_HARMONOGRAM,
                        ecoTownId = fromCatalog.id,
                    )
                } else {
                    SupportedCity(
                        id = "eco:$townId",
                        name = location.district.ifBlank { "Polska" },
                        district = location.district,
                        provider = CityProviderType.ECO_HARMONOGRAM,
                        ecoTownId = townId,
                    )
                }
            }
            else -> null
        }
    }

    suspend fun resolveTypedAddressInCity(
        city: SupportedCity,
        rawStreet: String,
        rawPostalCode: String,
    ): ResolvedLocationDraft = withContext(Dispatchers.IO) {
        val cleanStreet = rawStreet.trim()
        val cleanPc = rawPostalCode.trim()
        val combined = listOf(cleanStreet, cleanPc).filter { it.isNotBlank() }.joinToString(" ")
        val firstHit = runCatching { searchAddressesInCity(city, combined).firstOrNull() }.getOrNull()
        if (firstHit != null) {
            return@withContext resolveSuggestion(firstHit)
        }
        if (city.provider == CityProviderType.WARSAW_19115) {
            return@withContext resolveTypedAddress(cleanStreet, cleanPc, city.name)
        }
        val coords = geocodePolandAddress(cleanStreet, city.name)
        ResolvedLocationDraft(
            suggestedName = suggestShortLocationName(cleanStreet),
            streetAddress = cleanStreetDisplay(cleanStreet),
            postalCode = cleanPc,
            district = city.name,
            officialFullName = null,
            addressPointId = null,
            latitude = coords.first,
            longitude = coords.second,
            matched19115 = false,
            source = AddressSource.FALLBACK_GEOCODE,
        )
    }

    suspend fun searchSuggestions(rawQuery: String): List<AddressSuggestion> = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        if (query.length < 3) return@withContext emptyList()

        // 0. Dedicated Polish city / nationwide municipal clients when user types a city name
        val fromWroclaw = runCatching { wroclawClient.searchAddress(query) }.getOrDefault(emptyList())
        if (fromWroclaw.isNotEmpty()) {
            return@withContext deduplicateSuggestions(fromWroclaw).take(7)
        }
        val fromEco = runCatching { ecoClient.searchAddress(query) }.getOrDefault(emptyList())
        if (fromEco.isNotEmpty()) {
            return@withContext deduplicateSuggestions(fromEco).take(7)
        }

        searchWarsawAddresses(query)
    }

    private suspend fun searchWarsawAddresses(query: String): List<AddressSuggestion> {
        val wantedNum = Warszawa19115Client.extractHouseNumber(query)

        // 1. Primary: Google Places Autocomplete API (when key is configured)
        if (googleApiKey.isNotBlank()) {
            val googlePlaces = runCatching { fetchGooglePlacesAutocomplete(query) }.getOrDefault(emptyList())
            if (googlePlaces.isNotEmpty()) {
                return deduplicateSuggestions(googlePlaces).take(7)
            }
            val googleGeocoded = runCatching { fetchGoogleGeocodeSuggestions(query) }.getOrDefault(emptyList())
            if (googleGeocoded.isNotEmpty()) {
                return deduplicateSuggestions(googleGeocoded).take(7)
            }
        }

        // 2. Direct official Warszawa 19115 autocomplete
        val from19115 = runCatching { warszawa19115Client.searchAddresses(query) }.getOrDefault(emptyList())
        val hasExact19115Match = wantedNum == null ||
            from19115.any { Warszawa19115Client.extractHouseNumber(it.streetAddress) == wantedNum }
        if (from19115.isNotEmpty() && hasExact19115Match) {
            return deduplicateSuggestions(from19115).take(7)
        }

        // 3. Diacritic-insensitive OSM lookup (Photon primary, Nominatim fallback)
        // Restores Polish letters (e.g. "swietokrzyska 12" -> "Świętokrzyska 12") and re-links with 19115!
        val geoCandidates = fetchDiacriticInsensitiveWarsawCandidates(query)
        val linkedFromGeo = mutableListOf<AddressSuggestion>()

        for (candidate in geoCandidates.take(3)) {
            val streetQuery = candidate.streetAddress.trim()
            if (streetQuery.length < 3) continue
            val reQueried19115 = runCatching {
                val withPc = if (candidate.postalCode.isNotBlank()) "$streetQuery ${candidate.postalCode}" else streetQuery
                warszawa19115Client.searchAddresses(withPc).ifEmpty {
                    warszawa19115Client.searchAddresses(streetQuery)
                }
            }.getOrDefault(emptyList())

            if (reQueried19115.isNotEmpty()) {
                reQueried19115.forEach { matched ->
                    val sameNum = wantedNum != null &&
                        Warszawa19115Client.extractHouseNumber(matched.streetAddress) == wantedNum
                    linkedFromGeo.add(
                        if (sameNum && candidate.latitude != null && candidate.longitude != null) {
                            matched.copy(latitude = candidate.latitude, longitude = candidate.longitude)
                        } else {
                            matched
                        }
                    )
                }
                break
            }
        }

        val combined = buildList {
            addAll(linkedFromGeo)
            addAll(from19115)
            if (linkedFromGeo.isEmpty()) addAll(geoCandidates)
        }
        val ranked = Warszawa19115Client.rankSuggestions(deduplicateSuggestions(combined), wantedNum, null)
        return ranked.take(7)
    }

    /**
     * Resolves a selected suggestion into a complete draft:
     * - enriches street, postal code, district & coordinates via Google / Photon / Nominatim,
     * - restores Polish diacritics if needed so Warszawa 19115 always matches the exact `addressPointId`.
     */
    suspend fun resolveSuggestion(suggestion: AddressSuggestion): ResolvedLocationDraft =
        withContext(Dispatchers.IO) {
            // Fast path for non-Warsaw verified municipal providers (Wrocław / EcoHarmonogram / Municipal Portals)
            if (WroclawEkosystemClient.isWroclawPointId(suggestion.addressPointId) ||
                EcoHarmonogramClient.isEcoPointId(suggestion.addressPointId) ||
                suggestion.source == AddressSource.MUNICIPAL_PORTAL ||
                isMunicipalPortalPointId(suggestion.addressPointId)
            ) {
                val city = suggestion.district.trim().ifEmpty { "Polska" }
                val coords = if (suggestion.latitude != null && suggestion.longitude != null) {
                    suggestion.latitude to suggestion.longitude
                } else {
                    geocodePolandAddress(suggestion.streetAddress, city)
                }
                return@withContext ResolvedLocationDraft(
                    suggestedName = suggestShortLocationName(suggestion.streetAddress),
                    streetAddress = cleanStreetDisplay(suggestion.streetAddress),
                    postalCode = suggestion.postalCode.trim(),
                    district = city,
                    officialFullName = suggestion.fullName.takeIf { it.isNotBlank() },
                    addressPointId = suggestion.addressPointId,
                    latitude = coords.first,
                    longitude = coords.second,
                    matched19115 = true,
                    source = suggestion.source,
                )
            }

            var street = suggestion.streetAddress.trim()
            var postalCode = suggestion.postalCode.trim()
            var district = suggestion.district.trim().ifEmpty { "Warszawa" }
            var officialFullName: String? = suggestion.fullName.takeIf { it.isNotBlank() }
            var addressPointId: String? = suggestion.addressPointId.takeIf { it.isNotBlank() }
            var lat: Double? = suggestion.latitude
            var lon: Double? = suggestion.longitude
            var source = suggestion.source

            // 1. Enrich via Google Place Details if this came from Google Places Autocomplete
            if (!suggestion.placeId.isNullOrBlank() && googleApiKey.isNotBlank()) {
                val details = runCatching { fetchGooglePlaceDetails(suggestion.placeId) }.getOrNull()
                if (details != null) {
                    if (details.streetAddress.isNotBlank()) street = details.streetAddress
                    if (details.postalCode.isNotBlank()) postalCode = details.postalCode
                    if (details.district.isNotBlank()) district = details.district
                    if (details.latitude != null && details.longitude != null) {
                        lat = details.latitude
                        lon = details.longitude
                    }
                    source = AddressSource.GOOGLE_PLACES
                }
            }

            // 2. If coordinates, postal code, or 19115 point are missing, enrich via Google or Photon/Nominatim
            // This also restores Polish diacritics (e.g. "swietokrzyska 12" -> "Świętokrzyska 12, 00-049 Śródmieście")
            if ((lat == null || lon == null || postalCode.isBlank() || addressPointId.isNullOrBlank()) && street.isNotBlank()) {
                val geocodedGoogle = if (googleApiKey.isNotBlank()) {
                    runCatching { fetchGoogleGeocodeFirst("$street, $postalCode Warszawa") }.getOrNull()
                } else null

                if (geocodedGoogle != null) {
                    if (geocodedGoogle.streetAddress.isNotBlank()) street = geocodedGoogle.streetAddress
                    if (postalCode.isBlank() && geocodedGoogle.postalCode.isNotBlank()) postalCode = geocodedGoogle.postalCode
                    if (district.equals("Warszawa", ignoreCase = true) && geocodedGoogle.district.isNotBlank()) {
                        district = geocodedGoogle.district
                    }
                    if (lat == null || lon == null) {
                        lat = geocodedGoogle.latitude
                        lon = geocodedGoogle.longitude
                    }
                } else {
                    val geoFallback = fetchDiacriticInsensitiveWarsawCandidates(
                        listOf(street, postalCode).filter { it.isNotBlank() }.joinToString(" ")
                    ).firstOrNull()
                    if (geoFallback != null) {
                        // Prefer canonical Polish diacritic spelling when base characters match
                        if (geoFallback.streetAddress.isNotBlank() &&
                            (addressPointId.isNullOrBlank() || hasMorePolishDiacritics(geoFallback.streetAddress, street))
                        ) {
                            street = geoFallback.streetAddress
                        }
                        if (postalCode.isBlank() && geoFallback.postalCode.isNotBlank()) {
                            postalCode = geoFallback.postalCode
                        }
                        if (district.equals("Warszawa", ignoreCase = true) && geoFallback.district.isNotBlank()) {
                            district = geoFallback.district
                        }
                        if (lat == null || lon == null) {
                            lat = geoFallback.latitude
                            lon = geoFallback.longitude
                        }
                    }
                }
            }

            // 3. Automatically match and link official Warszawa 19115 addressPointId
            if (addressPointId.isNullOrBlank() && street.isNotBlank()) {
                val matched = runCatching { warszawa19115Client.resolveAddress(street, postalCode) }.getOrNull()
                    ?: runCatching {
                        // Last-chance retry with original raw suggestion street if geocoder altered house number
                        if (!street.equals(suggestion.streetAddress.trim(), ignoreCase = true)) {
                            warszawa19115Client.resolveAddress(suggestion.streetAddress.trim(), postalCode)
                        } else null
                    }.getOrNull()

                if (matched != null) {
                    addressPointId = matched.addressPointId
                    officialFullName = matched.fullName
                    if (matched.streetAddress.isNotBlank()) street = matched.streetAddress
                    if (matched.postalCode.isNotBlank()) postalCode = matched.postalCode
                    if (matched.district.isNotBlank() && !matched.district.equals("Warszawa", ignoreCase = true)) {
                        district = matched.district
                    }
                }
            }

            // 4. Final coordinate lookup if still missing
            val finalCoords = if (lat != null && lon != null) {
                lat to lon
            } else {
                warszawa19115Client.geocodeAddress(street, postalCode, district)
            }

            ResolvedLocationDraft(
                suggestedName = suggestShortLocationName(street),
                streetAddress = cleanStreetDisplay(street),
                postalCode = postalCode,
                district = normalizeDistrictName(district),
                officialFullName = officialFullName,
                addressPointId = addressPointId,
                latitude = finalCoords.first,
                longitude = finalCoords.second,
                matched19115 = !addressPointId.isNullOrBlank(),
                source = source,
            )
        }

    /**
     * Resolves a manually typed address when the user taps Save directly without clicking a suggestion
     * or when healing a saved location during sync.
     */
    suspend fun resolveTypedAddress(
        rawStreet: String,
        rawPostalCode: String,
        rawDistrict: String,
    ): ResolvedLocationDraft {
        val cleanStreet = rawStreet.trim()
        val cleanPc = rawPostalCode.trim()
        val initialSuggestion = AddressSuggestion(
            addressPointId = "",
            fullName = listOf(cleanStreet, cleanPc).filter { it.isNotBlank() }.joinToString(" "),
            streetAddress = cleanStreet,
            postalCode = cleanPc,
            district = rawDistrict.trim().ifEmpty { "Warszawa" },
            source = if (googleApiKey.isNotBlank()) AddressSource.GOOGLE_GEOCODE else AddressSource.FALLBACK_GEOCODE,
        )
        // Check if typed query directly matches Wrocław or EcoHarmonogram city
        val combined = listOf(rawDistrict.trim(), cleanStreet, cleanPc).filter { it.isNotBlank() }.joinToString(" ")
        val nonWarsawHit = runCatching { wroclawClient.searchAddress(combined).firstOrNull() }.getOrNull()
            ?: runCatching { ecoClient.searchAddress(combined).firstOrNull() }.getOrNull()
        if (nonWarsawHit != null) {
            return resolveSuggestion(nonWarsawHit)
        }
        return resolveSuggestion(initialSuggestion)
    }

    private fun geocodePolandAddress(street: String, city: String): Pair<Double, Double> {
        val q = "$street, $city, Polska"
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("nominatim.openstreetmap.org")
            .addPathSegment("search")
            .addQueryParameter("q", q)
            .addQueryParameter("format", "json")
            .addQueryParameter("limit", "1")
            .addQueryParameter("countrycodes", "pl")
            .build()
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "mOdpady/1.0")
            .get()
            .build()
        return runCatching {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching defaultCityCoords(city)
                val body = resp.body?.string().orEmpty()
                val items = json.decodeFromString<List<NominatimSearchItem>>(body)
                val first = items.firstOrNull()
                val lat = first?.lat?.toDoubleOrNull()
                val lon = first?.lon?.toDoubleOrNull()
                if (lat != null && lon != null) lat to lon else defaultCityCoords(city)
            }
        }.getOrDefault(defaultCityCoords(city))
    }

    private fun defaultCityCoords(city: String): Pair<Double, Double> = when (EcoHarmonogramClient.normalize(city)) {
        "wroclaw" -> 51.1079 to 17.0385
        "gdansk" -> 54.3520 to 18.6466
        "bialystok" -> 53.1325 to 23.1688
        "czestochowa" -> 50.8118 to 19.1203
        "tychy" -> 50.1372 to 18.9664
        "sopot" -> 54.4416 to 18.5601
        "bytom" -> 50.3484 to 18.9157
        "zabrze" -> 50.3249 to 18.7857
        "pruszkow" -> 52.1700 to 20.8124
        else -> 52.2297 to 21.0122
    }

    private fun fetchDiacriticInsensitiveWarsawCandidates(query: String): List<AddressSuggestion> {
        val fromPhoton = runCatching { fetchPhotonWarsawSuggestions(query) }.getOrDefault(emptyList())
        if (fromPhoton.isNotEmpty()) return deduplicateSuggestions(fromPhoton)

        val fromNominatim = runCatching { fetchNominatimWarsawSuggestions(query) }.getOrDefault(emptyList())
        return deduplicateSuggestions(fromNominatim)
    }

    private fun fetchPhotonWarsawSuggestions(query: String): List<AddressSuggestion> {
        val scoped = if (query.contains("warszaw", ignoreCase = true)) query else "$query Warszawa"
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("photon.komoot.io")
            .addPathSegment("api")
            .addQueryParameter("q", scoped)
            .addQueryParameter("lat", "52.2297")
            .addQueryParameter("lon", "21.0122")
            .addQueryParameter("bbox", "20.84,52.09,21.29,52.38")
            .addQueryParameter("limit", "7")
            .build()

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", NOMINATIM_USER_AGENT)
            .get()
            .build()

        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string().orEmpty()
            return parsePhotonSuggestionsJson(body, query)
        }
    }

    private fun fetchGooglePlacesAutocomplete(query: String): List<AddressSuggestion> {
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("maps.googleapis.com")
            .addPathSegments("maps/api/place/autocomplete/json")
            .addQueryParameter("input", query)
            .addQueryParameter("types", "address")
            .addQueryParameter("language", "pl")
            .addQueryParameter("region", "pl")
            .addQueryParameter("components", "country:pl")
            .addQueryParameter("locationbias", "circle:25000@52.2297,21.0122")
            .addQueryParameter("key", googleApiKey)
            .build()

        val req = Request.Builder().url(url).get().build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string().orEmpty()
            return parseGoogleAutocompleteJson(body)
        }
    }

    private fun fetchGooglePlaceDetails(placeId: String): ParsedGoogleAddress? {
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("maps.googleapis.com")
            .addPathSegments("maps/api/place/details/json")
            .addQueryParameter("place_id", placeId)
            .addQueryParameter("fields", "place_id,formatted_address,address_component,geometry")
            .addQueryParameter("language", "pl")
            .addQueryParameter("region", "pl")
            .addQueryParameter("key", googleApiKey)
            .build()

        val req = Request.Builder().url(url).get().build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string().orEmpty()
            return parseGooglePlaceDetailsJson(body)
        }
    }

    private fun fetchGoogleGeocodeSuggestions(query: String): List<AddressSuggestion> {
        val normalizedQuery = if (query.contains("warszaw", ignoreCase = true)) query else "$query, Warszawa"
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("maps.googleapis.com")
            .addPathSegments("maps/api/geocode/json")
            .addQueryParameter("address", normalizedQuery)
            .addQueryParameter("language", "pl")
            .addQueryParameter("region", "pl")
            .addQueryParameter("components", "country:PL|locality:Warszawa")
            .addQueryParameter("key", googleApiKey)
            .build()

        val req = Request.Builder().url(url).get().build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string().orEmpty()
            return parseGoogleGeocodeListJson(body).map { parsed ->
                AddressSuggestion(
                    addressPointId = "",
                    fullName = parsed.formattedAddress,
                    streetAddress = parsed.streetAddress,
                    postalCode = parsed.postalCode,
                    district = parsed.district,
                    latitude = parsed.latitude,
                    longitude = parsed.longitude,
                    placeId = parsed.placeId,
                    source = AddressSource.GOOGLE_GEOCODE,
                )
            }
        }
    }

    private fun fetchGoogleGeocodeFirst(query: String): ParsedGoogleAddress? {
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("maps.googleapis.com")
            .addPathSegments("maps/api/geocode/json")
            .addQueryParameter("address", query)
            .addQueryParameter("language", "pl")
            .addQueryParameter("region", "pl")
            .addQueryParameter("components", "country:PL")
            .addQueryParameter("key", googleApiKey)
            .build()

        val req = Request.Builder().url(url).get().build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string().orEmpty()
            return parseGoogleGeocodeListJson(body).firstOrNull()
        }
    }

    private fun fetchNominatimWarsawSuggestions(query: String): List<AddressSuggestion> {
        val scoped = if (query.contains("warszaw", ignoreCase = true)) query else "$query, Warszawa, Polska"
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("nominatim.openstreetmap.org")
            .addPathSegment("search")
            .addQueryParameter("q", scoped)
            .addQueryParameter("format", "json")
            .addQueryParameter("addressdetails", "1")
            .addQueryParameter("accept-language", "pl")
            .addQueryParameter("countrycodes", "pl")
            .addQueryParameter("limit", "6")
            .build()

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", NOMINATIM_USER_AGENT)
            .get()
            .build()

        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string().orEmpty()
            return parseNominatimSuggestionsJson(body)
        }
    }

    companion object {
        private val POLISH_LOCALE = Locale("pl", "PL")
        private const val NOMINATIM_USER_AGENT =
            "mOdpady/1.0 (Android; Municipal waste schedule client)"

        val WARSAW_CITY = SupportedCity(
            id = "warsaw",
            name = "Warszawa",
            district = "Warszawa",
            province = "Mazowieckie",
            provider = CityProviderType.WARSAW_19115,
            isFeatured = true,
        )

        val WROCLAW_CITY = SupportedCity(
            id = "wroclaw",
            name = "Wrocław",
            district = "Wrocław",
            province = "Dolnośląskie",
            provider = CityProviderType.WROCLAW_EKOSYSTEM,
            isFeatured = true,
        )

        private val PORTAL_CITIES: List<SupportedCity> = SmiecioPlanClient.SUPPORTED_CITIES + listOf(
            BydgoszczProNaturaClient.CITY,
            TorunMpoClient.CITY,
            LublinKomEkoClient.CITY,
            SosnowiecRemondisClient.CITY,
            GliwiceXlsxClient.CITY,
            PiasecznoClient.CITY,
        )

        private val EXTRA_FEATURED_ECO_CITIES: List<SupportedCity> = listOf(
            SupportedCity("eco:2149", "Gdańsk", "Gdańsk", "Pomorskie", CityProviderType.ECO_HARMONOGRAM, ecoTownId = "2149", isFeatured = true),
            SupportedCity("eco:1917", "Białystok", "Białystok", "Podlaskie", CityProviderType.ECO_HARMONOGRAM, ecoTownId = "1917", isFeatured = true),
            SupportedCity("eco:5558", "Częstochowa", "Częstochowa", "Śląskie", CityProviderType.ECO_HARMONOGRAM, ecoTownId = "5558", isFeatured = true),
            SupportedCity("eco:1119", "Rzeszów", "Rzeszów", "Podkarpackie", CityProviderType.ECO_HARMONOGRAM, ecoTownId = "1119", isFeatured = true),
            SupportedCity("eco:1731", "Opole", "Opole", "Opolskie", CityProviderType.ECO_HARMONOGRAM, ecoTownId = "1731", isFeatured = true),
            SupportedCity("eco:10280", "Bielsko-Biała", "Bielsko-Biała", "Śląskie", CityProviderType.ECO_HARMONOGRAM, ecoTownId = "10280", isFeatured = true),
            SupportedCity("eco:42", "Tychy", "Tychy", "Śląskie", CityProviderType.ECO_HARMONOGRAM, ecoTownId = "42", isFeatured = true),
            SupportedCity("eco:4198", "Bytom", "Bytom", "Śląskie", CityProviderType.ECO_HARMONOGRAM, ecoTownId = "4198", isFeatured = true),
            SupportedCity("eco:2040", "Zabrze", "Zabrze", "Śląskie", CityProviderType.ECO_HARMONOGRAM, ecoTownId = "2040", isFeatured = true),
            SupportedCity("eco:6633", "Sopot", "Sopot", "Pomorskie", CityProviderType.ECO_HARMONOGRAM, ecoTownId = "6633", isFeatured = true),
            SupportedCity("eco:3964", "Pruszków", "Pruszków", "Mazowieckie", CityProviderType.ECO_HARMONOGRAM, ecoTownId = "3964", isFeatured = true),
        )

        private val FEATURED_ECO_TOWN_IDS: Set<String> =
            EXTRA_FEATURED_ECO_CITIES.mapNotNull { it.ecoTownId }.toSet()

        private val PORTAL_AND_FEATURED_CITIES: List<SupportedCity> =
            listOf(WARSAW_CITY, WROCLAW_CITY) + PORTAL_CITIES + EXTRA_FEATURED_ECO_CITIES

        val FEATURED_CITIES: List<SupportedCity> = listOf(
            WARSAW_CITY,
            SmiecioPlanClient.SUPPORTED_CITIES.first { it.id == "portal:sp:krakow" },
            WROCLAW_CITY,
            SmiecioPlanClient.SUPPORTED_CITIES.first { it.id == "portal:sp:lodz" },
            SmiecioPlanClient.SUPPORTED_CITIES.first { it.id == "portal:sp:poznan" },
            EXTRA_FEATURED_ECO_CITIES.first { it.id == "eco:2149" },
            SmiecioPlanClient.SUPPORTED_CITIES.first { it.id == "portal:sp:szczecin" },
            BydgoszczProNaturaClient.CITY,
            LublinKomEkoClient.CITY,
            SmiecioPlanClient.SUPPORTED_CITIES.first { it.id == "portal:sp:katowice" },
            EXTRA_FEATURED_ECO_CITIES.first { it.id == "eco:1917" },
            SmiecioPlanClient.SUPPORTED_CITIES.first { it.id == "portal:sp:gdynia" },
            TorunMpoClient.CITY,
            EXTRA_FEATURED_ECO_CITIES.first { it.id == "eco:1119" },
            EXTRA_FEATURED_ECO_CITIES.first { it.id == "eco:5558" },
            GliwiceXlsxClient.CITY,
        )

        val UNSUPPORTED_MAJOR_CITIES: Map<String, String> = mapOf(
            "olsztyn" to "Olsztyn",
            "kielce" to "Kielce",
            "radom" to "Radom",
            "rybnik" to "Rybnik",
            "legionowo" to "Legionowo",
            "marki" to "Marki",
        )

        internal fun filterAndRankCities(
            rawQuery: String,
            catalog: List<SupportedCity>,
            catalogLoaded: Boolean = true,
        ): CitySearchResult {
            val q = EcoHarmonogramClient.normalize(rawQuery)
            if (q.isBlank()) {
                return CitySearchResult(matches = FEATURED_CITIES, catalogLoaded = catalogLoaded)
            }

            val scored = catalog.mapNotNull { city ->
                val normName = EcoHarmonogramClient.normalize(city.name)
                val normDistrict = EcoHarmonogramClient.normalize(city.district)
                val words = normName.split(" ").filter { it.isNotBlank() }
                var score = when {
                    normName == q -> 100
                    normName.startsWith(q) -> 80
                    words.any { it.startsWith(q) } -> 70
                    normName.contains(q) -> 55
                    normDistrict.isNotBlank() && (normDistrict == q || normDistrict.startsWith(q)) -> 45
                    else -> 0
                }
                if (score == 0) return@mapNotNull null
                if (city.isFeatured) score += 15
                if (city.district.equals(city.name, ignoreCase = true)) score += 10
                city to score
            }
                .sortedWith(
                    compareByDescending<Pair<SupportedCity, Int>> { it.second }
                        .thenBy { it.first.name.length }
                        .thenBy { it.first.name }
                )
                .map { it.first }
                .take(10)

            val majorUnsupported = UNSUPPORTED_MAJOR_CITIES[q] ?: if (q.length >= 4) {
                UNSUPPORTED_MAJOR_CITIES.entries.firstOrNull { (k, _) ->
                    k.startsWith(q) && scored.none {
                        it.district.equals(it.name, ignoreCase = true) &&
                            EcoHarmonogramClient.normalize(it.name).startsWith(q)
                    }
                }?.value
            } else {
                null
            }

            return CitySearchResult(
                matches = scored,
                unsupportedMajorCityName = majorUnsupported,
                catalogLoaded = catalogLoaded,
            )
        }

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        private val defaultHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .build()
        }

        private val streetPrefixRegex =
            Regex("""^\s*(ul\.|ulica|al\.|aleja|aleje|pl\.|plac|os\.|osiedle)\s+""", RegexOption.IGNORE_CASE)
        private val postalCodeRegex = Regex("""\b(\d{2}-\d{3})\b""")
        private val romanNumeralRegex = Regex("""^[IVXLCDM]+$""")
        private val polishDiacriticsSet = setOf('ą', 'ć', 'ę', 'ł', 'ń', 'ó', 'ś', 'ź', 'ż', 'Ą', 'Ć', 'Ę', 'Ł', 'Ń', 'Ó', 'Ś', 'Ź', 'Ż')

        private val warsawDistrictMap = mapOf(
            "rembertow" to "Rembertów",
            "rembertów" to "Rembertów",
            "wawer" to "Wawer",
            "wesola" to "Wesoła",
            "wesoła" to "Wesoła",
            "mokotow" to "Mokotów",
            "mokotów" to "Mokotów",
            "srodmiescie" to "Śródmieście",
            "śródmieście" to "Śródmieście",
            "wola" to "Wola",
            "ursynow" to "Ursynów",
            "ursynów" to "Ursynów",
            "bielany" to "Bielany",
            "bemowo" to "Bemowo",
            "jelonki" to "Bemowo",
            "gorce" to "Bemowo",
            "górce" to "Bemowo",
            "praga-poludnie" to "Praga-Południe",
            "praga-południe" to "Praga-Południe",
            "saska kępa" to "Praga-Południe",
            "gocław" to "Praga-Południe",
            "grochów" to "Praga-Południe",
            "praga-polnoc" to "Praga-Północ",
            "praga-północ" to "Praga-Północ",
            "targowek" to "Targówek",
            "targówek" to "Targówek",
            "bródno" to "Targówek",
            "bialoleka" to "Białołęka",
            "białołęka" to "Białołęka",
            "tarchomin" to "Białołęka",
            "ochota" to "Ochota",
            "wilanow" to "Wilanów",
            "wilanów" to "Wilanów",
            "ursus" to "Ursus",
            "wlochy" to "Włochy",
            "włochy" to "Włochy",
            "zoliborz" to "Żoliborz",
            "żoliborz" to "Żoliborz",
        )

        fun deduplicateSuggestions(items: List<AddressSuggestion>): List<AddressSuggestion> {
            val seen = LinkedHashMap<String, AddressSuggestion>()
            for (item in items) {
                val key = if (item.addressPointId.isNotBlank()) {
                    "id:${item.addressPointId}"
                } else {
                    "addr:${item.streetAddress.trim().lowercase(POLISH_LOCALE)}|${item.postalCode.trim()}"
                }
                val existing = seen[key]
                if (existing == null || (existing.addressPointId.isBlank() && item.addressPointId.isNotBlank())) {
                    seen[key] = item
                }
            }
            // Second pass: drop fallback duplicates that match an already-linked 19115 street + postalCode
            val linkedKeys = seen.values
                .filter { it.addressPointId.isNotBlank() }
                .map { "${it.streetAddress.trim().lowercase(POLISH_LOCALE)}|${it.postalCode.trim()}" }
                .toSet()

            return seen.values.filter { item ->
                if (item.addressPointId.isNotBlank()) true
                else "${item.streetAddress.trim().lowercase(POLISH_LOCALE)}|${item.postalCode.trim()}" !in linkedKeys
            }
        }

        private fun hasMorePolishDiacritics(candidate: String, current: String): Boolean {
            val cCount = candidate.count { it in polishDiacriticsSet }
            val curCount = current.count { it in polishDiacriticsSet }
            return cCount > curCount
        }

        fun suggestShortLocationName(rawStreetAddress: String): String {
            val cleaned = cleanStreetDisplay(rawStreetAddress)
            if (cleaned.isBlank()) return "Nowy adres"

            val tokens = cleaned.split(Regex("""\s+""")).filter { it.isNotBlank() }
            val numIdx = tokens.indexOfFirst { token -> token.any { it.isDigit() } }
            val streetTokens = if (numIdx > 0) tokens.subList(0, numIdx) else tokens

            if (streetTokens.size >= 2) {
                val distinctive = streetTokens.lastOrNull { !romanNumeralRegex.matches(it) } ?: streetTokens.last()
                return distinctive.trimEnd(',', '.')
            }
            return cleaned
        }

        fun cleanStreetDisplay(raw: String): String =
            streetPrefixRegex.replace(raw.substringBefore(',').trim(), "")
                .split(Regex("""\s+"""))
                .filter { it.isNotBlank() }
                .joinToString(" ")

        fun normalizeDistrictName(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return "Warszawa"
            val low = trimmed.lowercase(POLISH_LOCALE)
            warsawDistrictMap.entries.firstOrNull { (k, _) -> low.contains(k) }?.let { return it.value }
            return trimmed
        }

        /** Pure JVM parser for Komoot Photon GeoJSON responses (diacritic-insensitive Warsaw search). */
        fun parsePhotonSuggestionsJson(body: String, originalQuery: String = ""): List<AddressSuggestion> {
            if (body.isBlank()) return emptyList()
            val parsed = runCatching { json.decodeFromString<PhotonResponse>(body) }.getOrNull()
                ?: return emptyList()
            val fallbackNum = Warszawa19115Client.extractHouseNumber(originalQuery)

            return parsed.features.mapNotNull { feature ->
                val p = feature.properties ?: return@mapNotNull null
                val city = p.city.orEmpty()
                if (city.isNotBlank() && !city.contains("warszaw", ignoreCase = true)) {
                    return@mapNotNull null
                }
                val road = p.street?.trim().orEmpty().ifBlank { p.name?.trim().orEmpty() }
                if (road.isBlank()) return@mapNotNull null
                val house = p.housenumber?.trim().orEmpty().ifBlank {
                    if (fallbackNum != null && !road.any { it.isDigit() }) fallbackNum else ""
                }
                val street = listOf(road, house).filter { it.isNotBlank() }.joinToString(" ")
                val pc = p.postcode?.trim().orEmpty()
                val rawDist = p.district ?: p.locality ?: ""
                val dist = normalizeDistrictName(rawDist.ifBlank { "Warszawa" })
                val lon = feature.geometry?.coordinates?.getOrNull(0)
                val lat = feature.geometry?.coordinates?.getOrNull(1)
                AddressSuggestion(
                    addressPointId = "",
                    fullName = listOf(street, pc, dist).filter { it.isNotBlank() }.joinToString(", "),
                    streetAddress = cleanStreetDisplay(street),
                    postalCode = pc,
                    district = dist,
                    latitude = lat,
                    longitude = lon,
                    source = AddressSource.FALLBACK_GEOCODE,
                )
            }
        }

        /** Pure JVM parser for Google Places Autocomplete JSON. */
        fun parseGoogleAutocompleteJson(body: String): List<AddressSuggestion> {
            if (body.isBlank()) return emptyList()
            val parsed = runCatching { json.decodeFromString<GoogleAutocompleteResponse>(body) }.getOrNull()
                ?: return emptyList()
            if (parsed.status != "OK" && parsed.status != "ZERO_RESULTS") return emptyList()

            return parsed.predictions.mapNotNull { pred ->
                val main = pred.structuredFormatting?.mainText?.trim().orEmpty()
                    .ifEmpty { pred.description.substringBefore(',').trim() }
                if (main.isBlank()) return@mapNotNull null
                val secondary = pred.structuredFormatting?.secondaryText?.trim().orEmpty()
                val pc = postalCodeRegex.find(pred.description)?.value.orEmpty()
                val dist = extractDistrictFromText(pred.description)
                AddressSuggestion(
                    addressPointId = "",
                    fullName = pred.description.ifBlank { listOf(main, secondary).filter { it.isNotBlank() }.joinToString(", ") },
                    streetAddress = cleanStreetDisplay(main),
                    postalCode = pc,
                    district = dist,
                    placeId = pred.placeId.takeIf { it.isNotBlank() },
                    source = AddressSource.GOOGLE_PLACES,
                )
            }
        }

        /** Pure JVM parser for Google Place Details JSON. */
        fun parseGooglePlaceDetailsJson(body: String): ParsedGoogleAddress? {
            if (body.isBlank()) return null
            val parsed = runCatching { json.decodeFromString<GooglePlaceDetailsResponse>(body) }.getOrNull()
                ?: return null
            if (parsed.status != "OK") return null
            val result = parsed.result ?: return null
            return extractParsedGoogleResult(result)
        }

        /** Pure JVM parser for Google Geocoding JSON. */
        fun parseGoogleGeocodeListJson(body: String): List<ParsedGoogleAddress> {
            if (body.isBlank()) return emptyList()
            val parsed = runCatching { json.decodeFromString<GoogleGeocodeResponse>(body) }.getOrNull()
                ?: return emptyList()
            if (parsed.status != "OK") return emptyList()
            return parsed.results.mapNotNull { extractParsedGoogleResult(it) }
        }

        /** Pure JVM parser for Nominatim fallback JSON. */
        fun parseNominatimSuggestionsJson(body: String): List<AddressSuggestion> {
            if (body.isBlank()) return emptyList()
            val items = runCatching { json.decodeFromString<List<NominatimSearchItem>>(body) }.getOrNull()
                ?: return emptyList()
            return items.mapNotNull { item ->
                val addr = item.address
                val road = addr?.road?.trim().orEmpty()
                val house = addr?.houseNumber?.trim().orEmpty()
                val street = listOf(road, house).filter { it.isNotBlank() }.joinToString(" ")
                    .ifBlank { item.displayName.substringBefore(',').trim() }
                if (street.isBlank()) return@mapNotNull null
                val pc = addr?.postcode?.trim().orEmpty()
                    .ifEmpty { postalCodeRegex.find(item.displayName)?.value.orEmpty() }
                val rawDist = addr?.cityDistrict ?: addr?.suburb ?: addr?.quarter ?: ""
                val dist = normalizeDistrictName(rawDist.ifBlank { extractDistrictFromText(item.displayName) })
                AddressSuggestion(
                    addressPointId = "",
                    fullName = item.displayName,
                    streetAddress = cleanStreetDisplay(street),
                    postalCode = pc,
                    district = dist,
                    latitude = item.lat.toDoubleOrNull(),
                    longitude = item.lon.toDoubleOrNull(),
                    source = AddressSource.FALLBACK_GEOCODE,
                )
            }
        }

        private fun extractParsedGoogleResult(result: GooglePlaceResult): ParsedGoogleAddress? {
            val comps = result.addressComponents
            val route = comps.firstOrNull { "route" in it.types }?.longName.orEmpty()
            val streetNum = comps.firstOrNull { "street_number" in it.types }?.longName.orEmpty()
            val postalCode = comps.firstOrNull { "postal_code" in it.types }?.longName.orEmpty()
                .ifEmpty { postalCodeRegex.find(result.formattedAddress)?.value.orEmpty() }
            val sublocality = comps.firstOrNull {
                "sublocality_level_1" in it.types || "sublocality" in it.types || "neighborhood" in it.types
            }?.longName.orEmpty()

            val street = listOf(route, streetNum).filter { it.isNotBlank() }.joinToString(" ")
                .ifBlank { result.formattedAddress.substringBefore(',').trim() }
            if (street.isBlank()) return null

            val district = normalizeDistrictName(
                sublocality.ifBlank { extractDistrictFromText(result.formattedAddress) }
            )
            return ParsedGoogleAddress(
                placeId = result.placeId,
                formattedAddress = result.formattedAddress,
                streetAddress = cleanStreetDisplay(street),
                postalCode = postalCode,
                district = district,
                latitude = result.geometry?.location?.lat,
                longitude = result.geometry?.location?.lng,
            )
        }

        private fun extractDistrictFromText(text: String): String {
            val low = text.lowercase(POLISH_LOCALE)
            warsawDistrictMap.entries.firstOrNull { (k, _) -> low.contains(k) }?.let { return it.value }
            return "Warszawa"
        }
    }
}
