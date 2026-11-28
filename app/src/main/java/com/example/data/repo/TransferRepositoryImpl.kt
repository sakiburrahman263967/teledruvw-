package com.example.data.repo

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.db.dao.FileDao
import com.example.data.db.dao.TransferDao
import com.example.data.db.entity.FileEntity
import com.example.data.db.entity.TransferEntity
import com.example.data.tdlib.TdLibManager
import com.example.data.worker.TransferQueueManager
import com.example.domain.model.CloudFile
import com.example.domain.model.FileTransferState
import com.example.domain.model.TransferItem
import com.example.domain.model.TransferState
import com.example.domain.repository.TransferRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TransferRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val transferDao: TransferDao,
    private val fileDao: FileDao,
    private val tdLibManager: TdLibManager,
    private val queueManager: TransferQueueManager
) : TransferRepository {

    private val tempMsgIdGen = AtomicLong(-1000L)

    override fun observeTransfers(): Flow<List<TransferItem>> =
        transferDao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeActiveCount(): Flow<Int> = transferDao.observeActiveCount()

    override suspend fun enqueueUpload(accountId: Long, chatId: Long, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val now = System.currentTimeMillis()
        for (uri in uris) {
            val meta = resolveUriMetadata(uri)
            val tempMsgId = tempMsgIdGen.decrementAndGet()

            // Optimistic file entry in folder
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
        val existing = transferDao.findActiveDownload(file.accountId, file.fileId)
        if (existing != null) {
            if (existing.state == TransferState.PAUSED.name) {
                resumeTransfer(existing.id)
            }
            return
        }
        transferDao.insert(
            TransferEntity(
                accountId = file.accountId,
                chatId = file.chatId,
                messageId = file.messageId,
                fileId = file.fileId,
                fileName = file.name,
                mime = file.mime,
                type = "DOWN",
                progress = 0f,
                bytesDone = 0L,
                bytesTotal = file.size,
                state = TransferState.QUEUED.name,
                createdAt = System.currentTimeMillis()
            )
        )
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
        val item = transferDao.getById(transferId) ?: return
        transferDao.updateState(transferId, TransferState.PAUSED.name)
        queueManager.cancelWork(transferId)
        if (item.type == "DOWN" && item.fileId > 0) {
            tdLibManager.cancelDownloadFile(item.accountId, item.fileId)
        }
        queueManager.scheduleQueueProcessing()
    }

    override suspend fun resumeTransfer(transferId: Long) {
        transferDao.updateState(transferId, TransferState.QUEUED.name, null)
        queueManager.scheduleQueueProcessing()
    }

    override suspend fun cancelTransfer(transferId: Long) {
        val item = transferDao.getById(transferId) ?: return
        queueManager.cancelWork(transferId)
        if (item.type == "DOWN" && item.fileId > 0) {
            tdLibManager.cancelDownloadFile(item.accountId, item.fileId)
        } else if (item.type == "UP") {
            if (item.fileId > 0) tdLibManager.cancelUploadFile(item.accountId, item.fileId)
            if (item.messageId < 0L) {
                fileDao.deleteMessages(item.accountId, item.chatId, listOf(item.messageId))
            }
            item.sourceUri?.let { uriStr ->
                val lastSeg = Uri.parse(uriStr).lastPathSegment?.substringAfterLast('/')
                if (!lastSeg.isNullOrBlank()) {
                    java.io.File(context.cacheDir, "camera_temp/$lastSeg").takeIf { it.exists() }?.delete()
                }
            }
        }
        transferDao.deleteById(transferId)
        queueManager.scheduleQueueProcessing()
    }

    override suspend fun retryTransfer(transferId: Long) {
        transferDao.updateState(transferId, TransferState.QUEUED.name, null)
        queueManager.scheduleQueueProcessing()
    }

    override suspend fun clearCompletedTransfers() {
        transferDao.clearCompleted()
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
