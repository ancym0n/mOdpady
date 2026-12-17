package pl.modpady.app.calendar

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import pl.modpady.app.data.preferences.AppPreferences
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.PickupEventModel
import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.i18n.AppStringsRepository
import pl.modpady.app.notifications.NotificationHelper
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Generates an RFC 5545 compliant iCalendar (.ics) file with per-fraction events,
 * zero emojis, zero dashes, and exact evening-before VALARM reminders.
 */
object IcsExporter {

    private val basicDateFmt = DateTimeFormatter.BASIC_ISO_DATE
    private val utcStampFmt = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)

    fun generateIcs(
        locations: List<LocationModel>,
        pickups: List<PickupEventModel>,
        prefs: AppPreferences,
        fromDate: LocalDate = LocalDate.now(POLAND_ZONE),
        calendarTitle: String = AppStringsRepository.current.calendarSync.icsCalendarTitle,
    ): String {
        val specs = CalendarEventBuilder.buildFractionEventSpecs(locations, pickups, prefs, fromDate)
        val dtStamp = utcStampFmt.format(Instant.now())

        val sb = StringBuilder(4096)
        fun line(raw: String) {
            var col = 0
            for (ch in raw) {
                val bytes = ch.toString().toByteArray(Charsets.UTF_8).size
                if (col + bytes > 74) {
                    sb.append("\r\n ")
                    col = 1
                }
                sb.append(ch)
                col += bytes
            }
            sb.append("\r\n")
        }

        line("BEGIN:VCALENDAR")
        line("VERSION:2.0")
        line("PRODID:-//mOdpady//Harmonogram wywozu odpadow//PL")
        line("CALSCALE:GREGORIAN")
        line("METHOD:PUBLISH")
        line("X-WR-CALNAME:${escape(calendarTitle)}")
        line("X-WR-TIMEZONE:Europe/Warsaw")

        for (spec in specs) {
            val startStr = spec.date.format(basicDateFmt)
            val endStr = spec.date.plusDays(1).format(basicDateFmt)
            val uid = "${spec.mappingKey.replace(':', '-')}@modpady.pl"

            line("BEGIN:VEVENT")
            line("UID:${escape(uid)}")
            line("DTSTAMP:$dtStamp")
            line("DTSTART;VALUE=DATE:$startStr")
            line("DTEND;VALUE=DATE:$endStr")
            line("SUMMARY:${escape(spec.title)}")
            line("LOCATION:${escape(spec.locationLine)}")
            line("DESCRIPTION:${escape(spec.description)}")
            line("TRANSP:TRANSPARENT")
            for (mins in spec.reminderMinutes) {
                line("BEGIN:VALARM")
                line("ACTION:DISPLAY")
                line("DESCRIPTION:${escape(spec.title)}")
                line("TRIGGER:-PT${mins}M")
                line("END:VALARM")
            }
            line("END:VEVENT")
        }

        line("END:VCALENDAR")
        return sb.toString()
    }

    fun createShareIntent(
        context: Context,
        locations: List<LocationModel>,
        pickups: List<PickupEventModel>,
        prefs: AppPreferences,
    ): Intent {
        AppStringsRepository.ensureInitialized(context)
        val strings = AppStringsRepository.current
        NotificationHelper.showTransferProgress(
            context = context,
            title = strings.notifications.icsExportingTitle,
            detail = strings.notifications.icsPreparingDetail,
            progressPercent = 40,
        )
        try {
            val icsContent = generateIcs(locations, pickups, prefs)
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, "mOdpady-harmonogram.ics")
            file.writeText(icsContent, Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            return Intent(Intent.ACTION_SEND).apply {
                type = "text/calendar"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, strings.calendarSync.icsShareSubject)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } finally {
            NotificationHelper.cancelTransferNotification(context)
        }
    }

    private fun escape(s: String): String = s
        .replace("\\", "\\\\")
        .replace(";", "\\;")
        .replace(",", "\\,")
        .replace("\n", "\\n")
}
