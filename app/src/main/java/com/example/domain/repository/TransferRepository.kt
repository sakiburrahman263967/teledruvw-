package com.example.domain.repository

import android.net.Uri
import com.example.domain.model.CloudFile
import com.example.domain.model.TransferItem
import kotlinx.coroutines.flow.Flow

interface TransferRepository {
    fun observeTransfers(): Flow<List<TransferItem>>
    fun observeActiveCount(): Flow<Int>
    suspend fun enqueueUpload(accountId: Long, chatId: Long, uris: List<Uri>)
    suspend fun enqueueDownload(file: CloudFile)
    suspend fun enqueueDownloadAll(accountId: Long, chatId: Long)
    suspend fun pauseTransfer(transferId: Long)
    suspend fun resumeTransfer(transferId: Long)
    suspend fun pauseAllDownloads()
    suspend fun resumeAllDownloads()
    suspend fun reconcileDownloadsOnStartup(accountId: Long)
    suspend fun resumeNetworkPausedDownloads()
    suspend fun isDownloadActiveOrQueued(accountId: Long, fileId: Int): Boolean
    suspend fun cancelTransfer(transferId: Long)
    suspend fun retryTransfer(transferId: Long)
    suspend fun clearCompletedTransfers()
}
