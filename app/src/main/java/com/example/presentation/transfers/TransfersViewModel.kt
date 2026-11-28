package com.example.presentation.transfers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.prefs.UserPreferencesDataStore
import com.example.domain.model.TransferItem
import com.example.domain.model.TransferState
import com.example.domain.repository.TransferRepository
import com.example.util.FileExportHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class TransferTab(val label: String) {
    ACTIVE("Active"),
    QUEUED("Queued"),
    COMPLETED("Completed")
}

@HiltViewModel
class TransfersViewModel @Inject constructor(
    private val transferRepository: TransferRepository,
    private val prefs: UserPreferencesDataStore,
    private val fileExportHelper: FileExportHelper
) : ViewModel() {

    private val _selectedTab = MutableStateFlow(TransferTab.ACTIVE)
    val selectedTab: StateFlow<TransferTab> = _selectedTab.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    val allTransfers: StateFlow<List<TransferItem>> = transferRepository.observeTransfers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredTransfers: StateFlow<List<TransferItem>> = combine(
        allTransfers,
        _selectedTab,
        _searchQuery
    ) { items, tab, query ->
        val byTab = when (tab) {
            TransferTab.ACTIVE -> items.filter {
                it.state == TransferState.RUNNING || it.state == TransferState.PAUSED
            }
            TransferTab.QUEUED -> items.filter { it.state == TransferState.QUEUED }
            TransferTab.COMPLETED -> items.filter {
                it.state == TransferState.DONE || it.state == TransferState.FAILED
            }
        }
        if (query.isBlank()) byTab else byTab.filter { it.fileName.contains(query.trim(), ignoreCase = true) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun selectTab(tab: TransferTab) {
        _selectedTab.value = tab
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun pause(id: Long) {
        viewModelScope.launch { transferRepository.pauseTransfer(id) }
    }

    fun resume(id: Long) {
        viewModelScope.launch { transferRepository.resumeTransfer(id) }
    }

    fun pauseAll() {
        viewModelScope.launch {
            transferRepository.pauseAllDownloads()
            _statusMessage.value = "Paused active downloads (progress saved)"
        }
    }

    fun resumeAll() {
        viewModelScope.launch {
            transferRepository.resumeAllDownloads()
            _statusMessage.value = "Resumed paused downloads"
        }
    }

    fun cancel(id: Long) {
        viewModelScope.launch { transferRepository.cancelTransfer(id) }
    }

    fun retry(id: Long) {
        viewModelScope.launch { transferRepository.retryTransfer(id) }
    }

    fun clearCompleted() {
        viewModelScope.launch { transferRepository.clearCompletedTransfers() }
    }

    fun openFile(item: TransferItem) {
        val path = item.localPath ?: return
        fileExportHelper.openWithExternalApp(path, item.mime)
            .onFailure { _statusMessage.value = "No app available to open ${item.fileName}" }
    }

    fun saveToDevice(item: TransferItem) {
        val path = item.localPath ?: return
        viewModelScope.launch {
            val treeUri = prefs.preferences.first().customDownloadTreeUri
            fileExportHelper.saveToDevice(path, item.fileName, item.mime, treeUri)
                .onSuccess { _statusMessage.value = "Saved \"${item.fileName}\" to device" }
                .onFailure { _statusMessage.value = it.message ?: "Save failed" }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }
}
