package pl.modpady.app.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import pl.modpady.app.data.preferences.AppPreferences
import pl.modpady.app.domain.model.LocationModel

class BackupManagerTest {

    @Test
    fun encodeAndDecodeRoundTripPreservesLocationsAndPreferences() {
        val locations = listOf(
            LocationModel(
                id = "loc-1",
                name = "Dom",
                streetAddress = "Marszałkowska 1",
                postalCode = "00-001",
                district = "Śródmieście",
                officialFullName = "MARSZAŁKOWSKA 1, 00-001 WARSZAWA",
                addressPointId = "12345",
                latitude = 52.2297,
                longitude = 21.0122,
                sortOrder = 0,
            ),
            LocationModel(
                id = "loc-2",
                name = "Gdańsk",
                streetAddress = "Długa 1",
                postalCode = "",
                district = "Gdańsk",
                officialFullName = "Długa 1, Gdańsk",
                addressPointId = "eco:2149:108:31211465",
                sortOrder = 1,
            ),
        )
        val prefs = AppPreferences(
            syncIntervalHours = 12,
            eveningReminderEnabled = true,
            eveningReminderHour = 20,
            morningReminderEnabled = true,
            morningReminderHour = 8,
            changeAlertsEnabled = true,
            textScaleMode = "large",
        )

        val encoded = BackupManager.encodeBackupJson(locations, prefs, nowMs = 1_750_000_000_000L)
        val decoded = BackupManager.decodeBackupJson(encoded)

        assertNotNull(decoded)
        assertEquals(1, decoded?.schemaVersion)
        assertEquals(2, decoded?.locations?.size)
        assertEquals("Dom", decoded?.locations?.get(0)?.name)
        assertEquals("eco:2149:108:31211465", decoded?.locations?.get(1)?.addressPointId)
        assertEquals(20, decoded?.preferences?.eveningReminderHour)
        assertEquals("large", decoded?.preferences?.textScaleMode)
    }

    @Test
    fun decodeRejectsInvalidJson() {
        assertNull(BackupManager.decodeBackupJson("not valid json"))
        assertNull(BackupManager.decodeBackupJson("{}"))
    }
}
