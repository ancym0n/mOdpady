package pl.modpady.app.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import pl.modpady.app.MOdpadyApp
import pl.modpady.app.domain.model.POLAND_ZONE
import java.time.LocalDate
import java.util.concurrent.TimeUnit

class SyncWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val trigger = inputData.getString(KEY_TRIGGER) ?: "periodic"
        val app = applicationContext as? MOdpadyApp ?: return Result.failure()
        val summary = app.repository.syncAll(trigger = trigger, showSystemNotifications = true)

        // Around month boundaries (28..31 and 1..2), 19115 publishes next months: schedule a bonus check in 8h
        val prefs = app.preferencesRepository.current()
        if (trigger == "periodic" && prefs.monthBoundaryExtraSync) {
            val day = LocalDate.now(POLAND_ZONE).dayOfMonth
            if (day >= 28 || day <= 2) {
                SyncWorkScheduler.scheduleMonthBoundaryBonusCheck(applicationContext)
            }
        }

        return if (summary.locationsSynced > 0 || summary.errors.isEmpty()) {
            Result.success()
        } else {
            Result.retry()
        }
    }

    companion object {
        const val KEY_TRIGGER = "trigger"
    }
}

object SyncWorkScheduler {

    private const val UNIQUE_PERIODIC_SYNC = "modpady_periodic_sync"
    private const val UNIQUE_IMMEDIATE_SYNC = "modpady_immediate_sync"
    private const val UNIQUE_BOUNDARY_SYNC = "modpady_month_boundary_sync"

    fun schedulePeriodicSync(context: Context, intervalHours: Int) {
        val safeHours = intervalHours.coerceIn(6, 72).toLong()
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(false)
            .build()

        val request = PeriodicWorkRequestBuilder<SyncWorker>(safeHours, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .setInputData(workDataOf(SyncWorker.KEY_TRIGGER to "periodic"))
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_SYNC,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun triggerOneTimeBackgroundSync(context: Context, trigger: String = "manual") {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .setInputData(workDataOf(SyncWorker.KEY_TRIGGER to trigger))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_IMMEDIATE_SYNC,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun scheduleMonthBoundaryBonusCheck(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .setInitialDelay(8, TimeUnit.HOURS)
            .setInputData(workDataOf(SyncWorker.KEY_TRIGGER to "month_boundary"))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_BOUNDARY_SYNC,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }
}
