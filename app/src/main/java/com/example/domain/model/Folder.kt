package com.example.domain.model

enum class FolderType {
    SAVED_MESSAGES,
    GROUP,
    SUPERGROUP,
    CHANNEL
}

data class Folder(
    val id: Long,
    val accountId: Long,
    val chatId: Long,
    val name: String,
    val type: FolderType,
    val memberCount: Int,
    val unreadCount: Int,
    val fileCount: Int,
    val totalBytes: Long,
    val latestThumbnailPath: String? = null,
    val latestFileMime: String? = null,
    val lastUpdated: Long,
    val archived: Boolean = false
)
