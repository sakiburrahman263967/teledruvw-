package com.example.data.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.db.dao.TransferDao
import com.example.data.prefs.UserPreferencesDataStore
import com.example.domain.model.TransferState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TransferQueueManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val transferDao: TransferDao,
    private val prefs: UserPreferencesDataStore
) {
    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    suspend fun scheduleQueueProcessing() {
        val currentPrefs = prefs.preferences.first()
        val queued = transferDao.getQueued()
        if (queued.isEmpty()) return

        var runningDownloads = transferDao.countRunningByType("DOWN")
        var runningUploads = transferDao.countRunningByType("UP")

        for (item in queued) {
            if (item.type == "DOWN" && runningDownloads < currentPrefs.maxConcurrentDownloads) {
                runningDownloads++
                enqueueWorker(item.id, wifiOnly = currentPrefs.wifiOnlyDownloads)
            } else if (item.type == "UP" && runningUploads < currentPrefs.maxConcurrentUploads) {
                runningUploads++
                enqueueWorker(item.id, wifiOnly = false)
            }
        }
    }

    suspend fun refreshConstraintsForQueuedDownloads() {
        val currentPrefs = prefs.preferences.first()
        val queued = transferDao.getQueued()
        for (item in queued) {
            if (item.type == "DOWN") {
                enqueueWorker(
                    transferId = item.id,
                    wifiOnly = currentPrefs.wifiOnlyDownloads,
                    replaceExisting = true
                )
            }
        }
    }

    private fun enqueueWorker(
        transferId: Long,
        wifiOnly: Boolean,
        replaceExisting: Boolean = false
    ) {
        val networkType = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(networkType)
            .build()

        val input = Data.Builder()
            .putLong(TransferWorker.KEY_TRANSFER_ID, transferId)
            .build()

        val request = OneTimeWorkRequestBuilder<TransferWorker>()
            .setConstraints(constraints)
            .setInputData(input)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .addTag(workerTag(transferId))
            .build()

        workManager.enqueueUniqueWork(
            workerTag(transferId),
            if (replaceExisting) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun cancelWork(transferId: Long) {
        workManager.cancelUniqueWork(workerTag(transferId))
    }

    suspend fun markRunning(transferId: Long) {
        transferDao.updateState(transferId, TransferState.RUNNING.name)
    }

    companion object {
        fun workerTag(transferId: Long) = "teledruvw_transfer_$transferId"
    }
}
