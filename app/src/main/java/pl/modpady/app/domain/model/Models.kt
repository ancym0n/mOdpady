package pl.modpady.app.domain.model

import androidx.compose.runtime.Immutable
import pl.modpady.app.i18n.AppStringsRepository
import pl.modpady.app.i18n.fmt
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

val POLAND_ZONE: ZoneId = ZoneId.of("Europe/Warsaw")

@Immutable
data class LocationModel(
    val id: String,
    val name: String,
    val postalCode: String,
    val streetAddress: String,
    val district: String,
    val officialFullName: String? = null,
    val addressPointId: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val sortOrder: Int = 0,
    val enabled: Boolean = true,
    val onDemandFractions: List<WasteFraction> = emptyList(),
    val lastSyncedAtEpochMs: Long? = null,
    val lastSyncError: String? = null,
    val scheduleHorizonEnd: LocalDate? = null,
) {
    val isWarsawProvider: Boolean
        get() {
            val apid = addressPointId?.trim().orEmpty()
            if (apid.startsWith("wroclaw:") || apid.startsWith("eco:") || isMunicipalPortalPointId(apid)) {
                return false
            }
            if (apid.isNotEmpty()) return true
            val warsaw = AppStringsRepository.current.app.warsawCity
            return district.equals(warsaw, ignoreCase = true) ||
                postalCode.trim().matches(Regex("^0[0-4]-\\d{3}$"))
        }

    val providerDisplayName: String
        get() {
            val ps = AppStringsRepository.current.pdf
            val apid = addressPointId?.trim().orEmpty()
            return when {
                apid.startsWith("wroclaw:") -> ps.sourceWroclaw
                apid.startsWith("eco:") -> ps.sourceEco
                isWarsawProvider -> ps.sourceWarsaw
                else -> ps.sourceMunicipal
            }
        }

    val cityDisplayName: String
        get() {
            val brand = AppStringsRepository.current.app
            return when {
                isWarsawProvider -> brand.warsawCity
                addressPointId?.startsWith("wroclaw:") == true -> brand.wroclawCity
                district.isNotBlank() -> district
                else -> brand.defaultCountry
            }
        }

    val fullAddressLine: String
        get() {
            val warsaw = AppStringsRepository.current.app.warsawCity
            return if (isWarsawProvider) {
                listOf(streetAddress, "$postalCode $warsaw".trim(), district)
                    .filter { it.isNotBlank() }
                    .joinToString(", ")
            } else {
                val cityPart = listOf(postalCode, cityDisplayName).filter { it.isNotBlank() }.joinToString(" ")
                listOf(streetAddress, cityPart)
                    .filter { it.isNotBlank() }
                    .joinToString(", ")
            }
        }

    val calendarLocationLine: String
        get() {
            val warsaw = AppStringsRepository.current.app.warsawCity
            return if (isWarsawProvider) {
                if (postalCode.isNotBlank()) "$streetAddress, $postalCode $warsaw"
                else "$streetAddress, $warsaw"
            } else {
                val cityPart = listOf(postalCode, cityDisplayName).filter { it.isNotBlank() }.joinToString(" ")
                if (cityPart.isNotBlank()) "$streetAddress, $cityPart" else streetAddress
            }
        }

    val shortStreet: String
        get() {
            val trimmed = streetAddress.trim()
            val tokens = trimmed.split(Regex("""\s+""")).filter { it.isNotBlank() }
            if (tokens.size >= 3 && trimmed.length > 18 && tokens[0].all { it.isLetter() }) {
                return "${tokens[0].first().uppercaseChar()}. ${tokens.drop(1).joinToString(" ")}"
            }
            return trimmed
        }

    val mapsSearchQuery: String
        get() {
            val brand = AppStringsRepository.current.app
            return if (isWarsawProvider) {
                "$streetAddress, $postalCode ${brand.warsawCity}"
            } else {
                "$streetAddress, $cityDisplayName, ${brand.defaultCountry}"
            }
        }
}

@Immutable
data class PickupEventModel(
    val id: String,
    val locationId: String,
    val logicalKey: String,
    val fraction: WasteFraction,
    val pickupDate: LocalDate,
    val buildingPart: String = "Z",
    val status: String = "active",
    val calendarSyncDirty: Boolean = true,
)

@Immutable
data class ScheduleChangeModel(
    val id: String,
    val locationId: String,
    val locationName: String,
    val changeType: String,
    val fraction: WasteFraction?,
    val oldDate: LocalDate?,
    val newDate: LocalDate?,
    val summary: String,
    val detectedAtEpochMs: Long,
    val dismissed: Boolean = false,
)

@Immutable
data class SyncLogModel(
    val id: String,
    val trigger: String,
    val status: String,
    val startedAtEpochMs: Long,
    val finishedAtEpochMs: Long,
    val locationsSynced: Int,
    val changesDetected: Int,
    val calendarEventsSynced: Int,
    val message: String,
)

enum class AddressSource {
    GOOGLE_PLACES,
    GOOGLE_GEOCODE,
    WARSAW_19115,
    WROCLAW_EKOSYSTEM,
    ECO_HARMONOGRAM,
    MUNICIPAL_PORTAL,
    FALLBACK_GEOCODE,
}

enum class CityProviderType {
    WARSAW_19115,
    WROCLAW_EKOSYSTEM,
    ECO_HARMONOGRAM,
    MUNICIPAL_PORTAL,
}

@Immutable
data class SupportedCity(
    val id: String,
    val name: String,
    val district: String = "",
    val province: String = "",
    val provider: CityProviderType,
    val ecoTownId: String? = null,
    val isFeatured: Boolean = false,
) {
    val subtitle: String
        get() = buildList {
            if (district.isNotBlank() && !district.equals(name, ignoreCase = true)) {
                add("gm. $district")
            }
            if (province.isNotBlank()) {
                add(province)
            }
        }.joinToString(" · ")
}

@Immutable
data class CitySearchResult(
    val matches: List<SupportedCity> = emptyList(),
    val unsupportedMajorCityName: String? = null,
    val catalogLoaded: Boolean = true,
)

@Immutable
data class AddressSuggestion(
    val addressPointId: String = "",
    val fullName: String,
    val streetAddress: String,
    val postalCode: String,
    val district: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val placeId: String? = null,
    val source: AddressSource = AddressSource.WARSAW_19115,
)

@Immutable
data class ResolvedLocationDraft(
    val suggestedName: String,
    val streetAddress: String,
    val postalCode: String,
    val district: String,
    val officialFullName: String?,
    val addressPointId: String?,
    val latitude: Double,
    val longitude: Double,
    val matched19115: Boolean,
    val source: AddressSource,
)

@Immutable
data class DeviceCalendarInfo(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val accountType: String,
    val color: Int,
    val isPrimary: Boolean,
) {
    val isGoogle: Boolean
        get() = accountType.equals("com.google", ignoreCase = true) ||
            accountType.contains("google", ignoreCase = true)

    val isMicrosoft: Boolean
        get() = accountType.contains("microsoft", ignoreCase = true) ||
            accountType.contains("outlook", ignoreCase = true) ||
            accountType.contains("exchange", ignoreCase = true)

    val providerShort: String
        get() {
            val cs = AppStringsRepository.current.calendarSync
            return when {
                isGoogle -> cs.providerGoogle
                isMicrosoft -> cs.providerOutlook
                accountType.contains("local", ignoreCase = true) -> cs.providerPhone
                else -> cs.providerDefault
            }
        }

    val friendlyLabel: String
        get() = when {
            accountName.contains("@") && (displayName.equals(accountName, ignoreCase = true) || isPrimary) ->
                "$accountName ($providerShort)"
            accountName.contains("@") ->
                "$displayName, $accountName ($providerShort)"
            else -> "$displayName ($providerShort)"
        }
}

data class CalendarSyncResult(
    val added: Int = 0,
    val updated: Int = 0,
    val deleted: Int = 0,
    val totalActiveEvents: Int = 0,
    val calendarLabel: String = "",
) {
    val totalMutations: Int get() = added + updated + deleted

    fun toPolishFeedback(): String {
        val strings = AppStringsRepository.current
        val target = calendarLabel.ifBlank { strings.calendarSync.targetDefaultGenitive }
        return when {
            added > 0 && updated == 0 && deleted == 0 ->
                strings.snackbar.calendarAddedEvents.fmt(
                    "events" to PolishDateFormatter.formatPluralEvents(added),
                    "target" to target,
                )
            totalMutations > 0 ->
                strings.snackbar.calendarUpdatedEvents.fmt("count" to totalActiveEvents)
            totalActiveEvents > 0 ->
                strings.snackbar.calendarUpToDateEvents.fmt("count" to totalActiveEvents)
            else -> strings.snackbar.calendarNoUpcomingEvents
        }
    }
}

data class SyncSummary(
    val status: String,
    val locationsSynced: Int,
    val locationsFailed: Int,
    val syncedLocationNames: List<String>,
    val changes: List<ScheduleChangeModel>,
    val calendarResult: CalendarSyncResult = CalendarSyncResult(),
    val errors: List<String>,
) {
    val totalChanges: Int get() = changes.size
    val calendarEventsSynced: Int get() = calendarResult.totalMutations
    val isSuccess: Boolean get() = errors.isEmpty() && locationsSynced > 0
}

/** JSON-backed date and pluralization formatter (`assets/i18n/<lang>.json`). */
object PolishDateFormatter {

    fun relativeCountdown(date: LocalDate, today: LocalDate = LocalDate.now(POLAND_ZONE)): String {
        val d = AppStringsRepository.current.dates
        val days = ChronoUnit.DAYS.between(today, date).toInt()
        return when {
            days < -1 -> d.daysAgo.fmt("count" to -days)
            days == -1 -> d.yesterday
            days == 0 -> d.today
            days == 1 -> d.tomorrow
            days == 2 -> d.dayAfterTomorrow
            else -> d.inDays.fmt("count" to days)
        }
    }

    fun fullWeekdayAndDate(date: LocalDate): String =
        "${weekdayCapitalized(date.dayOfWeek)}, ${date.dayOfMonth} ${monthGenitive(date.monthValue)}"

    fun compactWeekdayDate(date: LocalDate): String =
        "${weekdayCompactLower(date.dayOfWeek)}, ${date.dayOfMonth} ${monthAbbrev(date.monthValue)}"

    fun dayMonthShort(date: LocalDate): String =
        "${date.dayOfMonth} ${monthAbbrev(date.monthValue)}"

    fun dayAndMonthGenitive(date: LocalDate): String =
        "${date.dayOfMonth} ${monthGenitive(date.monthValue)}"

    fun numericDate(date: LocalDate): String =
        "%02d.%02d.%04d".format(date.dayOfMonth, date.monthValue, date.year)

    fun monthYearHeader(year: Int, month: Int): String =
        "${monthNominativeCapitalized(month)} $year"

    fun monthNominativeLower(month: Int): String =
        AppStringsRepository.current.dates.monthsNominative.getOrNull(month - 1).orEmpty()

    fun monthNominativeCapitalized(month: Int): String =
        monthNominativeLower(month).replaceFirstChar { it.uppercaseChar() }

    fun monthGenitive(month: Int): String =
        AppStringsRepository.current.dates.monthsGenitive.getOrNull(month - 1).orEmpty()

    fun monthAbbrev(month: Int): String =
        AppStringsRepository.current.dates.monthsAbbrev.getOrNull(month - 1).orEmpty()

    fun weekdayCapitalized(dow: DayOfWeek): String =
        AppStringsRepository.current.dates.weekdaysFull.getOrNull(dow.value - 1).orEmpty()

    fun weekdayShort(dow: DayOfWeek): String =
        AppStringsRepository.current.dates.weekdaysShort.getOrNull(dow.value - 1).orEmpty()

    fun weekdayCompactLower(dow: DayOfWeek): String =
        AppStringsRepository.current.dates.weekdaysCompact.getOrNull(dow.value - 1).orEmpty()

    fun formatCompactSyncTime(
        epochMs: Long?,
        fallbackSubtitle: String = AppStringsRepository.current.dates.syncedFallback,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        if (epochMs == null || epochMs <= 0L) return fallbackSubtitle
        val d = AppStringsRepository.current.dates
        val zoned = Instant.ofEpochMilli(epochMs).atZone(POLAND_ZONE)
        val nowZoned = Instant.ofEpochMilli(nowMs).atZone(POLAND_ZONE)
        val timeStr = zoned.format(DateTimeFormatter.ofPattern("HH:mm"))
        val diffDays = ChronoUnit.DAYS.between(zoned.toLocalDate(), nowZoned.toLocalDate())
        return when (diffDays) {
            0L -> d.syncedToday.fmt("time" to timeStr)
            1L -> d.syncedYesterday.fmt("time" to timeStr)
            else -> d.syncedOnDate.fmt("date" to "${zoned.dayOfMonth} ${monthAbbrev(zoned.monthValue)}")
        }
    }

    private fun formatPlural(count: Int, one: String, few: String, many: String): String {
        val lang = AppStringsRepository.current.meta.languageCode.lowercase()
        val mod100 = count % 100
        val mod10 = count % 10
        val template = when (lang) {
            "uk" -> when {
                mod10 == 1 && mod100 != 11 -> one
                mod10 in 2..4 && mod100 !in 12..14 -> few
                else -> many
            }
            "en", "tr" -> if (count == 1) one else many
            else -> when {
                count == 1 -> one
                mod100 in 12..14 -> many
                mod10 in 2..4 -> few
                else -> many
            }
        }
        return template.fmt("count" to count)
    }

    fun formatPluralTerms(count: Int): String {
        val d = AppStringsRepository.current.dates
        return formatPlural(count, d.pluralNewTermOne, d.pluralNewTermFew, d.pluralNewTermMany)
    }

    fun formatPluralEvents(count: Int): String {
        val d = AppStringsRepository.current.dates
        return formatPlural(count, d.pluralEventOne, d.pluralEventFew, d.pluralEventMany)
    }

    fun formatPluralEntries(count: Int): String {
        val d = AppStringsRepository.current.dates
        return formatPlural(count, d.pluralEntryOne, d.pluralEntryFew, d.pluralEntryMany)
    }

    fun formatPluralPages(count: Int): String {
        val d = AppStringsRepository.current.dates
        return formatPlural(count, d.pluralPageOne, d.pluralPageFew, d.pluralPageMany)
    }

    fun formatDeletedCalendarEntriesFeedback(deletedCount: Int): String {
        val sb = AppStringsRepository.current.snackbar
        return if (deletedCount <= 0) {
            sb.calendarNothingToDelete
        } else {
            sb.calendarDeletedEntries.fmt("entries" to formatPluralEntries(deletedCount))
        }
    }
}

internal fun isMunicipalPortalPointId(pointId: String?): Boolean {
    val apid = pointId?.trim().orEmpty()
    return apid.startsWith("sp:") ||
        apid.startsWith("byd:") ||
        apid.startsWith("tor:") ||
        apid.startsWith("sos:") ||
        apid.startsWith("lub:") ||
        apid.startsWith("gli:") ||
        apid.startsWith("pia:")
}
