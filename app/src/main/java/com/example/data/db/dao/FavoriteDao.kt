package com.example.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.db.entity.FavoriteEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<FavoriteEntity>>

    @Query("SELECT * FROM favorites WHERE accountId = :accountId ORDER BY addedAt DESC, date DESC")
    fun observeByAccount(accountId: Long): Flow<List<FavoriteEntity>>

    @Query("SELECT COUNT(*) FROM favorites WHERE accountId = :accountId")
    fun observeCountByAccount(accountId: Long): Flow<Int>

    @Query("SELECT messageId FROM favorites WHERE accountId = :accountId AND chatId = :chatId")
    fun observeStarredMessageIdsInFolder(accountId: Long, chatId: Long): Flow<List<Long>>

    @Query("SELECT messageId FROM favorites WHERE accountId = :accountId")
    fun observeStarredMessageIdsForAccount(accountId: Long): Flow<List<Long>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE accountId = :accountId AND chatId = :chatId AND messageId = :messageId)")
    suspend fun isFavorite(accountId: Long, chatId: Long, messageId: Long): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE accountId = :accountId AND chatId = :chatId AND messageId = :messageId")
    suspend fun delete(accountId: Long, chatId: Long, messageId: Long)

    @Query("DELETE FROM favorites WHERE accountId = :accountId AND chatId = :chatId AND messageId IN (:messageIds)")
    suspend fun deleteMessages(accountId: Long, chatId: Long, messageIds: List<Long>)

    @Query("DELETE FROM favorites WHERE accountId = :accountId")
    suspend fun deleteByAccount(accountId: Long)
}
