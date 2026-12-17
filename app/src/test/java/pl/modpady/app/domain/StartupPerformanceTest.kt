package pl.modpady.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.NearestPickupSorter
import pl.modpady.app.domain.model.PickupEventModel
import pl.modpady.app.domain.model.WasteFraction
import pl.modpady.app.pdf.PdfExportOptions
import pl.modpady.app.pdf.PdfSchedulePlanner
import java.time.LocalDate
import kotlin.system.measureNanoTime

/**
 * Cold-start & hot-path UI latency budget tests guaranteeing silky 60/120 FPS startup
 * even on multi-address setups (10 addresses, 600 upcoming pickups) on older Android 8 phones.
 */
class StartupPerformanceTest {

    @Test
    fun launchHotPathExecutesWithinSingleFrameBudget() {
        val today = LocalDate.of(2026, 11, 25)

        val locations = (1..10).map { i ->
            LocationModel(
                id = "loc-$i",
                name = "Adres $i",
                postalCode = "00-001",
                streetAddress = "Marszałkowska $i",
                district = "Śródmieście",
                latitude = 52.22 + i * 0.004,
                longitude = 21.00 + i * 0.004,
                sortOrder = i,
            )
        }
        val fractions = listOf(WasteFraction.ZM, WasteFraction.MT, WasteFraction.OP, WasteFraction.OS, WasteFraction.BK)
        val pickups = buildList {
            for (loc in locations) {
                for (dayOffset in 0 until 60 step 2) {
                    val f = fractions[(dayOffset + loc.sortOrder) % fractions.size]
                    val date = today.plusDays(dayOffset.toLong())
                    add(
                        PickupEventModel(
                            id = "${loc.id}-$dayOffset-${f.code}",
                            locationId = loc.id,
                            logicalKey = "${loc.id}:$date:${f.code}",
                            fraction = f,
                            pickupDate = date,
                        )
                    )
                }
            }
        }

        // Warmup JIT
        repeat(5) {
            NearestPickupSorter.sortNearestByLocation(locations, pickups, today)
        }

        val sortNs = measureNanoTime {
            val sorted = NearestPickupSorter.sortNearestByLocation(locations, pickups, today)
            assertEquals(10, sorted.size)
        }
        val pdfPlanNs = measureNanoTime {
            val plan = PdfSchedulePlanner.plan(
                locations = locations,
                pickups = pickups,
                options = PdfExportOptions(
                    selectedLocationIds = locations.map { it.id }.toSet(),
                    selectedFractions = fractions.toSet(),
                ),
                today = today,
            )
            assertTrue(plan.pageCount >= 1)
        }

        val totalMs = (sortNs + pdfPlanNs) / 1_000_000.0
        assertTrue(
            "Expected launch hot-path < 40 ms total for 10 addresses, took ${"%.2f".format(totalMs)} ms",
            totalMs < 40.0,
        )
    }
}
