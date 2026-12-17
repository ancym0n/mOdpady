package pl.modpady.app.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import pl.modpady.app.data.local.AppDatabase
import pl.modpady.app.domain.model.WasteFraction
import java.time.LocalDate

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val dateIso = intent.getStringExtra(ReminderScheduler.EXTRA_PICKUP_DATE_ISO) ?: return
        val isEvening = intent.getBooleanExtra(ReminderScheduler.EXTRA_IS_EVENING, true)
        val pickupDate = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = AppDatabase.getInstance(context)
                val locations = db.locationDao().getAll()
                    .filter { it.enabled }
                    .associateBy { it.id }

                val pickupsOnDate = db.pickupEventDao()
                    .getActiveFrom(pickupDate.toString())
                    .filter { it.pickupDateIso == dateIso && it.locationId in locations }

                val grouped = pickupsOnDate.groupBy { it.locationId }
                var offset = if (isEvening) 0 else 50
                for ((locId, events) in grouped) {
                    val loc = locations[locId] ?: continue
                    val fractions = events
                        .mapNotNull { WasteFraction.fromCode(it.fractionCode) }
                        .distinct()
                    NotificationHelper.showPickupReminder(
                        context = context,
                        locationName = loc.name,
                        pickupDate = pickupDate,
                        fractions = fractions,
                        isEveningBefore = isEvening,
                        notifIdOffset = offset++,
                    )
                }

                // Arm the next reminder automatically
                ReminderScheduler.rescheduleNextReminders(context)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
