package com.example.data.repo

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.db.dao.DownloadTaskDao
import com.example.data.db.dao.FileDao
import com.example.data.db.dao.TransferDao
import com.example.data.db.entity.DownloadTaskEntity
import com.example.data.db.entity.DownloadTaskState
import com.example.data.db.entity.FileEntity
import com.example.data.db.entity.TransferEntity
import com.example.data.prefs.UserPreferencesDataStore
import com.example.data.tdlib.TdLibManager
import com.example.data.worker.TransferQueueManager
import com.example.domain.model.CloudFile
import com.example.domain.model.FileTransferState
import com.example.domain.model.TransferItem
import com.example.domain.model.TransferState
import com.example.domain.repository.TransferRepository
import com.example.util.NetworkMonitor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TransferRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val transferDao: TransferDao,
    private val downloadTaskDao: DownloadTaskDao,
    private val fileDao: FileDao,
    private val tdLibManager: TdLibManager,
    private val queueManager: TransferQueueManager,
    private val prefs: UserPreferencesDataStore,
    private val networkMonitor: NetworkMonitor
) : TransferRepository {

    private val tempMsgIdGen = AtomicLong(-1000L)

    override fun observeTransfers(): Flow<List<TransferItem>> =
        combine(
            transferDao.observeAll(),
            downloadTaskDao.observeAll()
        ) { uploads, downloads ->
            val uploadItems = uploads.filter { it.type == "UP" }.map { it.toDomain() }
            val downloadItems = downloads.map { it.toTransferItem() }
            (downloadItems + uploadItems).sortedByDescending { it.createdAt }
        }

    override fun observeActiveCount(): Flow<Int> =
        combine(
            transferDao.observeActiveCount(),
            downloadTaskDao.observeActiveCount()
        ) { upActive, downActive ->
            upActive + downActive
        }

    override suspend fun enqueueUpload(accountId: Long, chatId: Long, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val now = System.currentTimeMillis()
        for (uri in uris) {
            val meta = resolveUriMetadata(uri)
            val tempMsgId = tempMsgIdGen.decrementAndGet()

            fileDao.upsert(
                FileEntity(
                    accountId = accountId,
                    chatId = chatId,
                    messageId = tempMsgId,
                    fileId = tempMsgId.toInt(),
                    name = meta.name,
                    mime = meta.mime,
                    size = meta.size,
                    date = now,
                    state = FileTransferState.UPLOADING.name
                )
            )

            transferDao.insert(
                TransferEntity(
                    accountId = accountId,
                    chatId = chatId,
                    messageId = tempMsgId,
                    fileId = 0,
                    fileName = meta.name,
                    mime = meta.mime,
                    type = "UP",
                    progress = 0f,
                    bytesDone = 0L,
                    bytesTotal = meta.size,
                    state = TransferState.QUEUED.name,
                    sourceUri = uri.toString(),
                    createdAt = now
                )
            )
        }
        queueManager.scheduleQueueProcessing()
    }

    override suspend fun enqueueDownload(file: CloudFile) {
        val existing = downloadTaskDao.findByFile(file.accountId, file.fileId)
        if (existing != null) {
            when (existing.state) {
                DownloadTaskState.QUEUED, DownloadTaskState.DOWNLOADING -> return
                DownloadTaskState.PAUSED, DownloadTaskState.FAILED -> {
                    resumeTransfer(-existing.id)
                    return
                }
                DownloadTaskState.DONE -> {
                    // Explicit re-download if local file is missing or user tapped Re-download
                    val exists = existing.localPath?.let { File(it).exists() } == true
                    if (exists && file.state == FileTransferState.DOWNLOADED) {
                        val prefix = tdLibManager.getDownloadedPrefixSize(file.accountId, file.fileId, 0L)
                        downloadTaskDao.upsert(
                            existing.copy(
                                state = DownloadTaskState.QUEUED,
                                downloadedOffset = prefix.coerceAtLeast(0L),
                                totalSize = file.size.coerceAtLeast(existing.totalSize),
                                error = null,
                                retryOnNetwork = false,
                                retryAttempt = 0,
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    } else {
                        val prefix = tdLibManager.getDownloadedPrefixSize(file.accountId, file.fileId, 0L)
                        downloadTaskDao.upsert(
                            existing.copy(
                                state = DownloadTaskState.QUEUED,
                                downloadedOffset = maxOf(existing.downloadedOffset, prefix),
                                totalSize = file.size.coerceAtLeast(existing.totalSize),
                                error = null,
                                retryOnNetwork = false,
                                retryAttempt = 0,
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    }
                }
            }
        } else {
            val existingPrefix = tdLibManager.getDownloadedPrefixSize(file.accountId, file.fileId, 0L)
            downloadTaskDao.upsert(
                DownloadTaskEntity(
                    accountId = file.accountId,
                    chatId = file.chatId,
                    messageId = file.messageId,
                    fileId = file.fileId,
                    fileName = file.name,
                    mime = file.mime,
                    downloadedOffset = existingPrefix,
                    totalSize = file.size,
                    state = DownloadTaskState.QUEUED,
                    localPath = file.localPath
                )
            )
        }

        fileDao.updateFileDownloadState(
            accountId = file.accountId,
            fileId = file.fileId,
            localPath = file.localPath,
            state = FileTransferState.DOWNLOADING.name
        )
        queueManager.scheduleQueueProcessing()
    }

    override suspend fun enqueueDownloadAll(accountId: Long, chatId: Long) {
        val files = fileDao.getAllInFolder(accountId, chatId)
        for (entity in files) {
            if (entity.state != FileTransferState.DOWNLOADED.name && entity.fileId > 0) {
                enqueueDownload(entity.toDomain())
            }
        }
    }

    override suspend fun pauseTransfer(transferId: Long) {
        if (transferId < 0L) {
            val dlId = -transferId
            val task = downloadTaskDao.getById(dlId) ?: return
            val prefix = if (task.fileId > 0) {
                tdLibManager.getDownloadedPrefixSize(task.accountId, task.fileId, 0L)
            } else {
                0L
            }
            if (task.fileId > 0) {
                // Cancel active download ONLY (never DeleteFile) to keep partial file intact
                tdLibManager.cancelDownloadFile(task.accountId, task.fileId)
            }
            val savedOffset = maxOf(task.downloadedOffset, prefix)
            downloadTaskDao.updatePausedOrState(
                id = dlId,
                state = DownloadTaskState.PAUSED,
                downloadedOffset = savedOffset,
                error = null,
                retryOnNetwork = false
            )
            queueManager.cancelWork(transferId)
            fileDao.updateFileDownloadState(
                accountId = task.accountId,
                fileId = task.fileId,
                localPath = task.localPath,
                state = FileTransferState.REMOTE.name
            )
            queueManager.scheduleQueueProcessing()
            return
        }

        val item = transferDao.getById(transferId) ?: return
        transferDao.updateState(transferId, TransferState.PAUSED.name)
        queueManager.cancelWork(transferId)
        if (item.type == "UP" && item.fileId > 0) {
            tdLibManager.cancelUploadFile(item.accountId, item.fileId)
        }
        queueManager.scheduleQueueProcessing()
    }

    override suspend fun resumeTransfer(transferId: Long) {
        if (transferId < 0L) {
            val dlId = -transferId
            val task = downloadTaskDao.getById(dlId) ?: return
            val prefix = if (task.fileId > 0) {
                tdLibManager.getDownloadedPrefixSize(task.accountId, task.fileId, 0L)
            } else {
                0L
            }
            val offset = maxOf(task.downloadedOffset, prefix)
            downloadTaskDao.updatePausedOrState(
                id = dlId,
                state = DownloadTaskState.QUEUED,
                downloadedOffset = offset,
                error = null,
                retryOnNetwork = false
            )
            fileDao.updateFileDownloadState(
                accountId = task.accountId,
                fileId = task.fileId,
                localPath = task.localPath,
                state = FileTransferState.DOWNLOADING.name
            )
            queueManager.scheduleQueueProcessing()
            return
        }

        transferDao.updateState(transferId, TransferState.QUEUED.name, null)
        queueManager.scheduleQueueProcessing()
    }

    override suspend fun pauseAllDownloads() {
        val active = downloadTaskDao.getAllActiveOrQueued()
        for (task in active) {
            pauseTransfer(-task.id)
        }
    }

    override suspend fun resumeAllDownloads() {
        val paused = downloadTaskDao.getAllPaused()
        for (task in paused) {
            val prefix = if (task.fileId > 0) {
                tdLibManager.getDownloadedPrefixSize(task.accountId, task.fileId, 0L)
            } else {
                0L
            }
            downloadTaskDao.updatePausedOrState(
                id = task.id,
                state = DownloadTaskState.QUEUED,
                downloadedOffset = maxOf(task.downloadedOffset, prefix),
                error = null,
                retryOnNetwork = false
            )
            fileDao.updateFileDownloadState(
                accountId = task.accountId,
                fileId = task.fileId,
                localPath = task.localPath,
                state = FileTransferState.DOWNLOADING.name
            )
        }
        if (paused.isNotEmpty()) {
            queueManager.scheduleQueueProcessing()
        }
    }

    override suspend fun reconcileDownloadsOnStartup(accountId: Long) {
        val unfinished = downloadTaskDao.getUnfinishedForAccount(accountId)
        if (unfinished.isEmpty()) return

        var hasQueued = false
        for (task in unfinished) {
            val info = tdLibManager.getFileInfo(accountId, task.fileId)
            val prefix = tdLibManager.getDownloadedPrefixSize(accountId, task.fileId, 0L)
            val resolvedPath = info?.localPath ?: task.localPath
            val total = maxOf(task.totalSize, info?.effectiveSize ?: 0L).coerceAtLeast(1L)

            if (info?.isDownloadingCompleted == true && !resolvedPath.isNullOrBlank() && File(resolvedPath).exists()) {
                downloadTaskDao.updateProgress(
                    id = task.id,
                    state = DownloadTaskState.DONE,
                    downloadedOffset = total,
                    totalSize = total,
                    speed = 0L,
                    localPath = resolvedPath,
                    error = null,
                    retryOnNetwork = false
                )
                fileDao.updateFileDownloadState(
                    accountId = accountId,
                    fileId = task.fileId,
                    localPath = resolvedPath,
                    state = FileTransferState.DOWNLOADED.name
                )
            } else {
                val reconciledOffset = maxOf(task.downloadedOffset, prefix, info?.downloadedSize ?: 0L)
                    .coerceIn(0L, total)
                when (task.state) {
                    DownloadTaskState.PAUSED -> {
                        downloadTaskDao.updatePausedOrState(
                            id = task.id,
                            state = DownloadTaskState.PAUSED,
                            downloadedOffset = reconciledOffset,
                            error = task.error,
                            retryOnNetwork = task.retryOnNetwork
                        )
                    }
                    DownloadTaskState.DOWNLOADING, DownloadTaskState.QUEUED -> {
                        downloadTaskDao.updatePausedOrState(
                            id = task.id,
                            state = DownloadTaskState.QUEUED,
                            downloadedOffset = reconciledOffset,
                            error = null,
                            retryOnNetwork = false
                        )
                        hasQueued = true
                    }
                }
            }
        }
        if (hasQueued) {
            queueManager.scheduleQueueProcessing()
        }
    }

    override suspend fun resumeNetworkPausedDownloads() {
        val candidates = downloadTaskDao.getNetworkPausedForAutoRetry()
        if (candidates.isEmpty()) return
        val currentPrefs = prefs.preferences.first()
        if (!networkMonitor.isOnlineNow()) return
        if (currentPrefs.wifiOnlyDownloads && !networkMonitor.isOnWifiOrUnmetered()) return

        for (task in candidates) {
            downloadTaskDao.updateStateOnly(
                id = task.id,
                state = DownloadTaskState.QUEUED,
                error = null,
                retryOnNetwork = false,
                retryAttempt = task.retryAttempt
            )
            fileDao.updateFileDownloadState(
                accountId = task.accountId,
                fileId = task.fileId,
                localPath = task.localPath,
                state = FileTransferState.DOWNLOADING.name
            )
        }
        queueManager.scheduleQueueProcessing()
    }

    override suspend fun isDownloadActiveOrQueued(accountId: Long, fileId: Int): Boolean {
        val task = downloadTaskDao.findByFile(accountId, fileId) ?: return false
        return task.state == DownloadTaskState.QUEUED || task.state == DownloadTaskState.DOWNLOADING
    }

    override suspend fun cancelTransfer(transferId: Long) {
        if (transferId < 0L) {
            val dlId = -transferId
            val task = downloadTaskDao.getById(dlId) ?: return
            queueManager.cancelWork(transferId)
            if (task.fileId > 0) {
                tdLibManager.cancelDownloadFile(task.accountId, task.fileId)
            }
            downloadTaskDao.deleteById(dlId)
            val existingFile = fileDao.getByFileId(task.accountId, task.fileId)
            if (existingFile != null && existingFile.state != FileTransferState.DOWNLOADED.name) {
                fileDao.updateFileDownloadState(
                    accountId = task.accountId,
                    fileId = task.fileId,
                    localPath = existingFile.localPath,
                    state = FileTransferState.REMOTE.name
                )
            }
            queueManager.scheduleQueueProcessing()
            return
        }

        val item = transferDao.getById(transferId) ?: return
        queueManager.cancelWork(transferId)
        if (item.type == "UP") {
            if (item.fileId > 0) tdLibManager.cancelUploadFile(item.accountId, item.fileId)
            if (item.messageId < 0L) {
                fileDao.deleteMessages(item.accountId, item.chatId, listOf(item.messageId))
            }
            item.sourceUri?.let { uriStr ->
                val lastSeg = Uri.parse(uriStr).lastPathSegment?.substringAfterLast('/')
                if (!lastSeg.isNullOrBlank()) {
                    File(context.cacheDir, "camera_temp/$lastSeg").takeIf { it.exists() }?.delete()
                }
            }
        }
        transferDao.deleteById(transferId)
        queueManager.scheduleQueueProcessing()
    }

    override suspend fun retryTransfer(transferId: Long) {
        if (transferId < 0L) {
            resumeTransfer(transferId)
        } else {
            transferDao.updateState(transferId, TransferState.QUEUED.name, null)
            queueManager.scheduleQueueProcessing()
        }
    }

    override suspend fun clearCompletedTransfers() {
        transferDao.clearCompleted()
        downloadTaskDao.clearCompleted()
    }

    private data class UriMetadata(val name: String, val mime: String, val size: Long)

    private fun resolveUriMetadata(uri: Uri): UriMetadata {
        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
        var name = "upload_${System.currentTimeMillis()}"
        var size = 0L
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                    if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                }
            }
        }
        return UriMetadata(name, mime, size)
    }
}
