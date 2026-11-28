package com.example.presentation.favorites

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.prefs.UserPreferencesDataStore
import com.example.domain.model.CloudFile
import com.example.domain.model.TransferItem
import com.example.domain.model.TransferState
import com.example.domain.repository.AccountRepository
import com.example.domain.repository.FileRepository
import com.example.domain.repository.TransferRepository
import com.example.util.FileExportHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class FavoritesViewModel @Inject constructor(
    accountRepository: AccountRepository,
    private val fileRepository: FileRepository,
    private val transferRepository: TransferRepository,
    private val prefs: UserPreferencesDataStore,
    private val fileExportHelper: FileExportHelper
) : ViewModel() {

    val starredFiles: StateFlow<List<CloudFile>> = accountRepository.observeCurrentAccount()
        .flatMapLatest { acc ->
            val accountId = acc?.id ?: 0L
            if (accountId > 0L) fileRepository.observeStarredFiles(accountId) else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeTransfersByFileId: StateFlow<Map<Int, TransferItem>> =
        transferRepository.observeTransfers()
            .map { transfers ->
                transfers.filter {
                    it.state == TransferState.RUNNING ||
                        it.state == TransferState.QUEUED ||
                        it.state == TransferState.PAUSED
                }.associateBy { if (it.fileId != 0) it.fileId else it.messageId.toInt() }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun toggleStar(file: CloudFile) {
        viewModelScope.launch {
            fileRepository.toggleStar(file)
        }
    }

    fun downloadFile(file: CloudFile) {
        viewModelScope.launch {
            transferRepository.enqueueDownload(file)
            _statusMessage.value = "Queued \"${file.name}\" for download"
        }
    }

    fun pauseTransfer(transferId: Long) {
        viewModelScope.launch { transferRepository.pauseTransfer(transferId) }
    }

    fun resumeTransfer(transferId: Long) {
        viewModelScope.launch { transferRepository.resumeTransfer(transferId) }
    }

    fun openExternal(file: CloudFile) {
        val path = file.localPath ?: return
        fileExportHelper.openWithExternalApp(path, file.mime)
            .onFailure { _statusMessage.value = "No external app found for ${file.name}" }
    }

    fun shareFile(file: CloudFile) {
        val path = file.localPath ?: return
        fileExportHelper.shareFile(path, file.mime, file.name)
    }

    fun saveToDevice(file: CloudFile) {
        val path = file.localPath ?: return
        viewModelScope.launch {
            val treeUri = prefs.preferences.first().customDownloadTreeUri
            fileExportHelper.saveToDevice(path, file.name, file.mime, treeUri)
                .onSuccess { _statusMessage.value = "Saved \"${file.name}\" to Downloads" }
                .onFailure { _statusMessage.value = it.message ?: "Save failed" }
        }
    }

    fun deleteFile(file: CloudFile) {
        viewModelScope.launch {
            fileRepository.deleteFiles(file.accountId, file.chatId, listOf(file.messageId))
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }
}
