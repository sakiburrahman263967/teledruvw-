package com.example.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.db.entity.ContactEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ContactDao {
    @Query(
        "SELECT * FROM contacts WHERE accountId = :accountId " +
            "ORDER BY isFavorite DESC, name COLLATE NOCASE ASC"
    )
    fun observeByAccount(accountId: Long): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE accountId = :accountId ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAllByAccount(accountId: Long): List<ContactEntity>

    @Query("SELECT * FROM contacts WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ContactEntity?

    @Query("SELECT COUNT(*) FROM contacts WHERE accountId = :accountId")
    fun observeCountByAccount(accountId: Long): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(contact: ContactEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(contacts: List<ContactEntity>)

    @Update
    suspend fun update(contact: ContactEntity)

    @Query("UPDATE contacts SET isFavorite = :isFavorite, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setFavorite(id: Long, isFavorite: Boolean, updatedAt: Long)

    @Query("DELETE FROM contacts WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM contacts WHERE accountId = :accountId")
    suspend fun deleteByAccount(accountId: Long)
}
