package com.example.domain.model

enum class TransferType {
    UPLOAD,
    DOWNLOAD
}

enum class TransferState {
    QUEUED,
    RUNNING,
    PAUSED,
    DONE,
    FAILED
}

data class TransferItem(
    val id: Long,
    val accountId: Long,
    val chatId: Long,
    val messageId: Long,
    val fileId: Int,
    val fileName: String,
    val mime: String,
    val type: TransferType,
    val progress: Float,
    val bytesDone: Long,
    val bytesTotal: Long,
    val speedBytesPerSec: Long,
    val state: TransferState,
    val localPath: String? = null,
    val sourceUri: String? = null,
    val error: String? = null,
    val createdAt: Long
)
