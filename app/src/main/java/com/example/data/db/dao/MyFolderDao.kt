package com.example.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.data.db.entity.MyFolderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MyFolderDao {
    @Query(
        "SELECT * FROM my_folders WHERE accountId = :accountId " +
            "ORDER BY pinned DESC, sortOrder ASC, createdAt DESC"
    )
    fun observeByAccount(accountId: Long): Flow<List<MyFolderEntity>>

    @Query("SELECT * FROM my_folders WHERE accountId = :accountId ORDER BY pinned DESC, sortOrder ASC, createdAt DESC")
    suspend fun getByAccount(accountId: Long): List<MyFolderEntity>

    @Query("SELECT * FROM my_folders WHERE accountId = :accountId AND chatId = :chatId LIMIT 1")
    suspend fun getOne(accountId: Long, chatId: Long): MyFolderEntity?

    @Query("SELECT MAX(sortOrder) FROM my_folders WHERE accountId = :accountId")
    suspend fun getMaxSortOrder(accountId: Long): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MyFolderEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: MyFolderEntity): Long

    @Query("UPDATE my_folders SET pinned = :pinned WHERE accountId = :accountId AND chatId = :chatId")
    suspend fun setPinned(accountId: Long, chatId: Long, pinned: Boolean)

    @Query("UPDATE my_folders SET sortOrder = :sortOrder WHERE accountId = :accountId AND chatId = :chatId")
    suspend fun updateSortOrder(accountId: Long, chatId: Long, sortOrder: Int)

    @Transaction
    suspend fun updateSortOrders(accountId: Long, orderedChatIds: List<Long>) {
        orderedChatIds.forEachIndexed { index, chatId ->
            updateSortOrder(accountId = accountId, chatId = chatId, sortOrder = index)
        }
    }

    @Query("DELETE FROM my_folders WHERE accountId = :accountId AND chatId = :chatId")
    suspend fun delete(accountId: Long, chatId: Long)

    @Query("DELETE FROM my_folders WHERE accountId = :accountId AND chatId IN (:chatIds)")
    suspend fun deleteMany(accountId: Long, chatIds: List<Long>)

    @Query("DELETE FROM my_folders WHERE accountId = :accountId")
    suspend fun deleteByAccount(accountId: Long)
}
