package pl.modpady.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NearestPickupSorterTest {

    private val dom = LocationModel(
        id = "loc-1",
        name = "Dom",
        postalCode = "00-624",
        streetAddress = "Marszałkowska 1",
        district = "Śródmieście",
        sortOrder = 0,
    )

    private val praca = LocationModel(
        id = "loc-2",
        name = "Praca",
        postalCode = "00-950",
        streetAddress = "Plac Bankowy 3/5",
        district = "Śródmieście",
        sortOrder = 1,
    )

    private val dzialka = LocationModel(
        id = "loc-3",
        name = "Działka",
        postalCode = "03-728",
        streetAddress = "Targowa 45",
        district = "Praga-Północ",
        sortOrder = 2,
    )

    @Test
    fun soonestLocationAlwaysSortsToTopAndMarksClosestOverall() {
        val today = LocalDate.of(2026, 11, 24)
        val pickups = listOf(
            // Dom has pickup in 5 days
            PickupEventModel("e1", dom.id, "k1", WasteFraction.ZM, today.plusDays(5)),
            // Praca has pickup tomorrow (soonest!)
            PickupEventModel("e2", praca.id, "k2", WasteFraction.OP, today.plusDays(1)),
            PickupEventModel("e3", praca.id, "k3", WasteFraction.MT, today.plusDays(1)),
            // Past & cancelled pickups for Dom must be ignored
            PickupEventModel("e4", dom.id, "k4", WasteFraction.BK, today.minusDays(1)),
            PickupEventModel("e5", dom.id, "k5", WasteFraction.OS, today, status = "cancelled"),
        )

        val sorted = NearestPickupSorter.sortNearestByLocation(
            locations = listOf(dom, praca, dzialka),
            pickups = pickups,
            today = today,
        )

        assertEquals(listOf("loc-2", "loc-1", "loc-3"), sorted.map { it.location.id })
        assertTrue(sorted[0].isClosestOverall)
        assertTrue(sorted[0].isUrgent)
        assertEquals(today.plusDays(1), sorted[0].nextDate)
        assertEquals(listOf(WasteFraction.MT, WasteFraction.OP), sorted[0].fractions)

        assertFalse(sorted[1].isClosestOverall)
        assertEquals(today.plusDays(5), sorted[1].nextDate)

        assertFalse(sorted[2].isClosestOverall)
        assertNull(sorted[2].nextDate)
    }

    @Test
    fun tiedSoonestDatesBreakBySortOrderAndBothMarkClosest() {
        val today = LocalDate.of(2026, 11, 24)
        val pickups = listOf(
            PickupEventModel("e1", dom.id, "k1", WasteFraction.ZM, today.plusDays(2)),
            PickupEventModel("e2", praca.id, "k2", WasteFraction.BK, today.plusDays(2)),
            PickupEventModel("e3", dzialka.id, "k3", WasteFraction.OS, today.plusDays(6)),
        )

        val sorted = NearestPickupSorter.sortNearestByLocation(
            locations = listOf(dzialka, praca, dom),
            pickups = pickups,
            today = today,
        )

        assertEquals(listOf("loc-1", "loc-2", "loc-3"), sorted.map { it.location.id })
        assertTrue(sorted[0].isClosestOverall)
        assertTrue(sorted[1].isClosestOverall)
        assertFalse(sorted[2].isClosestOverall)
    }
}
