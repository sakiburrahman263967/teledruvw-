package com.example.data.repo

import android.content.Context
import com.example.data.db.dao.FavoriteDao
import com.example.data.db.dao.FileDao
import com.example.data.db.dao.FolderDao
import com.example.data.db.entity.FavoriteEntity
import com.example.data.tdlib.TdLibManager
import com.example.domain.model.CloudFile
import com.example.domain.repository.FileRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FileRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fileDao: FileDao,
    private val folderDao: FolderDao,
    private val favoriteDao: FavoriteDao,
    private val tdLibManager: TdLibManager
) : FileRepository {

    override fun observeFilesInFolder(accountId: Long, chatId: Long): Flow<List<CloudFile>> =
        combine(
            fileDao.observeByFolder(accountId, chatId),
            folderDao.observeFolder(accountId, chatId),
            favoriteDao.observeStarredMessageIdsInFolder(accountId, chatId)
        ) { files, folder, starredIds ->
            val folderName = folder?.name.orEmpty()
            val starredSet = starredIds.toHashSet()
            files.map { it.toDomain(folderName = folderName, starredOverride = starredSet.contains(it.messageId)) }
        }

    override fun observeStarredFiles(accountId: Long): Flow<List<CloudFile>> =
        combine(
            favoriteDao.observeByAccount(accountId),
            fileDao.observeByAccount(accountId),
            folderDao.observeByAccount(accountId, includeArchived = true)
        ) { favorites, files, folders ->
            val fileByMsg = files.associateBy { it.chatId to it.messageId }
            val folderNames = folders.associate { it.chatId to it.name }
            favorites.map { fav ->
                fav.toDomain(
                    liveFile = fileByMsg[fav.chatId to fav.messageId],
                    folderName = folderNames[fav.chatId].orEmpty()
                )
            }
        }

    override fun observeStarredCount(accountId: Long): Flow<Int> =
        favoriteDao.observeCountByAccount(accountId)

    override fun searchGlobalFiles(query: String): Flow<List<CloudFile>> =
        combine(
            fileDao.searchGlobal(query.trim()),
            favoriteDao.observeAll()
        ) { files, favorites ->
            val favKeys = favorites.map { Triple(it.accountId, it.chatId, it.messageId) }.toHashSet()
            files.map { entity ->
                val isFav = favKeys.contains(Triple(entity.accountId, entity.chatId, entity.messageId))
                entity.toDomain(starredOverride = isFav)
            }
        }

    override suspend fun loadMoreHistory(
        accountId: Long,
        chatId: Long,
        limit: Int,
        resetCursor: Boolean
    ): Result<Int> =
        runCatching {
            val fromMsgId = if (resetCursor) {
                0L
            } else {
                tdLibManager.getHistoryCursor(accountId, chatId)
                    ?: fileDao.getOldestMessageId(accountId, chatId)
                    ?: 0L
            }
            val messages = tdLibManager.loadChatHistory(accountId, chatId, fromMsgId, limit)
            var addedFiles = 0
            var newestDate = 0L
            for (msg in messages) {
                newestDate = maxOf(newestDate, msg.dateMillis)
                val file = msg.file ?: continue
                tdLibManager.upsertMessageFile(accountId, chatId, msg.id, msg.dateMillis, file)
                addedFiles++
            }
            tdLibManager.recomputeFolderStats(accountId, chatId, newestDate)
            addedFiles
        }

    override suspend fun searchFolderRemote(accountId: Long, chatId: Long, query: String): Result<List<CloudFile>> =
        runCatching {
            val messages = tdLibManager.searchChatFiles(accountId, chatId, query)
            val results = mutableListOf<CloudFile>()
            for (msg in messages) {
                val file = msg.file ?: continue
                tdLibManager.upsertMessageFile(accountId, chatId, msg.id, msg.dateMillis, file)
                fileDao.getByMessage(accountId, chatId, msg.id)?.toDomain()?.let { results.add(it) }
            }
            results
        }

    override suspend fun toggleStar(file: CloudFile) {
        val currentlyFav = favoriteDao.isFavorite(file.accountId, file.chatId, file.messageId)
        val nextFav = !currentlyFav
        if (nextFav) {
            favoriteDao.upsert(
                FavoriteEntity(
                    accountId = file.accountId,
                    chatId = file.chatId,
                    messageId = file.messageId,
                    fileId = file.fileId,
                    name = file.name,
                    mime = file.mime,
                    category = file.category.name,
                    size = file.size,
                    date = file.date,
                    thumbnailFileId = file.thumbnailFileId,
                    thumbnailPath = file.thumbnailPath,
                    localPath = file.localPath
                )
            )
        } else {
            favoriteDao.delete(file.accountId, file.chatId, file.messageId)
        }
        fileDao.setStarredByMessage(file.accountId, file.chatId, file.messageId, nextFav)
    }

    override suspend fun deleteFiles(accountId: Long, chatId: Long, messageIds: List<Long>): Result<Unit> =
        runCatching {
            val realIds = messageIds.filter { it > 0L }
            if (realIds.isNotEmpty()) {
                tdLibManager.deleteMessages(accountId, chatId, realIds)
            }
            favoriteDao.deleteMessages(accountId, chatId, messageIds)
            fileDao.deleteMessages(accountId, chatId, messageIds)
            tdLibManager.recomputeFolderStats(accountId, chatId, 0L)
        }

    override suspend fun getLocalCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        var total = 0L
        val tdlibRoot = File(context.filesDir, "tdlib")
        if (tdlibRoot.exists()) {
            tdlibRoot.listFiles()?.forEach { accDir ->
                val filesDir = File(accDir, "files")
                if (filesDir.exists()) {
                    total += filesDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                }
            }
        }
        val imageCacheDir = File(context.cacheDir, "image_cache")
        if (imageCacheDir.exists()) {
            total += imageCacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
        val stagingDir = File(context.cacheDir, "staging")
        if (stagingDir.exists()) {
            total += stagingDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
        total
    }

    override suspend fun clearLocalCache(accountId: Long?, olderThanDays: Int): Long =
        withContext(Dispatchers.IO) {
            val cutoffMs = if (olderThanDays > 0) {
                System.currentTimeMillis() - olderThanDays * 24L * 60L * 60L * 1000L
            } else {
                Long.MAX_VALUE
            }
            var freedBytes = 0L
            val root = File(context.filesDir, "tdlib")
            if (root.exists()) {
                val targetDirs = if (accountId != null) {
                    listOf(File(root, "account_$accountId/files"))
                } else {
                    root.listFiles()?.map { File(it, "files") } ?: emptyList()
                }
                for (dir in targetDirs) {
                    if (!dir.exists()) continue
                    dir.walkTopDown().filter { it.isFile && it.lastModified() <= cutoffMs }.forEach { f ->
                        val len = f.length()
                        if (f.delete()) freedBytes += len
                    }
                }
            }
            if (accountId == null && olderThanDays == 0) {
                listOf(
                    File(context.cacheDir, "image_cache"),
                    File(context.cacheDir, "staging")
                ).forEach { dir ->
                    if (dir.exists()) {
                        dir.walkTopDown().filter { it.isFile }.forEach { f ->
                            val len = f.length()
                            if (f.delete()) freedBytes += len
                        }
                    }
                }
            }
            if (olderThanDays == 0) {
                fileDao.clearLocalFileReferences(accountId)
            }
            freedBytes
        }
}
