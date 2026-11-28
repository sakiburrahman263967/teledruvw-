package com.example.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.db.entity.FolderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FolderDao {
    @Query(
        "SELECT * FROM folders WHERE accountId = :accountId AND (:includeArchived = 1 OR archived = 0) " +
            "ORDER BY CASE WHEN type = 'SAVED_MESSAGES' THEN 0 ELSE 1 END, lastUpdated DESC, name ASC"
    )
    fun observeByAccount(accountId: Long, includeArchived: Boolean): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders WHERE accountId = :accountId AND chatId = :chatId LIMIT 1")
    fun observeFolder(accountId: Long, chatId: Long): Flow<FolderEntity?>

    @Query("SELECT * FROM folders WHERE accountId = :accountId AND chatId = :chatId LIMIT 1")
    suspend fun getFolder(accountId: Long, chatId: Long): FolderEntity?

    @Query("SELECT * FROM folders WHERE accountId = :accountId")
    suspend fun getAllForAccount(accountId: Long): List<FolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(folder: FolderEntity): Long

    @Query("UPDATE folders SET name = :newName WHERE accountId = :accountId AND chatId = :chatId")
    suspend fun updateTitle(accountId: Long, chatId: Long, newName: String)

    @Query("UPDATE folders SET unreadCount = :unreadCount WHERE accountId = :accountId AND chatId = :chatId")
    suspend fun updateUnreadCount(accountId: Long, chatId: Long, unreadCount: Int)

    @Query("UPDATE folders SET memberCount = :memberCount WHERE accountId = :accountId AND chatId = :chatId")
    suspend fun updateMemberCount(accountId: Long, chatId: Long, memberCount: Int)

    @Query("UPDATE folders SET archived = :archived WHERE accountId = :accountId AND chatId = :chatId")
    suspend fun setArchived(accountId: Long, chatId: Long, archived: Boolean)

    @Query(
        "UPDATE folders SET fileCount = :fileCount, totalBytes = :totalBytes, " +
            "latestThumbnailPath = COALESCE(:latestThumb, latestThumbnailPath), " +
            "latestFileMime = COALESCE(:latestMime, latestFileMime), " +
            "lastUpdated = MAX(lastUpdated, :lastUpdated) " +
            "WHERE accountId = :accountId AND chatId = :chatId"
    )
    suspend fun updateStats(
        accountId: Long,
        chatId: Long,
        fileCount: Int,
        totalBytes: Long,
        latestThumb: String?,
        latestMime: String?,
        lastUpdated: Long
    )

    @Query("DELETE FROM folders WHERE accountId = :accountId AND chatId = :chatId")
    suspend fun deleteFolder(accountId: Long, chatId: Long)

    @Query("DELETE FROM folders WHERE accountId = :accountId")
    suspend fun deleteByAccount(accountId: Long)
}
