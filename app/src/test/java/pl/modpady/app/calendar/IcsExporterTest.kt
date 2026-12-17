package pl.modpady.app.calendar

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.modpady.app.data.preferences.AppPreferences
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.PickupEventModel
import pl.modpady.app.domain.model.WasteFraction
import java.time.LocalDate

class IcsExporterTest {

    @Test
    fun generatesValidRfc5545PerFractionIcsWithoutDashesOrEmojis() {
        val loc = LocationModel(
            id = "loc-dom",
            name = "Dom",
            postalCode = "00-624",
            streetAddress = "Marszałkowska 1",
            district = "Śródmieście",
        )
        val date = LocalDate.of(2026, 12, 14)
        val pickups = listOf(
            PickupEventModel("p1", "loc-dom", "k1", WasteFraction.MT, date),
            PickupEventModel("p2", "loc-dom", "k2", WasteFraction.OP, date),
        )
        val ics = IcsExporter.generateIcs(
            locations = listOf(loc),
            pickups = pickups,
            prefs = AppPreferences(),
            fromDate = LocalDate.of(2026, 12, 1),
        )

        assertTrue(ics.contains("BEGIN:VCALENDAR"))
        assertTrue(ics.contains("UID:evt-loc-dom-2026-12-14-MT@modpady.pl"))
        assertTrue(ics.contains("UID:evt-loc-dom-2026-12-14-OP@modpady.pl"))
        assertTrue(ics.contains("DTSTART;VALUE=DATE:20261214"))
        assertTrue(ics.contains("DTEND;VALUE=DATE:20261215"))
        assertTrue(ics.contains("SUMMARY:Plastik i metal (Dom)"))
        assertTrue(ics.contains("SUMMARY:Papier (Dom)"))
        assertTrue(ics.contains("TRIGGER:-PT300M"))
        assertTrue(ics.contains("END:VCALENDAR"))
        assertFalse(ics.contains('\u2014'))
        assertFalse(ics.contains('\u2013'))
    }
}
