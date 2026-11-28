package com.example.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.domain.model.TransferItem
import com.example.domain.model.TransferState
import com.example.domain.model.TransferType

object DownloadTaskState {
    const val QUEUED = "QUEUED"
    const val DOWNLOADING = "DOWNLOADING"
    const val PAUSED = "PAUSED"
    const val DONE = "DONE"
    const val FAILED = "FAILED"
}

@Entity(
    tableName = "download_tasks",
    indices = [
        Index(value = ["accountId", "fileId"], unique = true),
        Index(value = ["state"])
    ]
)
data class DownloadTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val accountId: Long,
    val chatId: Long,
    val messageId: Long,
    val fileId: Int,
    val fileName: String,
    val mime: String = "application/octet-stream",
    val downloadedOffset: Long = 0L,
    val totalSize: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val state: String = DownloadTaskState.QUEUED,
    val localPath: String? = null,
    val error: String? = null,
    val retryOnNetwork: Boolean = false,
    val retryAttempt: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toTransferItem(): TransferItem {
        val mappedState = when (state) {
            DownloadTaskState.DOWNLOADING -> TransferState.RUNNING
            DownloadTaskState.PAUSED -> TransferState.PAUSED
            DownloadTaskState.DONE -> TransferState.DONE
            DownloadTaskState.FAILED -> TransferState.FAILED
            else -> TransferState.QUEUED
        }
        val progress = if (mappedState == TransferState.DONE) {
            1f
        } else if (totalSize > 0L) {
            (downloadedOffset.toFloat() / totalSize.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        return TransferItem(
            id = -id,
            accountId = accountId,
            chatId = chatId,
            messageId = messageId,
            fileId = fileId,
            fileName = fileName,
            mime = mime,
            type = TransferType.DOWNLOAD,
            progress = progress,
            bytesDone = if (mappedState == TransferState.DONE && totalSize > 0L) totalSize else downloadedOffset,
            bytesTotal = totalSize,
            speedBytesPerSec = if (mappedState == TransferState.RUNNING) speedBytesPerSec else 0L,
            state = mappedState,
            localPath = localPath,
            sourceUri = null,
            error = error,
            createdAt = createdAt
        )
    }
}
