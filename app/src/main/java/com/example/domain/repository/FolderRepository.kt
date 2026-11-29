package com.example.domain.repository

import com.example.domain.model.Folder
import com.example.domain.model.StorageStats
import kotlinx.coroutines.flow.Flow

interface FolderRepository {
    fun observeMyFolders(accountId: Long, includeArchived: Boolean = false): Flow<List<Folder>>
    fun observeFolders(accountId: Long, includeArchived: Boolean = false): Flow<List<Folder>>
    fun observeFolder(accountId: Long, chatId: Long): Flow<Folder?>
    suspend fun refreshFolders(accountId: Long)
    suspend fun createFolder(accountId: Long, name: String, asChannel: Boolean): Result<Folder>
    suspend fun renameFolder(accountId: Long, chatId: Long, newName: String): Result<Unit>
    suspend fun setFolderArchived(accountId: Long, chatId: Long, archived: Boolean)
    suspend fun addToMyFolders(accountId: Long, chatId: Long, pinned: Boolean = false)
    suspend fun addMultipleToMyFolders(accountId: Long, chatIds: List<Long>)
    suspend fun removeFromMyFolders(accountId: Long, chatId: Long)
    suspend fun removeMultipleFromMyFolders(accountId: Long, chatIds: List<Long>)
    suspend fun setMyFolderPinned(accountId: Long, chatId: Long, pinned: Boolean)
    suspend fun reorderMyFolders(accountId: Long, orderedChatIds: List<Long>)
    suspend fun deleteFolder(accountId: Long, chatId: Long): Result<Unit>
    suspend fun getStorageStats(accountId: Long): StorageStats
}
