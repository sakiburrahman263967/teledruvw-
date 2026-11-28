package com.example.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.domain.model.CloudFile
import com.example.domain.model.FileTransferState

@Entity(
    tableName = "files",
    indices = [
        Index(value = ["accountId", "chatId", "messageId"], unique = true),
        Index(value = ["accountId", "fileId"])
    ]
)
data class FileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val accountId: Long,
    val chatId: Long,
    val messageId: Long,
    val fileId: Int,
    val name: String,
    val mime: String,
    val size: Long,
    val date: Long,
    val isStarred: Boolean = false,
    val localPath: String? = null,
    val thumbnailPath: String? = null,
    val thumbnailFileId: Int? = null,
    val state: String = FileTransferState.REMOTE.name
) {
    fun toDomain(folderName: String = "", starredOverride: Boolean? = null) = CloudFile(
        id = id,
        accountId = accountId,
        chatId = chatId,
        messageId = messageId,
        fileId = fileId,
        name = name,
        mime = mime,
        size = size,
        date = date,
        isStarred = starredOverride ?: isStarred,
        localPath = localPath,
        thumbnailPath = thumbnailPath,
        thumbnailFileId = thumbnailFileId,
        state = runCatching { FileTransferState.valueOf(state) }.getOrDefault(FileTransferState.REMOTE),
        folderName = folderName
    )
}
