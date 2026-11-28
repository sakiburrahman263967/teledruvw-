package com.example.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.db.entity.FileEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FileDao {
    @Query("SELECT * FROM files WHERE accountId = :accountId AND chatId = :chatId ORDER BY date DESC, messageId DESC")
    fun observeByFolder(accountId: Long, chatId: Long): Flow<List<FileEntity>>

    @Query("SELECT * FROM files WHERE isStarred = 1 ORDER BY date DESC")
    fun observeStarred(): Flow<List<FileEntity>>

    @Query("SELECT COUNT(*) FROM files WHERE isStarred = 1")
    fun observeStarredCount(): Flow<Int>

    @Query("SELECT * FROM files WHERE name LIKE '%' || :query || '%' ORDER BY date DESC LIMIT 200")
    fun searchGlobal(query: String): Flow<List<FileEntity>>

    @Query("SELECT * FROM files WHERE accountId = :accountId")
    fun observeByAccount(accountId: Long): Flow<List<FileEntity>>

    @Query("SELECT * FROM files WHERE accountId = :accountId AND chatId = :chatId ORDER BY date DESC, messageId DESC")
    suspend fun getAllInFolder(accountId: Long, chatId: Long): List<FileEntity>

    @Query("SELECT * FROM files WHERE accountId = :accountId AND chatId = :chatId AND messageId = :messageId LIMIT 1")
    suspend fun getByMessage(accountId: Long, chatId: Long, messageId: Long): FileEntity?

    @Query("SELECT * FROM files WHERE accountId = :accountId AND fileId = :fileId LIMIT 1")
    suspend fun getByFileId(accountId: Long, fileId: Int): FileEntity?

    @Query("SELECT MIN(messageId) FROM files WHERE accountId = :accountId AND chatId = :chatId AND messageId > 0")
    suspend fun getOldestMessageId(accountId: Long, chatId: Long): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(file: FileEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(files: List<FileEntity>)

    @Query("UPDATE files SET isStarred = :starred WHERE id = :id")
    suspend fun setStarred(id: Long, starred: Boolean)

    @Query("UPDATE files SET isStarred = :starred WHERE accountId = :accountId AND chatId = :chatId AND messageId = :messageId")
    suspend fun setStarredByMessage(accountId: Long, chatId: Long, messageId: Long, starred: Boolean)

    @Query("UPDATE files SET localPath = :localPath, state = :state WHERE accountId = :accountId AND fileId = :fileId")
    suspend fun updateFileDownloadState(accountId: Long, fileId: Int, localPath: String?, state: String)

    @Query("UPDATE files SET thumbnailPath = :thumbnailPath WHERE accountId = :accountId AND fileId = :fileId")
    suspend fun updateThumbnailPath(accountId: Long, fileId: Int, thumbnailPath: String)

    @Query("UPDATE files SET thumbnailPath = :thumbnailPath WHERE accountId = :accountId AND chatId = :chatId AND messageId = :messageId")
    suspend fun updateThumbnailPathByMessage(accountId: Long, chatId: Long, messageId: Long, thumbnailPath: String)

    @Query("UPDATE files SET localPath = NULL, state = 'REMOTE' WHERE (:accountId IS NULL OR accountId = :accountId)")
    suspend fun clearLocalFileReferences(accountId: Long?)

    @Query("DELETE FROM files WHERE accountId = :accountId AND chatId = :chatId AND messageId IN (:messageIds)")
    suspend fun deleteMessages(accountId: Long, chatId: Long, messageIds: List<Long>)

    @Query("DELETE FROM files WHERE accountId = :accountId AND chatId = :chatId")
    suspend fun deleteByFolder(accountId: Long, chatId: Long)

    @Query("DELETE FROM files WHERE accountId = :accountId")
    suspend fun deleteByAccount(accountId: Long)

    @Query("SELECT COUNT(*) FROM files WHERE accountId = :accountId AND chatId = :chatId")
    suspend fun countInFolder(accountId: Long, chatId: Long): Int

    @Query("SELECT COALESCE(SUM(size), 0) FROM files WHERE accountId = :accountId AND chatId = :chatId")
    suspend fun sumSizeInFolder(accountId: Long, chatId: Long): Long
}
