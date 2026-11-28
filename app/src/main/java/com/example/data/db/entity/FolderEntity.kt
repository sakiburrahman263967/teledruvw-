package com.example.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.domain.model.Folder
import com.example.domain.model.FolderType

@Entity(
    tableName = "folders",
    indices = [Index(value = ["accountId", "chatId"], unique = true)]
)
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val accountId: Long,
    val chatId: Long,
    val name: String,
    val type: String,
    val memberCount: Int = 0,
    val unreadCount: Int = 0,
    val fileCount: Int = 0,
    val totalBytes: Long = 0L,
    val latestThumbnailPath: String? = null,
    val latestFileMime: String? = null,
    val lastUpdated: Long = 0L,
    val archived: Boolean = false
) {
    fun toDomain() = Folder(
        id = id,
        accountId = accountId,
        chatId = chatId,
        name = name,
        type = runCatching { FolderType.valueOf(type) }.getOrDefault(FolderType.GROUP),
        memberCount = memberCount,
        unreadCount = unreadCount,
        fileCount = fileCount,
        totalBytes = totalBytes,
        latestThumbnailPath = latestThumbnailPath,
        latestFileMime = latestFileMime,
        lastUpdated = lastUpdated,
        archived = archived
    )
}
