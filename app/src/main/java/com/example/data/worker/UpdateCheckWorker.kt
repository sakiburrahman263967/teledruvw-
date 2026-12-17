package com.example.data.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.prefs.UserPreferencesDataStore
import com.example.data.update.AppUpdateManager
import com.example.util.NotificationHelper
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

@HiltWorker
class UpdateCheckWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val appUpdateManager: AppUpdateManager,
    private val prefs: UserPreferencesDataStore,
    private val notificationHelper: NotificationHelper
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val enabled = prefs.preferences.first().autoCheckUpdatesEnabled
        if (!enabled) return Result.success()

        val update = appUpdateManager.checkForUpdates(manual = false, silent = true)
            ?: return Result.success()

        val skippedTag = prefs.getSkippedUpdateTag()
        val lastNotified = prefs.getLastNotifiedUpdateTag()
        if (skippedTag.equals(update.tagName, ignoreCase = true) ||
            lastNotified.equals(update.tagName, ignoreCase = true)
        ) {
            return Result.success()
        }

        val summary = if (update.highlights.isNotEmpty()) {
            update.highlights.take(3).joinToString(separator = "\n") { "• $it" }
        } else {
            "A new Teledruvw release is available on GitHub."
        }
        notificationHelper.notifyUpdateAvailable(
            versionTag = update.tagName,
            highlights = summary
        )
        prefs.setLastNotifiedUpdateTag(update.tagName)
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "teledruvw_github_update_check"

        fun schedule(context: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(WORK_NAME)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
