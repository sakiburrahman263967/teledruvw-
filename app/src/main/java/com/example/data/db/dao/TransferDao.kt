package com.example.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.db.entity.TransferEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TransferDao {
    @Query("SELECT * FROM transfers ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TransferEntity>>

    @Query("SELECT COUNT(*) FROM transfers WHERE state IN ('QUEUED', 'RUNNING')")
    fun observeActiveCount(): Flow<Int>

    @Query("SELECT * FROM transfers WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TransferEntity?

    @Query("SELECT * FROM transfers WHERE accountId = :accountId AND fileId = :fileId AND type = 'DOWN' AND state IN ('QUEUED', 'RUNNING', 'PAUSED') LIMIT 1")
    suspend fun findActiveDownload(accountId: Long, fileId: Int): TransferEntity?

    @Query("SELECT * FROM transfers WHERE state = 'QUEUED' ORDER BY createdAt ASC")
    suspend fun getQueued(): List<TransferEntity>

    @Query("SELECT COUNT(*) FROM transfers WHERE state = 'RUNNING' AND type = :type")
    suspend fun countRunningByType(type: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(transfer: TransferEntity): Long

    @Query(
        "UPDATE transfers SET state = :state, progress = :progress, bytesDone = :bytesDone, " +
            "bytesTotal = :bytesTotal, speedBytesPerSec = :speed, localPath = COALESCE(:localPath, localPath), " +
            "error = :error WHERE id = :id"
    )
    suspend fun updateProgress(
        id: Long,
        state: String,
        progress: Float,
        bytesDone: Long,
        bytesTotal: Long,
        speed: Long,
        localPath: String?,
        error: String?
    )

    @Query("UPDATE transfers SET fileId = :fileId, messageId = :messageId WHERE id = :id")
    suspend fun updateTdlibIds(id: Long, fileId: Int, messageId: Long)

    @Query("UPDATE transfers SET state = :state, error = :error WHERE id = :id")
    suspend fun updateState(id: Long, state: String, error: String? = null)

    @Query("DELETE FROM transfers WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM transfers WHERE state IN ('DONE', 'FAILED')")
    suspend fun clearCompleted()

    @Query("DELETE FROM transfers WHERE accountId = :accountId")
    suspend fun deleteByAccount(accountId: Long)
}
