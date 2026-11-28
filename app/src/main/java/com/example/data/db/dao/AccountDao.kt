package com.example.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.db.entity.AccountEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY current DESC, id ASC")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE current = 1 LIMIT 1")
    fun observeCurrent(): Flow<AccountEntity?>

    @Query("SELECT * FROM accounts WHERE current = 1 LIMIT 1")
    suspend fun getCurrent(): AccountEntity?

    @Query("SELECT * FROM accounts WHERE id = :accountId LIMIT 1")
    suspend fun getById(accountId: Long): AccountEntity?

    @Query("SELECT * FROM accounts ORDER BY id ASC")
    suspend fun getAll(): List<AccountEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(account: AccountEntity): Long

    @Update
    suspend fun update(account: AccountEntity)

    @Query("UPDATE accounts SET current = 0")
    suspend fun clearCurrentFlag()

    @Query("UPDATE accounts SET current = 1 WHERE id = :accountId")
    suspend fun markCurrent(accountId: Long)

    @Transaction
    suspend fun setCurrentAccount(accountId: Long) {
        clearCurrentFlag()
        markCurrent(accountId)
    }

    @Query("DELETE FROM accounts WHERE id = :accountId")
    suspend fun deleteById(accountId: Long)
}
