package com.example.data.worker

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.example.data.db.dao.DownloadTaskDao
import com.example.data.db.dao.FileDao
import com.example.data.db.dao.TransferDao
import com.example.data.db.entity.DownloadTaskState
import com.example.data.prefs.UserPreferencesDataStore
import com.example.data.tdlib.TdLibManager
import com.example.domain.model.FileTransferState
import com.example.domain.model.TransferState
import com.example.util.NetworkMonitor
import com.example.util.NotificationHelper
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

@HiltWorker
class TransferWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val transferDao: TransferDao,
    private val downloadTaskDao: DownloadTaskDao,
    private val fileDao: FileDao,
    private val tdLibManager: TdLibManager,
    private val queueManager: TransferQueueManager,
    private val notificationHelper: NotificationHelper,
    private val prefs: UserPreferencesDataStore,
    private val networkMonitor: NetworkMonitor
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val transferId = inputData.getLong(KEY_TRANSFER_ID, 0L)
        if (transferId == 0L) return Result.failure()

        return if (transferId < 0L) {
            handleDownloadWork(-transferId, transferId)
        } else {
            handleUploadWork(transferId)
        }
    }

    private suspend fun handleDownloadWork(dlId: Long, workerTransferId: Long): Result {
        val task = downloadTaskDao.getById(dlId) ?: return Result.success()
        if (task.state == DownloadTaskState.PAUSED || task.state == DownloadTaskState.DONE) {
            return Result.success()
        }

        val currentPrefs = prefs.preferences.first()
        if (!networkMonitor.isOnlineNow() ||
            (currentPrefs.wifiOnlyDownloads && !networkMonitor.isOnWifiOrUnmetered())
        ) {
            val prefix = if (task.fileId > 0) {
                tdLibManager.getDownloadedPrefixSize(task.accountId, task.fileId, 0L)
            } else {
                0L
            }
            val savedOffset = maxOf(task.downloadedOffset, prefix)
            downloadTaskDao.updatePausedOrState(
                id = dlId,
                state = DownloadTaskState.PAUSED,
                downloadedOffset = savedOffset,
                error = if (currentPrefs.wifiOnlyDownloads) "Waiting for Wi-Fi" else "Waiting for network",
                retryOnNetwork = true
            )
            return Result.retry()
        }

        val initialPercent = if (task.totalSize > 0L) {
            ((task.downloadedOffset * 100L) / task.totalSize).toInt().coerceIn(0, 100)
        } else {
            0
        }
        setForegroundSafe(
            createForegroundInfo(
                notificationId = workerTransferId.toInt(),
                fileName = task.fileName,
                isUpload = false,
                percent = initialPercent
            )
        )
        queueManager.markRunning(workerTransferId)

        return try {
            val completed = executeDownload(dlId, workerTransferId)
            queueManager.scheduleQueueProcessing()
            if (completed) Result.success() else Result.retry()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val latest = downloadTaskDao.getById(dlId)
            if (latest?.state == DownloadTaskState.PAUSED) {
                return Result.success()
            }
            val prefix = if (task.fileId > 0) {
                tdLibManager.getDownloadedPrefixSize(task.accountId, task.fileId, 0L)
            } else {
                0L
            }
            val savedOffset = maxOf(latest?.downloadedOffset ?: task.downloadedOffset, prefix)
            if (!networkMonitor.isOnlineNow()) {
                downloadTaskDao.updatePausedOrState(
                    id = dlId,
                    state = DownloadTaskState.PAUSED,
                    downloadedOffset = savedOffset,
                    error = "Paused — waiting for network",
                    retryOnNetwork = true
                )
                return Result.retry()
            }
            if (runAttemptCount < 4) {
                downloadTaskDao.updateProgress(
                    id = dlId,
                    state = DownloadTaskState.QUEUED,
                    downloadedOffset = savedOffset,
                    totalSize = latest?.totalSize ?: task.totalSize,
                    speed = 0L,
                    localPath = latest?.localPath,
                    error = "Retrying: ${t.message}",
                    retryOnNetwork = false
                )
                Result.retry()
            } else {
                downloadTaskDao.updateProgress(
                    id = dlId,
                    state = DownloadTaskState.FAILED,
                    downloadedOffset = savedOffset,
                    totalSize = latest?.totalSize ?: task.totalSize,
                    speed = 0L,
                    localPath = latest?.localPath,
                    error = t.message ?: "Download failed",
                    retryOnNetwork = false
                )
                notificationHelper.notifyTransferFailed(workerTransferId.toInt(), task.fileName, t.message)
                queueManager.scheduleQueueProcessing()
                Result.failure()
            }
        }
    }

    /**
     * @return true if finished/paused cleanly (do not retry via WorkManager), false if interrupted by network drop (retry).
     */
    private suspend fun executeDownload(dlId: Long, workerTransferId: Long): Boolean {
        val task = downloadTaskDao.getById(dlId) ?: return true
        tdLibManager.startSessionForAccount(task.accountId)

        val currentPrefix = tdLibManager.getDownloadedPrefixSize(task.accountId, task.fileId, 0L)
        val resumeOffset = maxOf(task.downloadedOffset, currentPrefix).coerceAtLeast(0L)

        // Persist reconciled offset immediately so UI displays exact resumed percentage right away
        downloadTaskDao.updateProgress(
            id = dlId,
            state = DownloadTaskState.DOWNLOADING,
            downloadedOffset = resumeOffset,
            totalSize = task.totalSize,
            speed = 0L,
            localPath = task.localPath,
            error = null,
            retryOnNetwork = false
        )

        val initialFile = if (tdLibManager.isStreamingFile(task.fileId)) {
            tdLibManager.getFileInfo(task.accountId, task.fileId)
        } else {
            if (tdLibManager.shouldYieldToActiveStream(task.fileId)) {
                tdLibManager.cancelDownloadFile(task.accountId, task.fileId)
                downloadTaskDao.updatePausedOrState(
                    id = dlId,
                    state = DownloadTaskState.QUEUED,
                    downloadedOffset = resumeOffset,
                    error = TdLibManager.PAUSED_FOR_STREAM_MESSAGE,
                    retryOnNetwork = false
                )
                return true
            }
            tdLibManager.startDownloadFile(
                accountId = task.accountId,
                fileId = task.fileId,
                offset = resumeOffset,
                priority = if (tdLibManager.hasActiveStream()) 1 else 32
            )
        }
        if (initialFile?.isDownloadingCompleted == true && !initialFile.localPath.isNullOrBlank()) {
            notificationHelper.notifyTransferComplete(workerTransferId.toInt(), task.fileName, isUpload = false)
            return true
        }

        while (true) {
            val current = downloadTaskDao.getById(dlId) ?: return true
            if (current.state == DownloadTaskState.DONE) {
                notificationHelper.notifyTransferComplete(workerTransferId.toInt(), current.fileName, isUpload = false)
                return true
            }
            if (current.state == DownloadTaskState.PAUSED || current.state == DownloadTaskState.FAILED) {
                tdLibManager.cancelDownloadFile(current.accountId, current.fileId)
                return true
            }

            if (tdLibManager.shouldYieldToActiveStream(current.fileId)) {
                val prefix = tdLibManager.getDownloadedPrefixSize(current.accountId, current.fileId, 0L)
                tdLibManager.cancelDownloadFile(current.accountId, current.fileId)
                downloadTaskDao.updatePausedOrState(
                    id = dlId,
                    state = DownloadTaskState.QUEUED,
                    downloadedOffset = maxOf(current.downloadedOffset, prefix),
                    error = TdLibManager.PAUSED_FOR_STREAM_MESSAGE,
                    retryOnNetwork = false
                )
                return true
            }

            val currentPrefs = prefs.preferences.first()
            if (!networkMonitor.isOnlineNow() ||
                (currentPrefs.wifiOnlyDownloads && !networkMonitor.isOnWifiOrUnmetered())
            ) {
                val prefix = tdLibManager.getDownloadedPrefixSize(current.accountId, current.fileId, 0L)
                tdLibManager.cancelDownloadFile(current.accountId, current.fileId)
                downloadTaskDao.updatePausedOrState(
                    id = dlId,
                    state = DownloadTaskState.PAUSED,
                    downloadedOffset = maxOf(current.downloadedOffset, prefix),
                    error = if (currentPrefs.wifiOnlyDownloads && !networkMonitor.isOnWifiOrUnmetered()) {
                        "Paused — waiting for Wi-Fi"
                    } else {
                        "Paused — waiting for network"
                    },
                    retryOnNetwork = true
                )
                fileDao.updateFileDownloadState(
                    accountId = current.accountId,
                    fileId = current.fileId,
                    localPath = current.localPath,
                    state = FileTransferState.REMOTE.name
                )
                return false
            }

            val update = withTimeoutOrNull(1200L) {
                tdLibManager.fileUpdates.first { it.id == task.fileId }
            } ?: tdLibManager.refreshFileState(task.accountId, task.fileId)

            if (update != null) {
                val latestAfterUpdate = downloadTaskDao.getById(dlId) ?: return true
                if (latestAfterUpdate.state == DownloadTaskState.PAUSED) {
                    tdLibManager.cancelDownloadFile(latestAfterUpdate.accountId, latestAfterUpdate.fileId)
                    return true
                }

                val total = update.effectiveSize.coerceAtLeast(current.totalSize).coerceAtLeast(1L)
                val done = maxOf(
                    latestAfterUpdate.downloadedOffset,
                    update.downloadedSize,
                    if (update.downloadOffset > 0L) update.downloadOffset + update.downloadedPrefixSize else update.downloadedPrefixSize
                ).coerceIn(0L, total)
                val percent = ((done * 100L) / total).toInt().coerceIn(0, 100)

                setForegroundSafe(createForegroundInfo(workerTransferId.toInt(), task.fileName, false, percent))

                if (update.isDownloadingCompleted && !update.localPath.isNullOrBlank()) {
                    notificationHelper.notifyTransferComplete(workerTransferId.toInt(), task.fileName, isUpload = false)
                    return true
                }

                // If TDLib unexpectedly stopped downloading while not paused/completed, restart from latest offset
                // unless active video streaming currently owns this fileId's seek offset.
                if (!update.isDownloadingActive && !tdLibManager.isStreamingFile(current.fileId)) {
                    val nextOffset = maxOf(done, tdLibManager.getDownloadedPrefixSize(current.accountId, current.fileId, 0L))
                    tdLibManager.startDownloadFile(
                        accountId = current.accountId,
                        fileId = current.fileId,
                        offset = nextOffset,
                        priority = 32
                    )
                }
            }
        }
    }

    private suspend fun handleUploadWork(transferId: Long): Result {
        val transfer = transferDao.getById(transferId) ?: return Result.success()
        if (transfer.state == TransferState.PAUSED.name || transfer.state == TransferState.DONE.name) {
            return Result.success()
        }

        setForegroundSafe(createForegroundInfo(transferId.toInt(), transfer.fileName, true, 0))
        queueManager.markRunning(transferId)

        return try {
            executeUpload(transferId)
            queueManager.scheduleQueueProcessing()
            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val attempts = runAttemptCount
            if (attempts < 4) {
                transferDao.updateState(transferId, TransferState.QUEUED.name, "Retrying: ${t.message}")
                Result.retry()
            } else {
                transfer.sourceUri?.let { runCatching { deleteTemporaryCameraFileIfOwned(Uri.parse(it)) } }
                transferDao.updateState(transferId, TransferState.FAILED.name, t.message ?: "Transfer failed")
                notificationHelper.notifyTransferFailed(transferId.toInt(), transfer.fileName, t.message)
                queueManager.scheduleQueueProcessing()
                Result.failure()
            }
        }
    }

    private suspend fun executeUpload(transferId: Long) = withContext(Dispatchers.IO) {
        val transfer = transferDao.getById(transferId) ?: return@withContext
        val uriStr = transfer.sourceUri ?: error("Missing upload source URI")
        val uri = Uri.parse(uriStr)

        val stagingDir = File(applicationContext.cacheDir, "staging").apply { mkdirs() }
        val safeName = transfer.fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val stagedFile = File(stagingDir, "${transferId}_$safeName")

        try {
            applicationContext.contentResolver.openInputStream(uri)?.use { input ->
                stagedFile.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                        copied += read
                        val prepProgress = if (transfer.bytesTotal > 0L) {
                            (copied.toFloat() / transfer.bytesTotal.toFloat()).coerceIn(0f, 0.25f)
                        } else 0.1f
                        transferDao.updateProgress(
                            id = transferId,
                            state = TransferState.RUNNING.name,
                            progress = prepProgress,
                            bytesDone = (copied * 0.25).toLong(),
                            bytesTotal = transfer.bytesTotal.coerceAtLeast(copied),
                            speed = 0L,
                            localPath = stagedFile.absolutePath,
                            error = null
                        )
                    }
                }
            } ?: error("Cannot read selected file URI")

            tdLibManager.startSessionForAccount(transfer.accountId)
            val sentMsg = tdLibManager.sendFileMessage(
                accountId = transfer.accountId,
                chatId = transfer.chatId,
                localPath = stagedFile.absolutePath,
                mime = transfer.mime
            )

            val uploadedFile = sentMsg.file
            if (uploadedFile != null) {
                transferDao.updateTdlibIds(transferId, uploadedFile.fileId, sentMsg.id)
                var finished = false
                var lastBytes = 0L
                var lastTime = System.currentTimeMillis()
                while (!finished) {
                    val current = transferDao.getById(transferId) ?: break
                    if (current.state == TransferState.PAUSED.name) {
                        tdLibManager.cancelUploadFile(current.accountId, uploadedFile.fileId)
                        return@withContext
                    }
                    val update = runCatching {
                        withTimeoutOrNull(1200L) {
                            tdLibManager.fileUpdates.first { it.id == uploadedFile.fileId }
                        } ?: tdLibManager.refreshFileState(current.accountId, uploadedFile.fileId)
                    }.getOrNull() ?: break

                    val total = update.effectiveSize.coerceAtLeast(stagedFile.length()).coerceAtLeast(1L)
                    val done = update.uploadedSize.coerceAtLeast(0L)
                    val now = System.currentTimeMillis()
                    val speed = if (now > lastTime) ((done - lastBytes).coerceAtLeast(0L) * 1000L) / (now - lastTime) else 0L
                    lastBytes = done
                    lastTime = now

                    val progress = if (update.isUploadingCompleted) 1f else (done.toFloat() / total.toFloat()).coerceIn(0.25f, 0.99f)
                    transferDao.updateProgress(
                        id = transferId,
                        state = if (update.isUploadingCompleted) TransferState.DONE.name else TransferState.RUNNING.name,
                        progress = progress,
                        bytesDone = if (update.isUploadingCompleted) total else done,
                        bytesTotal = total,
                        speed = speed,
                        localPath = null,
                        error = null
                    )
                    setForegroundSafe(
                        createForegroundInfo(transferId.toInt(), transfer.fileName, true, (progress * 100).toInt())
                    )
                    if (update.isUploadingCompleted || !update.isUploadingActive) {
                        finished = true
                    }
                    delay(100)
                }
            }

            if (transfer.messageId < 0L) {
                fileDao.deleteMessages(transfer.accountId, transfer.chatId, listOf(transfer.messageId))
            }
            if (uploadedFile != null) {
                tdLibManager.upsertMessageFile(
                    accountId = transfer.accountId,
                    chatId = transfer.chatId,
                    messageId = sentMsg.id,
                    dateMillis = sentMsg.dateMillis,
                    file = uploadedFile.copy(localPath = null, isDownloaded = false)
                )
            }
            tdLibManager.recomputeFolderStats(transfer.accountId, transfer.chatId, System.currentTimeMillis())

            transferDao.updateProgress(
                id = transferId,
                state = TransferState.DONE.name,
                progress = 1f,
                bytesDone = stagedFile.length(),
                bytesTotal = stagedFile.length(),
                speed = 0L,
                localPath = null,
                error = null
            )
            fileDao.updateFileDownloadState(
                accountId = transfer.accountId,
                fileId = uploadedFile?.fileId ?: 0,
                localPath = null,
                state = FileTransferState.REMOTE.name
            )
            notificationHelper.notifyTransferComplete(transferId.toInt(), transfer.fileName, isUpload = true)
            deleteTemporaryCameraFileIfOwned(uri)
        } finally {
            stagedFile.delete()
        }
    }

    private fun deleteTemporaryCameraFileIfOwned(uri: Uri) {
        val fileName = uri.lastPathSegment?.substringAfterLast('/') ?: return
        val cameraDir = File(applicationContext.cacheDir, "camera_temp")
        val candidate = File(cameraDir, fileName)
        if (candidate.exists()) {
            candidate.delete()
        }
        if (uri.scheme == "file") {
            uri.path?.let { path ->
                val direct = File(path)
                if (direct.absolutePath.startsWith(cameraDir.absolutePath) && direct.exists()) {
                    direct.delete()
                }
            }
        }
    }

    private fun createForegroundInfo(notificationId: Int, fileName: String, isUpload: Boolean, percent: Int): ForegroundInfo {
        val notification = notificationHelper.buildTransferProgressNotification(fileName, isUpload, percent)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    private suspend fun setForegroundSafe(info: ForegroundInfo) {
        runCatching { setForeground(info) }
    }

    companion object {
        const val KEY_TRANSFER_ID = "transfer_id"
    }
}
