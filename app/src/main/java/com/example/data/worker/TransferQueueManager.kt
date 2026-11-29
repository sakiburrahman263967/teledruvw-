package com.example.data.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.db.dao.DownloadTaskDao
import com.example.data.db.dao.TransferDao
import com.example.data.db.entity.DownloadTaskState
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
    private val downloadTaskDao: DownloadTaskDao,
    private val prefs: UserPreferencesDataStore
) {
    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }
    private val streamingPaused = java.util.concurrent.atomic.AtomicBoolean(false)

    fun setStreamingPaused(paused: Boolean) {
        streamingPaused.set(paused)
    }

    fun isStreamingPaused(): Boolean = streamingPaused.get()

    suspend fun scheduleQueueProcessing() {
        val currentPrefs = prefs.preferences.first()

        // Pause background download dequeuing while a video is actively streaming so stream gets full bandwidth.
        if (!streamingPaused.get()) {
            // Process download_tasks queue up to maxConcurrentDownloads (1..5)
            val queuedDownloads = downloadTaskDao.getQueued()
            var runningDownloads = downloadTaskDao.countDownloading()
            for (dl in queuedDownloads) {
                if (runningDownloads >= currentPrefs.maxConcurrentDownloads) break
                runningDownloads++
                enqueueWorker(
                    transferId = -dl.id,
                    wifiOnly = currentPrefs.wifiOnlyDownloads
                )
            }
        }

        // Process upload transfers queue up to maxConcurrentUploads
        val queuedUploads = transferDao.getQueued()
        var runningUploads = transferDao.countRunningByType("UP")
        for (item in queuedUploads) {
            if (item.type == "UP" && runningUploads < currentPrefs.maxConcurrentUploads) {
                runningUploads++
                enqueueWorker(transferId = item.id, wifiOnly = false)
            }
        }
    }

    suspend fun refreshConstraintsForQueuedDownloads() {
        val currentPrefs = prefs.preferences.first()
        val queuedDownloads = downloadTaskDao.getQueued()
        for (dl in queuedDownloads) {
            enqueueWorker(
                transferId = -dl.id,
                wifiOnly = currentPrefs.wifiOnlyDownloads,
                replaceExisting = true
            )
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
        if (transferId < 0L) {
            downloadTaskDao.updateStateOnly(-transferId, DownloadTaskState.DOWNLOADING)
        } else {
            transferDao.updateState(transferId, TransferState.RUNNING.name)
        }
    }

    companion object {
        fun workerTag(transferId: Long) = "teledruvw_transfer_$transferId"
    }
}
