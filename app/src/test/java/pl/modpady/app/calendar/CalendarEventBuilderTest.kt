package pl.modpady.app.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.modpady.app.data.local.entity.CalendarMappingEntity
import pl.modpady.app.data.preferences.AppPreferences
import pl.modpady.app.domain.model.DeviceCalendarInfo
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.PickupEventModel
import pl.modpady.app.domain.model.PolishDateFormatter
import pl.modpady.app.domain.model.WasteFraction
import java.time.Instant
import java.time.LocalDate

class CalendarEventBuilderTest {

    private val dom = LocationModel(
        id = "loc-dom",
        name = "Dom",
        postalCode = "00-624",
        streetAddress = "Marszałkowska 1",
        district = "Śródmieście",
        sortOrder = 0,
    )

    private val praca = LocationModel(
        id = "loc-praca",
        name = "Praca",
        postalCode = "00-950",
        streetAddress = "Plac Bankowy 3/5",
        district = "Śródmieście",
        sortOrder = 1,
    )

    @Test
    fun defaultPreferencesDisableCalendarSyncAndBlockAnyInsert() {
        val defaults = AppPreferences()
        assertFalse(defaults.calendarSyncEnabled)
        assertNull(defaults.selectedCalendarId)
        assertFalse(CalendarEventBuilder.canSync(defaults, hasPermissions = true))
        assertFalse(CalendarEventBuilder.canSync(defaults.copy(calendarSyncEnabled = true), hasPermissions = true))
        assertFalse(CalendarEventBuilder.canSync(defaults.copy(selectedCalendarId = 5L), hasPermissions = true))
        assertFalse(
            CalendarEventBuilder.canSync(
                defaults.copy(calendarSyncEnabled = true, selectedCalendarId = 5L),
                hasPermissions = false,
            )
        )
        assertTrue(
            CalendarEventBuilder.canSync(
                defaults.copy(calendarSyncEnabled = true, selectedCalendarId = 5L),
                hasPermissions = true,
            )
        )
    }

    @Test
    fun purgeMatcherIdentifiesCurrentAndLegacyAppEventsAndProtectsPrivateUserEvents() {
        val pkg = "pl.modpady.app"

        // 1. Current per-fraction events with CUSTOM_APP_PACKAGE
        assertTrue(
            CalendarEventMatcher.isOurAppEvent(
                appPackageName = pkg,
                customAppPackage = pkg,
                customAppUri = null,
                title = "Bio (Dom)",
                description = null,
            )
        )

        // 2. Current per-fraction & legacy events with CUSTOM_APP_URI
        assertTrue(
            CalendarEventMatcher.isOurAppEvent(
                appPackageName = pkg,
                customAppPackage = null,
                customAppUri = "modpady://event/loc-dom/2026-12-14/MT",
                title = "Plastik i metal (Dom)",
                description = null,
            )
        )
        assertTrue(
            CalendarEventMatcher.isOurAppEvent(
                appPackageName = pkg,
                customAppPackage = null,
                customAppUri = "modpady://event/loc-dom/2026-12-14",
                title = "Wywóz: Papier (Dom)",
                description = null,
            )
        )
        assertTrue(
            CalendarEventMatcher.isOurAppEvent(
                appPackageName = pkg,
                customAppPackage = null,
                customAppUri = "modpady://day/loc-dom/2026-12-14",
                title = "Wywóz: Papier (Dom)",
                description = null,
            )
        )

        // 3. Description signatures across Polish municipal providers
        assertTrue(
            CalendarEventMatcher.isOurAppEvent(
                appPackageName = pkg,
                customAppPackage = null,
                customAppUri = null,
                title = "Bio (Dom)",
                description = "Frakcja: Bioodpady\nAdres: Marszałkowska 1, 00-624 Warszawa\nŹródło: Warszawa 19115\nAplikacja: mOdpady",
            )
        )
        assertTrue(
            CalendarEventMatcher.isOurAppEvent(
                appPackageName = pkg,
                customAppPackage = null,
                customAppUri = null,
                title = "Bio (Gdańsk)",
                description = "Frakcja: Bioodpady\nAdres: Długa 1, 80-827 Gdańsk\nŹródło: EcoHarmonogram\nAplikacja: mOdpady",
            )
        )
        assertTrue(
            CalendarEventMatcher.isOurAppEvent(
                appPackageName = pkg,
                customAppPackage = null,
                customAppUri = null,
                title = "[Biuro] Metale i tworzywa sztuczne",
                description = "Wywóz odpadów\nŹródło: Ekosystem Wrocław",
            )
        )

        // 4. MUST NEVER match user's private calendar events
        assertFalse(
            CalendarEventMatcher.isOurAppEvent(
                appPackageName = pkg,
                customAppPackage = null,
                customAppUri = null,
                title = "Dentysta",
                description = "Kontrola o 15:00",
            )
        )
        assertFalse(
            CalendarEventMatcher.isOurAppEvent(
                appPackageName = pkg,
                customAppPackage = null,
                customAppUri = null,
                title = "Spotkanie rodzinne",
                description = "",
            )
        )
        assertFalse(
            CalendarEventMatcher.isOurAppEvent(
                appPackageName = pkg,
                customAppPackage = "com.other.app",
                customAppUri = "other://event/1",
                title = "Wywóz gruzu (prywatna firma)",
                description = "Zamówiony kontener",
            )
        )
    }

    @Test
    fun polishDeletedEntriesDeclensionIsGrammaticallyAccurate() {
        assertEquals("Nie znaleziono wpisów do usunięcia", PolishDateFormatter.formatDeletedCalendarEntriesFeedback(0))
        assertEquals("Usunięto 1 wpis z Kalendarza Google", PolishDateFormatter.formatDeletedCalendarEntriesFeedback(1))
        assertEquals("Usunięto 2 wpisy z Kalendarza Google", PolishDateFormatter.formatDeletedCalendarEntriesFeedback(2))
        assertEquals("Usunięto 3 wpisy z Kalendarza Google", PolishDateFormatter.formatDeletedCalendarEntriesFeedback(3))
        assertEquals("Usunięto 4 wpisy z Kalendarza Google", PolishDateFormatter.formatDeletedCalendarEntriesFeedback(4))
        assertEquals("Usunięto 5 wpisów z Kalendarza Google", PolishDateFormatter.formatDeletedCalendarEntriesFeedback(5))
        assertEquals("Usunięto 12 wpisów z Kalendarza Google", PolishDateFormatter.formatDeletedCalendarEntriesFeedback(12))
        assertEquals("Usunięto 14 wpisów z Kalendarza Google", PolishDateFormatter.formatDeletedCalendarEntriesFeedback(14))
        assertEquals("Usunięto 22 wpisy z Kalendarza Google", PolishDateFormatter.formatDeletedCalendarEntriesFeedback(22))
        assertEquals("Usunięto 25 wpisów z Kalendarza Google", PolishDateFormatter.formatDeletedCalendarEntriesFeedback(25))
    }

    @Test
    fun createsCleanPerFractionEventsWithExactUtcMidnightBoundsAndZeroDashesOrEmojis() {
        val date = LocalDate.of(2026, 12, 14)
        val pickups = listOf(
            PickupEventModel("p1", dom.id, "k1", WasteFraction.BK, date),
            PickupEventModel("p2", dom.id, "k2", WasteFraction.MT, date),
            PickupEventModel("p3", praca.id, "k3", WasteFraction.OP, date),
        )
        val prefs = AppPreferences(eveningReminderEnabled = true, eveningReminderHour = 19, eveningReminderMinute = 0)

        val specs = CalendarEventBuilder.buildFractionEventSpecs(
            locations = listOf(dom, praca),
            pickups = pickups,
            prefs = prefs,
            fromDate = LocalDate.of(2026, 12, 1),
        )

        assertEquals(3, specs.size)

        val mtSpec = specs.first { it.locationId == dom.id && it.fraction == WasteFraction.MT }
        assertEquals("Plastik i metal (Dom)", mtSpec.title)
        assertEquals("Marszałkowska 1, 00-624 Warszawa", mtSpec.locationLine)
        assertEquals("evt:loc-dom:2026-12-14:MT", mtSpec.mappingKey)
        assertEquals("modpady://event/loc-dom/2026-12-14/MT", mtSpec.customAppUri)
        assertEquals(
            "Frakcja: Metale i tworzywa sztuczne\nAdres: Marszałkowska 1, 00-624 Warszawa\nŹródło: Warszawa 19115\nAplikacja: mOdpady",
            mtSpec.description,
        )

        val bioSpec = specs.first { it.locationId == dom.id && it.fraction == WasteFraction.BK }
        assertEquals("Bio (Dom)", bioSpec.title)

        val paperSpec = specs.first { it.locationId == praca.id && it.fraction == WasteFraction.OP }
        assertEquals("Papier (Praca)", paperSpec.title)

        specs.forEach { spec ->
            assertFalse("Emoji found in title: ${spec.title}", containsEmoji(spec.title))
            assertFalse("Emoji found in desc: ${spec.description}", containsEmoji(spec.description))
            assertFalse("Dash found in title: ${spec.title}", containsTypographicDash(spec.title))
            assertFalse("Dash found in desc: ${spec.description}", containsTypographicDash(spec.description))
            assertEquals(Instant.parse("2026-12-14T00:00:00Z").toEpochMilli(), spec.startUtcMs)
            assertEquals(Instant.parse("2026-12-15T00:00:00Z").toEpochMilli(), spec.endUtcMs)
            assertEquals(86_400_000L, spec.endUtcMs - spec.startUtcMs)
            assertEquals(listOf(300), spec.reminderMinutes)
        }
    }

    @Test
    fun reconcilesPerFractionReschedulesAndCleansUpLegacyCombinedEvents() {
        val today = LocalDate.of(2026, 5, 1)
        val existingMappings = listOf(
            CalendarMappingEntity("evt:loc-dom:2026-05-05:ZM", 1L, "loc-dom", 101L, "2026-05-05", 0L),
            CalendarMappingEntity("evt:loc-dom:2026-05-12:OS", 1L, "loc-dom", 102L, "2026-05-12", 0L),
            CalendarMappingEntity("evt:loc-dom:2026-05-28:BK", 1L, "loc-dom", 103L, "2026-05-28", 0L),
            CalendarMappingEntity("day:loc-dom:2026-05-05", 1L, "loc-dom", 98L, "2026-05-05", 0L),
            CalendarMappingEntity("wo:loc-dom:ZM:Z:2026-05-05", 1L, "loc-dom", 99L, "2026-05-05", 0L),
        )

        val desired = CalendarEventBuilder.buildFractionEventSpecs(
            locations = listOf(dom),
            pickups = listOf(
                PickupEventModel("a", dom.id, "ka", WasteFraction.ZM, LocalDate.of(2026, 5, 5)),
                PickupEventModel("b", dom.id, "kb", WasteFraction.OS, LocalDate.of(2026, 5, 14)),
                PickupEventModel("c", dom.id, "kc", WasteFraction.OP, LocalDate.of(2026, 6, 4)),
            ),
            prefs = AppPreferences(),
            fromDate = today,
        )

        val plan = CalendarEventBuilder.planReconciliation(desired, existingMappings, today)

        assertEquals(1, plan.toUpdateInPlace.size)
        assertEquals(101L, plan.toUpdateInPlace[0].first.androidEventId)

        assertEquals(1, plan.toMoveInPlace.size)
        assertEquals(102L, plan.toMoveInPlace[0].first.androidEventId)
        assertEquals(LocalDate.of(2026, 5, 14), plan.toMoveInPlace[0].second.date)
        assertEquals(WasteFraction.OS, plan.toMoveInPlace[0].second.fraction)

        assertEquals(1, plan.toInsert.size)
        assertEquals(LocalDate.of(2026, 6, 4), plan.toInsert[0].date)

        assertEquals(3, plan.toDelete.size)
        val deletedIds = plan.toDelete.map { it.androidEventId }.toSet()
        assertTrue(deletedIds.contains(103L))
        assertTrue(deletedIds.contains(98L))
        assertTrue(deletedIds.contains(99L))
    }

    @Test
    fun prioritizesPrimaryGoogleCalendarFirst() {
        val local = DeviceCalendarInfo(1L, "Lokalny", "local", "LOCAL", 0, true)
        val outlook = DeviceCalendarInfo(2L, "Kalendarz", "uzytkownik@example.org", "com.microsoft.office.outlook", 0, true)
        val googleSecondary = DeviceCalendarInfo(3L, "Rodzina", "uzytkownik@example.com", "com.google", 0, false)
        val googlePrimary = DeviceCalendarInfo(4L, "uzytkownik@example.com", "uzytkownik@example.com", "com.google", 0, true)

        val sorted = CalendarEventBuilder.sortCalendarsPrioritizingGoogle(
            listOf(local, outlook, googleSecondary, googlePrimary)
        )
        assertEquals(4L, sorted[0].id)
        assertEquals(3L, sorted[1].id)
        assertEquals(2L, sorted[2].id)
    }

    private fun containsEmoji(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (cp in 0x1F300..0x1FAFF || cp in 0x2600..0x27BF) return true
            i += Character.charCount(cp)
        }
        return false
    }

    private fun containsTypographicDash(text: String): Boolean =
        text.contains('\u2014') || text.contains('\u2013')
}
