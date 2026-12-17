package pl.modpady.app.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import pl.modpady.app.data.local.AppDatabase
import pl.modpady.app.data.preferences.UserPreferencesRepository
import pl.modpady.app.domain.model.POLAND_ZONE
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

object ReminderScheduler {

    const val EXTRA_PICKUP_DATE_ISO = "extra_pickup_date_iso"
    const val EXTRA_IS_EVENING = "extra_is_evening"

    private const val REQ_CODE_EVENING = 4101
    private const val REQ_CODE_MORNING = 4102

    /**
     * Schedules the next upcoming evening-before and (optionally) morning-of reminders
     * across all enabled locations using AlarmManager (safe on Android 12+ exact-alarm rules).
     */
    suspend fun rescheduleNextReminders(context: Context) {
        val db = AppDatabase.getInstance(context)
        val prefs = UserPreferencesRepository(context).current()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        cancelAlarm(context, alarmManager, REQ_CODE_EVENING)
        cancelAlarm(context, alarmManager, REQ_CODE_MORNING)

        val nowZoned = ZonedDateTime.now(POLAND_ZONE)
        val today = nowZoned.toLocalDate()
        val enabledIds = db.locationDao().getAll().filter { it.enabled }.map { it.id }.toSet()
        if (enabledIds.isEmpty()) return

        val upcomingDates = db.pickupEventDao()
            .getActiveFrom(today.toString())
            .filter { it.locationId in enabledIds }
            .map { LocalDate.parse(it.pickupDateIso) }
            .distinct()
            .sorted()

        if (upcomingDates.isEmpty()) return

        // 1. Next evening-before reminder (default 19:00 day before pickup)
        if (prefs.eveningReminderEnabled) {
            val eveTime = LocalTime.of(
                prefs.eveningReminderHour.coerceIn(0, 23),
                prefs.eveningReminderMinute.coerceIn(0, 59),
            )
            for (pickupDate in upcomingDates) {
                val triggerAt = ZonedDateTime.of(pickupDate.minusDays(1), eveTime, POLAND_ZONE)
                if (triggerAt.isAfter(nowZoned.plusSeconds(15))) {
                    scheduleExactOrInexact(
                        context = context,
                        alarmManager = alarmManager,
                        requestCode = REQ_CODE_EVENING,
                        triggerAtMillis = triggerAt.toInstant().toEpochMilli(),
                        pickupDate = pickupDate,
                        isEvening = true,
                    )
                    break
                }
            }
        }

        // 2. Optional morning-of reminder (default 07:00 on pickup day)
        if (prefs.morningReminderEnabled) {
            val mornTime = LocalTime.of(
                prefs.morningReminderHour.coerceIn(0, 23),
                prefs.morningReminderMinute.coerceIn(0, 59),
            )
            for (pickupDate in upcomingDates) {
                val triggerAt = ZonedDateTime.of(pickupDate, mornTime, POLAND_ZONE)
                if (triggerAt.isAfter(nowZoned.plusSeconds(15))) {
                    scheduleExactOrInexact(
                        context = context,
                        alarmManager = alarmManager,
                        requestCode = REQ_CODE_MORNING,
                        triggerAtMillis = triggerAt.toInstant().toEpochMilli(),
                        pickupDate = pickupDate,
                        isEvening = false,
                    )
                    break
                }
            }
        }
    }

    private fun scheduleExactOrInexact(
        context: Context,
        alarmManager: AlarmManager,
        requestCode: Int,
        triggerAtMillis: Long,
        pickupDate: LocalDate,
        isEvening: Boolean,
    ) {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_PICKUP_DATE_ISO, pickupDate.toString())
            putExtra(EXTRA_IS_EVENING, isEvening)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

        if (canExact) {
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
                return
            } catch (_: SecurityException) {
                // Fall back gracefully below
            }
        }
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
    }

    private fun cancelAlarm(context: Context, alarmManager: AlarmManager, requestCode: Int) {
        val intent = Intent(context, ReminderReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }
}
