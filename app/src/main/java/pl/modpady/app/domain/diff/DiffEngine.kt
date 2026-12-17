package pl.modpady.app.domain.diff

import pl.modpady.app.domain.model.PickupEventModel
import pl.modpady.app.domain.model.PolishDateFormatter
import pl.modpady.app.domain.model.ScheduleChangeModel
import pl.modpady.app.domain.model.WasteFraction
import pl.modpady.app.i18n.AppStringsRepository
import pl.modpady.app.i18n.fmt
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.math.abs

/**
 * Pure, deterministic schedule reconciliation engine.
 *
 * Guarantees zero duplicates in Room and external calendars:
 * 1. Exact matches inside [horizonStart, horizonEnd] stay untouched.
 * 2. Unmatched old & new dates of the same `(fraction, buildingPart)` within ±10 days
 *    are greedily paired by minimum distance as [MovedPickup], preserving the original
 *    event ID & `logicalKey` so Google Calendar / Outlook updates the existing event in place.
 * 3. Remaining old pickups inside the horizon become [CancelledPickup] (deleted from calendars).
 * 4. Remaining new pickups become [AddedPickup] with deterministic unique `logicalKey`.
 */
object DiffEngine {

    const val MAX_RESCHEDULE_WINDOW_DAYS = 10L

    data class MovedPickup(
        val existing: PickupEventModel,
        val newDate: LocalDate,
    )

    data class AddedPickup(
        val logicalKey: String,
        val fraction: WasteFraction,
        val pickupDate: LocalDate,
        val buildingPart: String,
    )

    data class DiffPlan(
        val unchangedCount: Int,
        val moved: List<MovedPickup>,
        val cancelled: List<PickupEventModel>,
        val added: List<AddedPickup>,
        val changes: List<ScheduleChangeModel>,
    ) {
        val totalChangedPickups: Int get() = moved.size + cancelled.size + added.size
    }

    fun computeDiff(
        locationId: String,
        locationName: String,
        existingInHorizon: List<PickupEventModel>,
        existingLogicalKeys: Set<String>,
        fetchedPickups: List<Triple<LocalDate, WasteFraction, String>>,
        horizonStart: LocalDate,
        horizonEnd: LocalDate,
        isInitialSync: Boolean,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): DiffPlan {
        val existingGroups = existingInHorizon.groupBy { it.fraction to it.buildingPart }
        val incomingGroups = fetchedPickups
            .filter { (d, _, _) -> !d.isBefore(horizonStart) && !d.isAfter(horizonEnd) }
            .groupBy({ (_, f, part) -> f to part }, { (d, _, _) -> d })
            .mapValues { (_, list) -> list.distinct().sorted() }

        val allGroupKeys = (existingGroups.keys + incomingGroups.keys).toSet()
        val usedKeys = HashSet(existingLogicalKeys)

        var unchangedCount = 0
        val movedList = mutableListOf<MovedPickup>()
        val cancelledList = mutableListOf<PickupEventModel>()
        val addedList = mutableListOf<AddedPickup>()
        val changes = mutableListOf<ScheduleChangeModel>()

        val addedByMonth = sortedMapOf<Pair<Int, Int>, MutableList<Pair<LocalDate, WasteFraction>>>(
            compareBy<Pair<Int, Int>> { it.first }.thenBy { it.second }
        )

        for (groupKey in allGroupKeys) {
            val (fraction, buildingPart) = groupKey
            val oldItems = existingGroups[groupKey].orEmpty()
            val newDates = incomingGroups[groupKey].orEmpty()

            val newDateSet = newDates.toSet()
            val matchedNewDates = HashSet<LocalDate>()
            val unmatchedOld = mutableListOf<PickupEventModel>()

            // 1. Exact matches
            for (old in oldItems) {
                if (old.pickupDate in newDateSet && matchedNewDates.add(old.pickupDate)) {
                    unchangedCount++
                } else {
                    unmatchedOld.add(old)
                }
            }

            val unmatchedNew = newDates.filter { it !in matchedNewDates }

            // 2. Minimum-distance pairing within ±10 days for holiday shifts / reschedules
            data class CandidatePair(val dist: Long, val oldIdx: Int, val newIdx: Int)
            val candidates = mutableListOf<CandidatePair>()
            for (oi in unmatchedOld.indices) {
                for (ni in unmatchedNew.indices) {
                    val dist = abs(ChronoUnit.DAYS.between(unmatchedOld[oi].pickupDate, unmatchedNew[ni]))
                    if (dist <= MAX_RESCHEDULE_WINDOW_DAYS) {
                        candidates.add(CandidatePair(dist, oi, ni))
                    }
                }
            }
            candidates.sortWith(compareBy<CandidatePair> { it.dist }.thenBy { it.oldIdx }.thenBy { it.newIdx })

            val pairedOld = HashSet<Int>()
            val pairedNew = HashSet<Int>()
            for (cand in candidates) {
                if (cand.oldIdx in pairedOld || cand.newIdx in pairedNew) continue
                pairedOld.add(cand.oldIdx)
                pairedNew.add(cand.newIdx)

                val oldEv = unmatchedOld[cand.oldIdx]
                val newDate = unmatchedNew[cand.newIdx]
                movedList.add(MovedPickup(oldEv, newDate))

                val summary = AppStringsRepository.current.syncAndErrors.diffMoved.fmt(
                    "fraction" to fraction.displayName,
                    "location" to locationName,
                    "oldDate" to PolishDateFormatter.dayAndMonthGenitive(oldEv.pickupDate),
                    "newDate" to PolishDateFormatter.dayAndMonthGenitive(newDate),
                )
                changes.add(
                    ScheduleChangeModel(
                        id = "chg-${UUID.randomUUID()}",
                        locationId = locationId,
                        locationName = locationName,
                        changeType = "moved",
                        fraction = fraction,
                        oldDate = oldEv.pickupDate,
                        newDate = newDate,
                        summary = summary,
                        detectedAtEpochMs = nowEpochMs,
                        dismissed = false,
                    )
                )
            }

            // 3. Remaining unmatched old pickups -> cancelled
            for (oi in unmatchedOld.indices) {
                if (oi in pairedOld) continue
                val oldEv = unmatchedOld[oi]
                cancelledList.add(oldEv)
                changes.add(
                    ScheduleChangeModel(
                        id = "chg-${UUID.randomUUID()}",
                        locationId = locationId,
                        locationName = locationName,
                        changeType = "cancelled",
                        fraction = fraction,
                        oldDate = oldEv.pickupDate,
                        newDate = null,
                        summary = AppStringsRepository.current.syncAndErrors.diffCancelled.fmt(
                            "fraction" to fraction.displayName,
                            "location" to locationName,
                            "oldDate" to PolishDateFormatter.dayAndMonthGenitive(oldEv.pickupDate),
                        ),
                        detectedAtEpochMs = nowEpochMs,
                        dismissed = false,
                    )
                )
            }

            // 4. Remaining unmatched new dates -> added
            for (ni in unmatchedNew.indices) {
                if (ni in pairedNew) continue
                val newDate = unmatchedNew[ni]
                val key = buildUniqueLogicalKey(locationId, fraction, buildingPart, newDate, usedKeys)
                addedList.add(
                    AddedPickup(
                        logicalKey = key,
                        fraction = fraction,
                        pickupDate = newDate,
                        buildingPart = buildingPart,
                    )
                )
                addedByMonth
                    .getOrPut(newDate.year to newDate.monthValue) { mutableListOf() }
                    .add(newDate to fraction)
            }
        }

        // Summarize additions cleanly
        if (addedByMonth.isNotEmpty()) {
            val templates = AppStringsRepository.current.syncAndErrors
            if (isInitialSync) {
                val total = addedByMonth.values.sumOf { it.size }
                changes.add(
                    ScheduleChangeModel(
                        id = "chg-${UUID.randomUUID()}",
                        locationId = locationId,
                        locationName = locationName,
                        changeType = "initial",
                        fraction = null,
                        oldDate = null,
                        newDate = horizonEnd,
                        summary = templates.diffInitial.fmt(
                            "location" to locationName,
                            "count" to total,
                            "horizonEnd" to PolishDateFormatter.numericDate(horizonEnd),
                        ),
                        detectedAtEpochMs = nowEpochMs,
                        dismissed = true,
                    )
                )
            } else {
                for ((ym, items) in addedByMonth) {
                    val (year, month) = ym
                    if (items.size >= 4) {
                        changes.add(
                            ScheduleChangeModel(
                                id = "chg-${UUID.randomUUID()}",
                                locationId = locationId,
                                locationName = locationName,
                                changeType = "month_added",
                                fraction = null,
                                oldDate = null,
                                newDate = items.minOf { it.first },
                                summary = templates.diffMonthAdded.fmt(
                                    "location" to locationName,
                                    "terms" to PolishDateFormatter.formatPluralTerms(items.size),
                                    "month" to PolishDateFormatter.monthNominativeLower(month),
                                    "year" to year,
                                ),
                                detectedAtEpochMs = nowEpochMs,
                                dismissed = false,
                            )
                        )
                    } else {
                        for ((date, frac) in items) {
                            changes.add(
                                ScheduleChangeModel(
                                    id = "chg-${UUID.randomUUID()}",
                                    locationId = locationId,
                                    locationName = locationName,
                                    changeType = "added",
                                    fraction = frac,
                                    oldDate = null,
                                    newDate = date,
                                    summary = templates.diffAdded.fmt(
                                        "fraction" to frac.displayName,
                                        "location" to locationName,
                                        "newDate" to PolishDateFormatter.dayAndMonthGenitive(date),
                                    ),
                                    detectedAtEpochMs = nowEpochMs,
                                    dismissed = false,
                                )
                            )
                        }
                    }
                }
            }
        }

        return DiffPlan(
            unchangedCount = unchangedCount,
            moved = movedList,
            cancelled = cancelledList,
            added = addedList,
            changes = changes,
        )
    }

    private fun buildUniqueLogicalKey(
        locationId: String,
        fraction: WasteFraction,
        buildingPart: String,
        date: LocalDate,
        used: MutableSet<String>,
    ): String {
        val base = "wo:$locationId:${fraction.code}:$buildingPart:$date"
        if (used.add(base)) return base
        var idx = 2
        while (true) {
            val candidate = "$base#$idx"
            if (used.add(candidate)) return candidate
            idx++
        }
    }
}
