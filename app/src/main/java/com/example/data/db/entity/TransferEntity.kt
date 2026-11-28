package com.example.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.model.TransferItem
import com.example.domain.model.TransferState
import com.example.domain.model.TransferType

@Entity(tableName = "transfers")
data class TransferEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val accountId: Long,
    val chatId: Long,
    val messageId: Long = 0L,
    val fileId: Int = 0,
    val fileName: String,
    val mime: String = "application/octet-stream",
    val type: String, // UP / DOWN
    val progress: Float = 0f,
    val bytesDone: Long = 0L,
    val bytesTotal: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val state: String = TransferState.QUEUED.name,
    val localPath: String? = null,
    val sourceUri: String? = null,
    val error: String? = null,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toDomain() = TransferItem(
        id = id,
        accountId = accountId,
        chatId = chatId,
        messageId = messageId,
        fileId = fileId,
        fileName = fileName,
        mime = mime,
        type = if (type == "UP") TransferType.UPLOAD else TransferType.DOWNLOAD,
        progress = progress,
        bytesDone = bytesDone,
        bytesTotal = bytesTotal,
        speedBytesPerSec = speedBytesPerSec,
        state = runCatching { TransferState.valueOf(state) }.getOrDefault(TransferState.QUEUED),
        localPath = localPath,
        sourceUri = sourceUri,
        error = error,
        createdAt = createdAt
    )
}
