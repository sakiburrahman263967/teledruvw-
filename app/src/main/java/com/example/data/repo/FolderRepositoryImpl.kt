package com.example.data.repo

import com.example.data.db.dao.FileDao
import com.example.data.db.dao.FolderDao
import com.example.data.tdlib.TdLibManager
import com.example.domain.model.Folder
import com.example.domain.model.FolderStorageBreakdown
import com.example.domain.model.StorageStats
import com.example.domain.repository.FolderRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FolderRepositoryImpl @Inject constructor(
    private val folderDao: FolderDao,
    private val fileDao: FileDao,
    private val tdLibManager: TdLibManager
) : FolderRepository {

    override fun observeFolders(accountId: Long, includeArchived: Boolean): Flow<List<Folder>> =
        folderDao.observeByAccount(accountId, includeArchived).map { entities ->
            entities.map { it.toDomain() }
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
            folderDao.getFolder(accountId, created.id)?.toDomain()
                ?: error("Created folder could not be stored")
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
