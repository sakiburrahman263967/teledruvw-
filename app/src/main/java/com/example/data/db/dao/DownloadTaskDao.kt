package com.example.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.db.entity.DownloadTaskEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadTaskDao {
    @Query("SELECT * FROM download_tasks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT COUNT(*) FROM download_tasks WHERE state IN ('QUEUED', 'DOWNLOADING')")
    fun observeActiveCount(): Flow<Int>

    @Query("SELECT * FROM download_tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DownloadTaskEntity?

    @Query("SELECT * FROM download_tasks WHERE accountId = :accountId AND fileId = :fileId LIMIT 1")
    suspend fun findByFile(accountId: Long, fileId: Int): DownloadTaskEntity?

    @Query("SELECT * FROM download_tasks WHERE state = 'QUEUED' ORDER BY createdAt ASC")
    suspend fun getQueued(): List<DownloadTaskEntity>

    @Query("SELECT * FROM download_tasks WHERE accountId = :accountId AND state IN ('QUEUED', 'DOWNLOADING', 'PAUSED')")
    suspend fun getUnfinishedForAccount(accountId: Long): List<DownloadTaskEntity>

    @Query("SELECT * FROM download_tasks WHERE state = 'PAUSED' AND retryOnNetwork = 1")
    suspend fun getNetworkPausedForAutoRetry(): List<DownloadTaskEntity>

    @Query("SELECT * FROM download_tasks WHERE state IN ('QUEUED', 'DOWNLOADING')")
    suspend fun getAllActiveOrQueued(): List<DownloadTaskEntity>

    @Query("SELECT * FROM download_tasks WHERE state = 'PAUSED'")
    suspend fun getAllPaused(): List<DownloadTaskEntity>

    @Query("SELECT COUNT(*) FROM download_tasks WHERE state = 'DOWNLOADING'")
    suspend fun countDownloading(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: DownloadTaskEntity): Long

    @Query(
        "UPDATE download_tasks SET state = :state, downloadedOffset = :downloadedOffset, " +
            "totalSize = CASE WHEN :totalSize > 0 THEN :totalSize ELSE totalSize END, " +
            "speedBytesPerSec = :speed, localPath = COALESCE(:localPath, localPath), " +
            "error = :error, retryOnNetwork = :retryOnNetwork, updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun updateProgress(
        id: Long,
        state: String,
        downloadedOffset: Long,
        totalSize: Long,
        speed: Long,
        localPath: String?,
        error: String?,
        retryOnNetwork: Boolean,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE download_tasks SET state = :state, downloadedOffset = :downloadedOffset, " +
            "error = :error, retryOnNetwork = :retryOnNetwork, speedBytesPerSec = 0, updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun updatePausedOrState(
        id: Long,
        state: String,
        downloadedOffset: Long,
        error: String? = null,
        retryOnNetwork: Boolean = false,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE download_tasks SET state = :state, error = :error, retryOnNetwork = :retryOnNetwork, retryAttempt = :retryAttempt, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStateOnly(
        id: Long,
        state: String,
        error: String? = null,
        retryOnNetwork: Boolean = false,
        retryAttempt: Int = 0,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM download_tasks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM download_tasks WHERE state IN ('DONE', 'FAILED')")
    suspend fun clearCompleted()

    @Query("DELETE FROM download_tasks WHERE accountId = :accountId")
    suspend fun deleteByAccount(accountId: Long)
}
