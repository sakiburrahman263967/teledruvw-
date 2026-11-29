package com.example.domain.model

enum class FolderType {
    SAVED_MESSAGES,
    GROUP,
    SUPERGROUP,
    CHANNEL
}

enum class MyFoldersSortOption(val label: String) {
    MANUAL("Manual"),
    RECENT("Recent"),
    NAME("Name")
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
    val archived: Boolean = false,
    val isInMyFolders: Boolean = false,
    val isPinned: Boolean = false,
    val sortOrder: Int = 0,
    val addedToMyFoldersAt: Long = 0L
)
