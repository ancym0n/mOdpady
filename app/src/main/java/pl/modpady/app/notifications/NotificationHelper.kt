package pl.modpady.app.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import pl.modpady.app.MainActivity
import pl.modpady.app.R
import pl.modpady.app.domain.model.PolishDateFormatter
import pl.modpady.app.domain.model.ScheduleChangeModel
import pl.modpady.app.domain.model.SyncSummary
import pl.modpady.app.domain.model.WasteFraction
import pl.modpady.app.i18n.AppStringsRepository
import pl.modpady.app.i18n.fmt
import java.time.LocalDate

object NotificationHelper {

    const val CHANNEL_SYNC = "modpady_sync"
    const val CHANNEL_CHANGES = "modpady_changes"
    const val CHANNEL_REMINDERS = "modpady_reminders"

    const val NOTIF_ID_SYNC = 1001
    const val NOTIF_ID_CHANGES = 1002
    const val NOTIF_ID_TRANSFER = 1003
    const val NOTIF_ID_REMINDER_BASE = 2000
    const val NOTIF_ID_TEST = 1099

    private const val BRAND_RED_INT = 0xFFC41230.toInt()

    fun ensureChannels(context: Context) {
        AppStringsRepository.ensureInitialized(context)
        val n = AppStringsRepository.current.notifications
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val syncChannel = NotificationChannel(
            CHANNEL_SYNC,
            n.channelSyncName,
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = n.channelSyncDesc
            setShowBadge(false)
        }

        val changesChannel = NotificationChannel(
            CHANNEL_CHANGES,
            n.channelChangesName,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = n.channelChangesDesc
        }

        val remindersChannel = NotificationChannel(
            CHANNEL_REMINDERS,
            n.channelRemindersName,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = n.channelRemindersDesc
        }

        nm.createNotificationChannels(listOf(syncChannel, changesChannel, remindersChannel))
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun openAppIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun showSyncInProgress(
        context: Context,
        detail: String = AppStringsRepository.current.notifications.syncDefaultDetail,
        progressPercent: Int? = null,
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)
        val builder = NotificationCompat.Builder(context, CHANNEL_SYNC)
            .setSmallIcon(R.drawable.ic_stat_waste)
            .setColor(BRAND_RED_INT)
            .setContentTitle(AppStringsRepository.current.app.name)
            .setContentText(detail)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent(context))

        if (progressPercent != null) {
            builder.setProgress(100, progressPercent.coerceIn(0, 100), false)
        } else {
            builder.setProgress(0, 0, true)
        }
        NotificationManagerCompat.from(context).notify(NOTIF_ID_SYNC, builder.build())
    }

    fun cancelSyncNotification(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIF_ID_SYNC)
    }

    /** Transient loading-bar notification for file exports, PDF creation, backups, and update downloads. */
    fun showTransferProgress(
        context: Context,
        title: String,
        detail: String,
        progressPercent: Int? = null,
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)
        val builder = NotificationCompat.Builder(context, CHANNEL_SYNC)
            .setSmallIcon(R.drawable.ic_stat_waste)
            .setColor(BRAND_RED_INT)
            .setContentTitle(title)
            .setContentText(detail)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent(context))

        if (progressPercent != null) {
            builder.setProgress(100, progressPercent.coerceIn(0, 100), false)
        } else {
            builder.setProgress(0, 0, true)
        }
        NotificationManagerCompat.from(context).notify(NOTIF_ID_TRANSFER, builder.build())
    }

    fun cancelTransferNotification(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIF_ID_TRANSFER)
    }

    /** Clears the loading notification immediately when sync finishes so nothing lingers in the shade. */
    fun showSyncFinished(
        context: Context,
        @Suppress("UNUSED_PARAMETER") summary: SyncSummary,
        @Suppress("UNUSED_PARAMETER") notifyEvenIfNoChanges: Boolean,
    ) {
        cancelSyncNotification(context)
    }

    fun showScheduleChangesAlert(context: Context, changes: List<ScheduleChangeModel>) {
        if (!hasNotificationPermission(context)) return
        val important = changes.filter { it.changeType in setOf("moved", "cancelled", "month_added", "added") }
        if (important.isEmpty()) return
        ensureChannels(context)

        val n = AppStringsRepository.current.notifications
        val first = important.first()
        val title = when {
            important.any { it.changeType == "moved" } -> n.changeMovedTitle
            important.any { it.changeType == "cancelled" } -> n.changeCancelledTitle
            else -> n.changeAddedTitle
        }
        val body = if (important.size == 1) {
            first.summary
        } else {
            important.take(4).joinToString("\n") { it.summary }
        }

        val notif = NotificationCompat.Builder(context, CHANNEL_CHANGES)
            .setSmallIcon(R.drawable.ic_stat_waste)
            .setColor(BRAND_RED_INT)
            .setContentTitle(title)
            .setContentText(first.summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .build()
        NotificationManagerCompat.from(context).notify(NOTIF_ID_CHANGES, notif)
    }

    fun showPickupReminder(
        context: Context,
        locationName: String,
        pickupDate: LocalDate,
        fractions: List<WasteFraction>,
        isEveningBefore: Boolean,
        notifIdOffset: Int,
    ) {
        if (!hasNotificationPermission(context) || fractions.isEmpty()) return
        ensureChannels(context)

        val n = AppStringsRepository.current.notifications
        val sorted = fractions.sortedBy { it.sortRank }
        val fractionsLine = sorted.joinToString(", ") { it.shortName }
        val title = if (isEveningBefore) {
            n.eveningReminderTitle.fmt("location" to locationName)
        } else {
            n.morningReminderTitle.fmt("location" to locationName)
        }
        val body = if (isEveningBefore) {
            n.eveningReminderBody.fmt(
                "fractions" to fractionsLine,
                "location" to locationName,
                "date" to PolishDateFormatter.fullWeekdayAndDate(pickupDate),
            )
        } else {
            n.morningReminderBody.fmt(
                "fractions" to fractionsLine,
                "location" to locationName,
                "date" to PolishDateFormatter.fullWeekdayAndDate(pickupDate),
            )
        }

        val notif = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_stat_waste)
            .setColor(BRAND_RED_INT)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .build()
        NotificationManagerCompat.from(context).notify(NOTIF_ID_REMINDER_BASE + notifIdOffset, notif)
    }

    fun showTestNotification(context: Context): Boolean {
        if (!hasNotificationPermission(context)) return false
        ensureChannels(context)
        val n = AppStringsRepository.current.notifications
        val notif = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_stat_waste)
            .setColor(BRAND_RED_INT)
            .setContentTitle(n.testTitle)
            .setContentText(n.testBody)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .build()
        NotificationManagerCompat.from(context).notify(NOTIF_ID_TEST, notif)
        return true
    }
}
