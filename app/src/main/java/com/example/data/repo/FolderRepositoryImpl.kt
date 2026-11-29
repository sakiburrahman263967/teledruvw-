package com.example.data.repo

import com.example.data.db.dao.FileDao
import com.example.data.db.dao.FolderDao
import com.example.data.db.dao.MyFolderDao
import com.example.data.db.entity.MyFolderEntity
import com.example.data.tdlib.TdLibManager
import com.example.domain.model.Folder
import com.example.domain.model.FolderStorageBreakdown
import com.example.domain.model.StorageStats
import com.example.domain.repository.FolderRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FolderRepositoryImpl @Inject constructor(
    private val folderDao: FolderDao,
    private val myFolderDao: MyFolderDao,
    private val fileDao: FileDao,
    private val tdLibManager: TdLibManager
) : FolderRepository {

    override fun observeMyFolders(accountId: Long, includeArchived: Boolean): Flow<List<Folder>> =
        combine(
            folderDao.observeByAccount(accountId, includeArchived),
            myFolderDao.observeByAccount(accountId)
        ) { folderEntities, myEntries ->
            val folderByChat = folderEntities.associateBy { it.chatId }
            myEntries.mapNotNull { entry ->
                folderByChat[entry.chatId]?.toDomain()?.copy(
                    isInMyFolders = true,
                    isPinned = entry.pinned,
                    sortOrder = entry.sortOrder,
                    addedToMyFoldersAt = entry.createdAt
                )
            }
        }

    override fun observeFolders(accountId: Long, includeArchived: Boolean): Flow<List<Folder>> =
        combine(
            folderDao.observeByAccount(accountId, includeArchived),
            myFolderDao.observeByAccount(accountId)
        ) { folderEntities, myEntries ->
            val myByChat = myEntries.associateBy { it.chatId }
            folderEntities.map { entity ->
                val myEntry = myByChat[entity.chatId]
                entity.toDomain().copy(
                    isInMyFolders = myEntry != null,
                    isPinned = myEntry?.pinned ?: false,
                    sortOrder = myEntry?.sortOrder ?: Int.MAX_VALUE,
                    addedToMyFoldersAt = myEntry?.createdAt ?: 0L
                )
            }
        }

    override fun observeFolder(accountId: Long, chatId: Long): Flow<Folder?> =
        folderDao.observeFolder(accountId, chatId).map { it?.toDomain() }

    override suspend fun refreshFolders(accountId: Long) {
        tdLibManager.refreshChats(accountId)
    }

    override suspend fun createFolder(accountId: Long, name: String, asChannel: Boolean): Result<Folder> =
        runCatching {
            val trimmed = name.trim()
            require(trimmed.isNotEmpty()) { "Folder name cannot be empty" }
            val created = tdLibManager.createFolderChat(accountId, trimmed, asChannel)
            val entry = myFolderDao.getOne(accountId, created.id)
            folderDao.getFolder(accountId, created.id)?.toDomain()?.copy(
                isInMyFolders = entry != null,
                isPinned = entry?.pinned ?: false,
                sortOrder = entry?.sortOrder ?: 0,
                addedToMyFoldersAt = entry?.createdAt ?: System.currentTimeMillis()
            ) ?: error("Created folder could not be stored")
        }

    override suspend fun renameFolder(accountId: Long, chatId: Long, newName: String): Result<Unit> =
        runCatching {
            val trimmed = newName.trim()
            require(trimmed.isNotEmpty()) { "Folder name cannot be empty" }
            tdLibManager.renameFolderChat(accountId, chatId, trimmed)
        }

    override suspend fun setFolderArchived(accountId: Long, chatId: Long, archived: Boolean) {
        folderDao.setArchived(accountId, chatId, archived)
    }

    override suspend fun addToMyFolders(accountId: Long, chatId: Long, pinned: Boolean) {
        if (myFolderDao.getOne(accountId, chatId) != null) return
        val nextSort = (myFolderDao.getMaxSortOrder(accountId) ?: 0) + 1
        myFolderDao.insertIgnore(
            MyFolderEntity(
                accountId = accountId,
                chatId = chatId,
                createdAt = System.currentTimeMillis(),
                sortOrder = nextSort,
                pinned = pinned
            )
        )
    }

    override suspend fun addMultipleToMyFolders(accountId: Long, chatIds: List<Long>) {
        if (chatIds.isEmpty()) return
        var nextSort = (myFolderDao.getMaxSortOrder(accountId) ?: 0) + 1
        val now = System.currentTimeMillis()
        chatIds.distinct().forEach { chatId ->
            if (myFolderDao.getOne(accountId, chatId) == null) {
                myFolderDao.insertIgnore(
                    MyFolderEntity(
                        accountId = accountId,
                        chatId = chatId,
                        createdAt = now,
                        sortOrder = nextSort++,
                        pinned = false
                    )
                )
            }
        }
    }

    override suspend fun removeFromMyFolders(accountId: Long, chatId: Long) {
        myFolderDao.delete(accountId, chatId)
    }

    override suspend fun removeMultipleFromMyFolders(accountId: Long, chatIds: List<Long>) {
        if (chatIds.isEmpty()) return
        myFolderDao.deleteMany(accountId, chatIds)
    }

    override suspend fun setMyFolderPinned(accountId: Long, chatId: Long, pinned: Boolean) {
        myFolderDao.setPinned(accountId, chatId, pinned)
    }

    override suspend fun reorderMyFolders(accountId: Long, orderedChatIds: List<Long>) {
        if (orderedChatIds.isEmpty()) return
        myFolderDao.updateSortOrders(accountId, orderedChatIds)
    }

    override suspend fun deleteFolder(accountId: Long, chatId: Long): Result<Unit> =
        runCatching {
            tdLibManager.deleteFolderChat(accountId, chatId)
        }

    override suspend fun getStorageStats(accountId: Long): StorageStats {
        val folders = folderDao.getAllForAccount(accountId)
        val breakdowns = folders.map { folder ->
            FolderStorageBreakdown(
                chatId = folder.chatId,
                folderName = folder.name,
                fileCount = folder.fileCount,
                totalBytes = folder.totalBytes
            )
        }.sortedByDescending { it.totalBytes }

        val storageDir = tdLibManager.getAccountStorageDir(accountId)
        val localCacheBytes = calculateDirBytes(File(storageDir, "files"))
        return StorageStats(
            totalBytes = breakdowns.sumOf { it.totalBytes },
            totalFiles = breakdowns.sumOf { it.fileCount },
            localCacheBytes = localCacheBytes,
            folderBreakdowns = breakdowns
        )
    }

    private fun calculateDirBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}
