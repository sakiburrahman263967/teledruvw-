package com.example.domain.model

data class FolderStorageBreakdown(
    val chatId: Long,
    val folderName: String,
    val fileCount: Int,
    val totalBytes: Long
)

data class StorageStats(
    val totalBytes: Long,
    val totalFiles: Int,
    val localCacheBytes: Long,
    val folderBreakdowns: List<FolderStorageBreakdown>
)
