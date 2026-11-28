package com.example.domain.repository

import com.example.domain.model.CloudFile
import kotlinx.coroutines.flow.Flow

interface FileRepository {
    fun observeFilesInFolder(accountId: Long, chatId: Long): Flow<List<CloudFile>>
    fun observeStarredFiles(accountId: Long): Flow<List<CloudFile>>
    fun observeStarredCount(accountId: Long): Flow<Int>
    fun searchGlobalFiles(query: String): Flow<List<CloudFile>>
    suspend fun loadMoreHistory(
        accountId: Long,
        chatId: Long,
        limit: Int = 50,
        resetCursor: Boolean = false
    ): Result<Int>
    suspend fun searchFolderRemote(accountId: Long, chatId: Long, query: String): Result<List<CloudFile>>
    suspend fun toggleStar(file: CloudFile)
    suspend fun deleteFiles(accountId: Long, chatId: Long, messageIds: List<Long>): Result<Unit>
    suspend fun getLocalCacheSizeBytes(): Long
    suspend fun clearLocalCache(accountId: Long? = null, olderThanDays: Int = 0): Long
}
