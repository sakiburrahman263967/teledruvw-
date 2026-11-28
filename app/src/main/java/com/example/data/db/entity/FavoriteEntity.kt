package com.example.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import com.example.domain.model.CloudFile
import com.example.domain.model.FileTransferState

@Entity(
    tableName = "favorites",
    primaryKeys = ["accountId", "chatId", "messageId"],
    indices = [Index(value = ["accountId", "addedAt"])]
)
data class FavoriteEntity(
    val accountId: Long,
    val chatId: Long,
    val messageId: Long,
    val fileId: Int,
    val name: String,
    val mime: String,
    val category: String,
    val size: Long,
    val date: Long,
    val thumbnailFileId: Int? = null,
    val thumbnailPath: String? = null,
    val localPath: String? = null,
    val addedAt: Long = System.currentTimeMillis()
) {
    fun toDomain(
        liveFile: FileEntity? = null,
        folderName: String = ""
    ): CloudFile = CloudFile(
        id = liveFile?.id ?: (accountId * 31L + chatId * 17L + messageId),
        accountId = accountId,
        chatId = chatId,
        messageId = messageId,
        fileId = liveFile?.fileId ?: fileId,
        name = liveFile?.name ?: name,
        mime = liveFile?.mime ?: mime,
        size = liveFile?.size ?: size,
        date = liveFile?.date ?: date,
        isStarred = true,
        localPath = liveFile?.localPath ?: localPath,
        thumbnailPath = liveFile?.thumbnailPath ?: thumbnailPath,
        thumbnailFileId = liveFile?.thumbnailFileId ?: thumbnailFileId,
        state = liveFile?.state?.let {
            runCatching { FileTransferState.valueOf(it) }.getOrDefault(FileTransferState.REMOTE)
        } ?: if (!localPath.isNullOrBlank()) FileTransferState.DOWNLOADED else FileTransferState.REMOTE,
        folderName = folderName
    )
}
