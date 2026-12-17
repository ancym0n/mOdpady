package pl.modpady.app.domain.diff

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.modpady.app.domain.model.PickupEventModel
import pl.modpady.app.domain.model.WasteFraction
import java.time.LocalDate

class DiffEngineTest {

    private fun pickup(id: String, key: String, f: WasteFraction, d: LocalDate) =
        PickupEventModel(
            id = id,
            locationId = "loc-dom",
            logicalKey = key,
            fraction = f,
            pickupDate = d,
            buildingPart = "Z",
            status = "active",
            calendarSyncDirty = false,
        )

    @Test
    fun detectsHolidayShiftWithoutCreatingDuplicatesAndAddsNewMonth() {
        val existing = listOf(
            pickup("p1", "wo:loc-dom:ZM:Z:2026-05-05", WasteFraction.ZM, LocalDate.of(2026, 5, 5)),
            pickup("p2", "wo:loc-dom:OS:Z:2026-05-12", WasteFraction.OS, LocalDate.of(2026, 5, 12)),
            pickup("p3", "wo:loc-dom:BK:Z:2026-05-22", WasteFraction.BK, LocalDate.of(2026, 5, 22)),
        )

        // Idempotent re-sync produces zero changes
        val sameInput = existing.map { Triple(it.pickupDate, it.fraction, it.buildingPart) }
        val noChange = DiffEngine.computeDiff(
            locationId = "loc-dom",
            locationName = "Dom",
            existingInHorizon = existing,
            existingLogicalKeys = existing.map { it.logicalKey }.toSet(),
            fetchedPickups = sameInput,
            horizonStart = LocalDate.of(2026, 5, 1),
            horizonEnd = LocalDate.of(2026, 5, 31),
            isInitialSync = false,
        )
        assertEquals(0, noChange.totalChangedPickups)
        assertEquals(3, noChange.unchangedCount)

        // Now Szkło shifted 12.05 -> 14.05, Bio 22.05 cancelled, and June added!
        val updated = listOf(
            Triple(LocalDate.of(2026, 5, 5), WasteFraction.ZM, "Z"),
            Triple(LocalDate.of(2026, 5, 14), WasteFraction.OS, "Z"), // MOVED +2 days
            // BK 2026-05-22 CANCELLED
            Triple(LocalDate.of(2026, 6, 2), WasteFraction.ZM, "Z"),
            Triple(LocalDate.of(2026, 6, 9), WasteFraction.OS, "Z"),
            Triple(LocalDate.of(2026, 6, 16), WasteFraction.ZM, "Z"),
            Triple(LocalDate.of(2026, 6, 23), WasteFraction.OP, "Z"),
        )
        val diff = DiffEngine.computeDiff(
            locationId = "loc-dom",
            locationName = "Dom",
            existingInHorizon = existing,
            existingLogicalKeys = existing.map { it.logicalKey }.toSet(),
            fetchedPickups = updated,
            horizonStart = LocalDate.of(2026, 5, 1),
            horizonEnd = LocalDate.of(2026, 6, 30),
            isInitialSync = false,
        )

        assertEquals(1, diff.unchangedCount)
        assertEquals(1, diff.moved.size)
        assertEquals("p2", diff.moved[0].existing.id)
        assertEquals("wo:loc-dom:OS:Z:2026-05-12", diff.moved[0].existing.logicalKey)
        assertEquals(LocalDate.of(2026, 5, 14), diff.moved[0].newDate)

        assertEquals(1, diff.cancelled.size)
        assertEquals("p3", diff.cancelled[0].id)

        assertEquals(4, diff.added.size)
        assertTrue(diff.changes.any { it.changeType == "moved" && it.summary.contains("12 maja") && it.summary.contains("14 maja") })
        assertTrue(diff.changes.any { it.changeType == "month_added" && it.summary.contains("czerwiec 2026") })
        assertTrue(diff.changes.any { it.changeType == "cancelled" && it.summary.contains("22 maja") })
    }
}
