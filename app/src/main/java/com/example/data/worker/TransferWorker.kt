package com.example.data.worker

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.example.data.db.dao.FileDao
import com.example.data.db.dao.TransferDao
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
    private val fileDao: FileDao,
    private val tdLibManager: TdLibManager,
    private val queueManager: TransferQueueManager,
    private val notificationHelper: NotificationHelper,
    private val prefs: UserPreferencesDataStore,
    private val networkMonitor: NetworkMonitor
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val transferId = inputData.getLong(KEY_TRANSFER_ID, -1L)
        if (transferId <= 0L) return Result.failure()

        val transfer = transferDao.getById(transferId) ?: return Result.success()
        if (transfer.state == TransferState.PAUSED.name || transfer.state == TransferState.DONE.name) {
            return Result.success()
        }

        val isUpload = transfer.type == "UP"
        if (!isUpload && prefs.preferences.first().wifiOnlyDownloads && !networkMonitor.isOnWifiOrUnmetered()) {
            transferDao.updateState(transferId, TransferState.QUEUED.name, "Waiting for Wi-Fi")
            return Result.retry()
        }

        setForegroundSafe(createForegroundInfo(transferId.toInt(), transfer.fileName, isUpload, 0))
        queueManager.markRunning(transferId)

        return try {
            if (isUpload) {
                executeUpload(transferId)
            } else {
                executeDownload(transferId)
            }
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

    private suspend fun executeDownload(transferId: Long) {
        val transfer = transferDao.getById(transferId) ?: return
        tdLibManager.startSessionForAccount(transfer.accountId)
        val initialFile = tdLibManager.startDownloadFile(transfer.accountId, transfer.fileId)
        if (initialFile.isDownloadingCompleted && !initialFile.localPath.isNullOrBlank()) {
            notificationHelper.notifyTransferComplete(transferId.toInt(), transfer.fileName, isUpload = false)
            return
        }

        // Monitor file updates until completed, paused, or cancelled (with GetFile fallback so rapid events are never missed)
        while (true) {
            val current = transferDao.getById(transferId) ?: return
            if (current.state == TransferState.DONE.name) {
                notificationHelper.notifyTransferComplete(transferId.toInt(), current.fileName, isUpload = false)
                return
            }
            if (current.state == TransferState.PAUSED.name || current.state == TransferState.FAILED.name) {
                tdLibManager.cancelDownloadFile(current.accountId, current.fileId)
                return
            }

            val update = withTimeoutOrNull(1200L) {
                tdLibManager.fileUpdates.first { it.id == transfer.fileId }
            } ?: tdLibManager.refreshFileState(transfer.accountId, transfer.fileId)

            if (update != null) {
                val percent = if (update.effectiveSize > 0) {
                    ((update.downloadedSize * 100) / update.effectiveSize).toInt().coerceIn(0, 100)
                } else 0
                setForegroundSafe(createForegroundInfo(transferId.toInt(), transfer.fileName, false, percent))

                if (update.isDownloadingCompleted && !update.localPath.isNullOrBlank()) {
                    notificationHelper.notifyTransferComplete(transferId.toInt(), transfer.fileName, isUpload = false)
                    return
                }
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
                // Wait briefly for upload completion update or monitor progress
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

            // Clean up optimistic temporary file row (negative messageId)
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
        // Also support direct file:// URI inside cacheDir/camera_temp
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
