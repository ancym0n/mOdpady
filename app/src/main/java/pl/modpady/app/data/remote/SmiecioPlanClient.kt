package pl.modpady.app.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.modpady.app.domain.model.AddressSource
import pl.modpady.app.domain.model.AddressSuggestion
import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.domain.model.SupportedCity
import pl.modpady.app.domain.model.CityProviderType
import pl.modpady.app.domain.model.WasteFraction
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.Base64
import java.util.concurrent.TimeUnit

@Serializable
private data class SmiecioPlanStreetHit(
    val street: String = "",
    val sectors: List<Int> = emptyList(),
    val districts: JsonElement? = null,
    @SerialName("street_short") val streetShort: String? = null,
)

@Serializable
private data class SmiecioPlanScheduleBlock(
    @SerialName("waste_type") val wasteType: String = "",
    @SerialName("waste_subtype") val wasteSubtype: String = "",
    @SerialName("building_type") val buildingType: String = "",
    val dates: List<String> = emptyList(),
)

@Serializable
private data class SmiecioPlanScheduleResponse(
    val city: String = "",
    val address: String = "",
    val street: String = "",
    val house: String = "",
    val schedules: List<SmiecioPlanScheduleBlock> = emptyList(),
)

/**
 * Native HTTP client for `smiecioplan.pl` JSON REST API (`wp-json/smiecioplan/v1`),
 * supporting Kraków, Poznań, Łódź, Katowice, Szczecin, Gdynia, Zielona Góra, and Gorzów Wielkopolski.
 */
class SmiecioPlanClient(
    private val http: OkHttpClient = defaultClient,
) {
    suspend fun searchInCity(
        citySlug: String,
        cityDisplayName: String,
        rawStreetQuery: String,
    ): List<AddressSuggestion> = withContext(Dispatchers.IO) {
        val clean = rawStreetQuery.trim()
        if (clean.length < 2) return@withContext emptyList()

        val stripped = clean
            .replace(Regex("""^\s*(ul\.|ulica|al\.|aleja|aleje|pl\.|plac|os\.|osiedle|skwer)\s+""", RegexOption.IGNORE_CASE), "")
            .replace(",", " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val wantedNum = Warszawa19115Client.extractHouseNumber(stripped)
        val streetQuery = stripped
            .replace(Regex("""\s+\d+[a-zA-Z]?(/\d+[a-zA-Z]?)?$"""), "")
            .trim()
            .ifBlank { stripped }
        if (streetQuery.length < 2) return@withContext emptyList()

        val searchUrl = "$BASE_URL/search".toHttpUrl().newBuilder()
            .addQueryParameter("city", citySlug)
            .addQueryParameter("q", streetQuery)
            .addQueryParameter("limit", "10")
            .build()
        val streetsRaw = getText(searchUrl.toString())
        val streetHits = json.decodeFromString<List<SmiecioPlanStreetHit>>(streetsRaw)
        if (streetHits.isEmpty()) return@withContext emptyList()

        val normWanted = EcoHarmonogramClient.normalize(streetQuery)
        val rankedStreets = streetHits.sortedWith(
            compareByDescending<SmiecioPlanStreetHit> { hit ->
                val n = EcoHarmonogramClient.normalize(hit.street)
                when {
                    n == normWanted -> 100
                    n.startsWith(normWanted) -> 80
                    n.contains(normWanted) -> 60
                    else -> 20
                }
            }.thenBy { it.street.length }
        ).take(3)

        val out = mutableListOf<AddressSuggestion>()
        for (hit in rankedStreets) {
            val housesUrl = "$BASE_URL/houses".toHttpUrl().newBuilder()
                .addQueryParameter("city", citySlug)
                .addQueryParameter("street", hit.street)
                .addQueryParameter("limit", "200")
                .build()
            val housesRaw = runCatching { getText(housesUrl.toString()) }.getOrNull().orEmpty()
            if (housesRaw.isBlank()) continue
            val houses = extractHouseLabels(housesRaw)
            val displayStreet = formatDisplayStreet(hit.street)
            val subDistrict = extractDistrictLabel(hit.districts, "").trim()
            val fullSuffix = if (subDistrict.isNotBlank() && !subDistrict.equals(cityDisplayName, ignoreCase = true)) {
                "$subDistrict, $cityDisplayName"
            } else {
                cityDisplayName
            }

            val chosenHouses = if (wantedNum != null) {
                val wn = wantedNum.lowercase()
                houses.sortedByDescending { h ->
                    val lh = h.lowercase()
                    when {
                        lh == wn -> 100
                        lh.startsWith(wn) -> 70
                        lh.contains(wn) -> 40
                        else -> 0
                    }
                }.take(4)
            } else {
                houses.take(4)
            }

            if (chosenHouses.isEmpty()) {
                continue
            }

            for (house in chosenHouses) {
                val addrLine = "$displayStreet $house"
                out.add(
                    AddressSuggestion(
                        addressPointId = encodePointId(citySlug, hit.street, house),
                        fullName = "$addrLine, $fullSuffix",
                        streetAddress = addrLine,
                        postalCode = "",
                        district = cityDisplayName,
                        source = AddressSource.MUNICIPAL_PORTAL,
                    )
                )
            }
        }
        out.distinctBy { it.addressPointId }.take(8)
    }

    suspend fun fetchSchedule(encodedPointId: String): FetchedSchedule = withContext(Dispatchers.IO) {
        val (citySlug, street, house) = decodePointId(encodedPointId)
            ?: throw Warszawa19115Exception("Nieprawidłowy identyfikator adresu SmiecioPlan.")

        val url = "$BASE_URL/schedule".toHttpUrl().newBuilder()
            .addQueryParameter("city", citySlug)
            .addQueryParameter("street", street)
            .addQueryParameter("house", house)
            .build()
        val raw = getText(url.toString())
        parseScheduleJson(encodedPointId, raw)
    }

    private fun getText(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw Warszawa19115Exception("Błąd pobierania harmonogramu (HTTP ${resp.code}).")
            }
            return resp.body?.string().orEmpty().trim()
        }
    }

    companion object {
        private const val BASE_URL = "https://smiecioplan.pl/wp-json/smiecioplan/v1"
        private const val USER_AGENT = "mOdpady/1.0"
        const val POINT_PREFIX = "sp:"

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

        val SUPPORTED_CITIES: List<SupportedCity> = listOf(
            SupportedCity("portal:sp:krakow", "Kraków", "Kraków", "Małopolskie", CityProviderType.MUNICIPAL_PORTAL, isFeatured = true),
            SupportedCity("portal:sp:poznan", "Poznań", "Poznań", "Wielkopolskie", CityProviderType.MUNICIPAL_PORTAL, isFeatured = true),
            SupportedCity("portal:sp:lodz", "Łódź", "Łódź", "Łódzkie", CityProviderType.MUNICIPAL_PORTAL, isFeatured = true),
            SupportedCity("portal:sp:katowice", "Katowice", "Katowice", "Śląskie", CityProviderType.MUNICIPAL_PORTAL, isFeatured = true),
            SupportedCity("portal:sp:szczecin", "Szczecin", "Szczecin", "Zachodniopomorskie", CityProviderType.MUNICIPAL_PORTAL, isFeatured = true),
            SupportedCity("portal:sp:gdynia", "Gdynia", "Gdynia", "Pomorskie", CityProviderType.MUNICIPAL_PORTAL, isFeatured = true),
            SupportedCity("portal:sp:zielonagora", "Zielona Góra", "Zielona Góra", "Lubuskie", CityProviderType.MUNICIPAL_PORTAL, isFeatured = true),
            SupportedCity("portal:sp:gorzow", "Gorzów Wielkopolski", "Gorzów Wielkopolski", "Lubuskie", CityProviderType.MUNICIPAL_PORTAL, isFeatured = true),
        )

        fun isSmiecioPlanPointId(pointId: String?): Boolean =
            pointId != null && pointId.startsWith(POINT_PREFIX)

        fun citySlugForId(cityId: String): String? =
            if (cityId.startsWith("portal:sp:")) cityId.removePrefix("portal:sp:") else null

        fun encodePointId(citySlug: String, street: String, house: String): String {
            val stB64 = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(street.toByteArray(StandardCharsets.UTF_8))
            val numB64 = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(house.toByteArray(StandardCharsets.UTF_8))
            return "$POINT_PREFIX$citySlug:$stB64:$numB64"
        }

        fun decodePointId(pointId: String): Triple<String, String, String>? {
            if (!pointId.startsWith(POINT_PREFIX)) return null
            val parts = pointId.removePrefix(POINT_PREFIX).split(":")
            if (parts.size != 3) return null
            return runCatching {
                val street = String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
                val house = String(Base64.getUrlDecoder().decode(parts[2]), StandardCharsets.UTF_8)
                Triple(parts[0], street, house)
            }.getOrNull()
        }

        internal fun parseScheduleJson(pointId: String, rawJson: String): FetchedSchedule {
            val parsed = json.decodeFromString<SmiecioPlanScheduleResponse>(rawJson)
            val pickups = mutableListOf<Triple<LocalDate, WasteFraction, String>>()
            val seen = mutableSetOf<Pair<LocalDate, WasteFraction>>()

            // Prefer multi/default block if multiple building_types exist for identical address
            val preferredType = parsed.schedules
                .map { it.buildingType }
                .firstOrNull { it.isNotBlank() }

            for (block in parsed.schedules) {
                if (preferredType != null && block.buildingType.isNotBlank() && block.buildingType != preferredType) {
                    continue
                }
                val fraction = mapWasteType(block.wasteType, block.wasteSubtype) ?: continue
                for (dateStr in block.dates) {
                    val date = runCatching { LocalDate.parse(dateStr.trim()) }.getOrNull() ?: continue
                    if (seen.add(date to fraction)) {
                        pickups.add(Triple(date, fraction, "Z"))
                    }
                }
            }

            pickups.sortWith(compareBy<Triple<LocalDate, WasteFraction, String>> { it.first }.thenBy { it.second.sortRank })
            val today = LocalDate.now(POLAND_ZONE)
            return FetchedSchedule(
                addressPointId = pointId,
                officialFullName = parsed.address.takeIf { it.isNotBlank() },
                pickups = pickups,
                onDemandFractions = emptyList(),
                horizonStart = pickups.minOfOrNull { it.first } ?: today,
                horizonEnd = pickups.maxOfOrNull { it.first } ?: today.plusMonths(3),
                usedPdf = false,
            )
        }

        private fun mapWasteType(wasteType: String, wasteSubtype: String): WasteFraction? {
            val type = wasteType.trim().lowercase()
            val sub = wasteSubtype.trim().lowercase()
            return when (type) {
                "mixed" -> WasteFraction.ZM
                "segregated" -> when (sub) {
                    "glass" -> WasteFraction.OS
                    "paper" -> WasteFraction.OP
                    "plastic", "metal", "metals_plastics" -> WasteFraction.MT
                    else -> EcoHarmonogramClient.mapFractionName(wasteSubtype)
                }
                "plastic", "metal", "metals_plastics" -> WasteFraction.MT
                "paper" -> WasteFraction.OP
                "glass" -> WasteFraction.OS
                "bio" -> WasteFraction.BK
                "green", "xmas_trees", "christmas_trees" -> WasteFraction.OZ
                "bulky" -> WasteFraction.WG
                else -> EcoHarmonogramClient.mapFractionName("$wasteType $wasteSubtype")
            }
        }

        private fun extractHouseLabels(rawJson: String): List<String> {
            val arr = runCatching { json.decodeFromString<JsonArray>(rawJson) }.getOrNull() ?: return emptyList()
            return arr.mapNotNull { el ->
                when (el) {
                    is JsonPrimitive -> el.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
                    is JsonObject -> el["house"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
                    else -> null
                }
            }
        }

        private fun extractDistrictLabel(districts: JsonElement?, fallback: String): String {
            return when (districts) {
                is JsonArray -> districts.firstOrNull()?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: fallback
                is JsonObject -> districts.values.firstOrNull()?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: fallback
                else -> fallback
            }
        }

        private fun formatDisplayStreet(raw: String): String =
            raw.lowercase(java.util.Locale("pl", "PL"))
                .split(" ")
                .joinToString(" ") { w ->
                    w.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase(java.util.Locale("pl", "PL")) else ch.toString() }
                }

        private val defaultClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
