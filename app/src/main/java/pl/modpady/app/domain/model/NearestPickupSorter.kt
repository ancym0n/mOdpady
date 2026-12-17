package pl.modpady.app.domain.model

import androidx.compose.runtime.Immutable
import java.time.LocalDate

@Immutable
data class LocationNearestPickup(
    val location: LocationModel,
    val nextDate: LocalDate?,
    val fractions: List<WasteFraction>,
    val isUrgent: Boolean,
    val isClosestOverall: Boolean,
    val countdownText: String,
    val compactDateText: String,
)

/**
 * Deterministic sorter placing the soonest upcoming pickup strictly at the top
 * across both the home screen overview and the home screen widget.
 */
object NearestPickupSorter {

    fun sortNearestByLocation(
        locations: List<LocationModel>,
        pickups: List<PickupEventModel>,
        today: LocalDate,
    ): List<LocationNearestPickup> {
        val tomorrow = today.plusDays(1)
        val futureByLoc = pickups
            .asSequence()
            .filter { it.status == "active" && !it.pickupDate.isBefore(today) }
            .groupBy { it.locationId }

        val raw = locations.map { loc ->
            val locFuture = futureByLoc[loc.id].orEmpty()
            val nextDate = locFuture.minOfOrNull { it.pickupDate }
            val nextFractions = if (nextDate != null) {
                locFuture.filter { it.pickupDate == nextDate }
                    .map { it.fraction }
                    .distinct()
                    .sortedBy { it.sortRank }
            } else {
                emptyList()
            }
            LocationNearestPickup(
                location = loc,
                nextDate = nextDate,
                fractions = nextFractions,
                isUrgent = nextDate != null && (nextDate == today || nextDate == tomorrow),
                isClosestOverall = false,
                countdownText = nextDate?.let { PolishDateFormatter.relativeCountdown(it, today) } ?: "",
                compactDateText = nextDate?.let { PolishDateFormatter.compactWeekdayDate(it) } ?: "",
            )
        }

        val sorted = raw.sortedWith(
            compareBy<LocationNearestPickup> { it.nextDate ?: LocalDate.MAX }
                .thenBy { it.location.sortOrder }
        )

        val soonestDate = sorted.firstOrNull { it.nextDate != null }?.nextDate
        return if (soonestDate == null) {
            sorted
        } else {
            sorted.map { item ->
                item.copy(isClosestOverall = item.nextDate == soonestDate)
            }
        }
    }
}
