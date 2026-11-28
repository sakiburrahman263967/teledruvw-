package com.example.presentation.folder

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.data.prefs.UserPreferencesDataStore
import com.example.domain.model.CloudFile
import com.example.domain.model.FileCategory
import com.example.domain.model.FileSortOption
import com.example.domain.model.Folder
import com.example.domain.model.TransferItem
import com.example.domain.model.TransferState
import com.example.domain.repository.FileRepository
import com.example.domain.repository.FolderRepository
import com.example.domain.repository.TransferRepository
import com.example.presentation.navigation.FolderDetailRoute
import com.example.util.FileExportHelper
import com.example.util.NetworkMonitor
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

@HiltViewModel
class FolderDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val folderRepository: FolderRepository,
    private val fileRepository: FileRepository,
    private val transferRepository: TransferRepository,
    private val prefs: UserPreferencesDataStore,
    private val fileExportHelper: FileExportHelper,
    private val networkMonitor: NetworkMonitor
) : ViewModel() {

    private val route = savedStateHandle.toRoute<FolderDetailRoute>()
    val accountId: Long = route.accountId
    val chatId: Long = route.chatId

    val folder: StateFlow<Folder?> = folderRepository.observeFolder(accountId, chatId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val isGridMode: StateFlow<Boolean> = prefs.observeFolderGridMode(chatId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    private val _selectedCategory = MutableStateFlow(FileCategory.ALL)
    val selectedCategory: StateFlow<FileCategory> = _selectedCategory.asStateFlow()

    private val _sortOption = MutableStateFlow(FileSortOption.DATE_DESC)
    val sortOption: StateFlow<FileSortOption> = _sortOption.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedMessageIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedMessageIds: StateFlow<Set<Long>> = _selectedMessageIds.asStateFlow()

    private val _isLoadingMore = MutableStateFlow(false)
    val isLoadingMore: StateFlow<Boolean> = _isLoadingMore.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    val activeTransfersByFileId: StateFlow<Map<Int, TransferItem>> =
        transferRepository.observeTransfers()
            .combine(MutableStateFlow(accountId)) { transfers, accId ->
                transfers.filter {
                    it.accountId == accId &&
                        it.chatId == chatId &&
                        (it.state == TransferState.RUNNING ||
                            it.state == TransferState.QUEUED ||
                            it.state == TransferState.PAUSED)
                }.associateBy { if (it.fileId != 0) it.fileId else it.messageId.toInt() }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val categoryCounts: StateFlow<Map<FileCategory, Int>> = combine(
        fileRepository.observeFilesInFolder(accountId, chatId),
        _searchQuery
    ) { allFiles, query ->
        val matchingQuery = allFiles.filter { file ->
            query.isBlank() || file.name.contains(query.trim(), ignoreCase = true)
        }
        buildMap {
            put(FileCategory.ALL, matchingQuery.size)
            for (cat in FILTER_CATEGORIES) {
                if (cat != FileCategory.ALL) {
                    put(cat, matchingQuery.count { it.category == cat })
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val files: StateFlow<List<CloudFile>> = combine(
        fileRepository.observeFilesInFolder(accountId, chatId),
        _selectedCategory,
        _sortOption,
        _searchQuery
    ) { allFiles, category, sort, query ->
        val filtered = allFiles.filter { file ->
            val catMatch = category == FileCategory.ALL || file.category == category
            val queryMatch = query.isBlank() || file.name.contains(query.trim(), ignoreCase = true)
            catMatch && queryMatch
        }
        when (sort) {
            FileSortOption.DATE_DESC -> filtered.sortedByDescending { it.date }
            FileSortOption.DATE_ASC -> filtered.sortedBy { it.date }
            FileSortOption.NAME_ASC -> filtered.sortedBy { it.name.lowercase() }
            FileSortOption.NAME_DESC -> filtered.sortedByDescending { it.name.lowercase() }
            FileSortOption.SIZE_DESC -> filtered.sortedByDescending { it.size }
            FileSortOption.SIZE_ASC -> filtered.sortedBy { it.size }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        refreshHistory()
    }

    fun toggleGridMode() {
        viewModelScope.launch {
            prefs.setFolderGridMode(chatId, !isGridMode.value)
        }
    }

    fun selectCategory(category: FileCategory) {
        _selectedCategory.value = category
    }

    fun setSortOption(option: FileSortOption) {
        _sortOption.value = option
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
        if (query.trim().length >= 3) {
            viewModelScope.launch {
                fileRepository.searchFolderRemote(accountId, chatId, query.trim())
            }
        }
    }

    fun refreshHistory() {
        viewModelScope.launch {
            _isLoadingMore.value = true
            fileRepository.loadMoreHistory(accountId, chatId, limit = 50, resetCursor = true)
                .onFailure { _statusMessage.value = it.message ?: "Failed to sync folder history" }
            _isLoadingMore.value = false
        }
    }

    fun loadMoreHistory() {
        if (_isLoadingMore.value) return
        viewModelScope.launch {
            _isLoadingMore.value = true
            fileRepository.loadMoreHistory(accountId, chatId, limit = 50, resetCursor = false)
                .onFailure { _statusMessage.value = it.message ?: "Failed to load more messages" }
            _isLoadingMore.value = false
        }
    }

    fun uploadFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            transferRepository.enqueueUpload(accountId, chatId, uris)
            _statusMessage.value = "Queued ${uris.size} file(s) for upload"
        }
    }

    fun downloadFile(file: CloudFile) {
        viewModelScope.launch {
            transferRepository.enqueueDownload(file)
            val wifiOnly = prefs.preferences.first().wifiOnlyDownloads
            _statusMessage.value = if (wifiOnly && !networkMonitor.isOnWifiOrUnmetered()) {
                "Queued \"${file.name}\" — waiting for Wi-Fi (Settings > Wi-Fi Only is ON)"
            } else {
                "Downloading \"${file.name}\"..."
            }
        }
    }

    fun pauseTransfer(transferId: Long) {
        viewModelScope.launch {
            transferRepository.pauseTransfer(transferId)
        }
    }

    fun resumeTransfer(transferId: Long) {
        viewModelScope.launch {
            transferRepository.resumeTransfer(transferId)
        }
    }

    fun downloadAll() {
        viewModelScope.launch {
            transferRepository.enqueueDownloadAll(accountId, chatId)
            _statusMessage.value = "Queued all remote files in folder"
        }
    }

    fun toggleStar(file: CloudFile) {
        viewModelScope.launch {
            fileRepository.toggleStar(file)
        }
    }

    companion object {
        val FILTER_CATEGORIES = listOf(
            FileCategory.ALL,
            FileCategory.IMAGES,
            FileCategory.VIDEOS,
            FileCategory.AUDIO,
            FileCategory.DOCUMENTS,
            FileCategory.ARCHIVES
        )
    }

    fun deleteFile(file: CloudFile) {
        viewModelScope.launch {
            fileRepository.deleteFiles(accountId, chatId, listOf(file.messageId))
                .onSuccess { _statusMessage.value = "Deleted \"${file.name}\"" }
                .onFailure { _statusMessage.value = it.message ?: "Delete failed" }
        }
    }

    fun toggleSelection(messageId: Long) {
        val current = _selectedMessageIds.value
        _selectedMessageIds.value = if (current.contains(messageId)) {
            current - messageId
        } else {
            current + messageId
        }
    }

    fun clearSelection() {
        _selectedMessageIds.value = emptySet()
    }

    fun bulkDownloadSelected() {
        val selectedIds = _selectedMessageIds.value
        val targets = files.value.filter { selectedIds.contains(it.messageId) }
        viewModelScope.launch {
            targets.forEach { transferRepository.enqueueDownload(it) }
            clearSelection()
            _statusMessage.value = "Queued ${targets.size} file(s) for download"
        }
    }

    fun bulkDeleteSelected() {
        val selectedIds = _selectedMessageIds.value.toList()
        if (selectedIds.isEmpty()) return
        viewModelScope.launch {
            fileRepository.deleteFiles(accountId, chatId, selectedIds)
                .onSuccess {
                    clearSelection()
                    _statusMessage.value = "Deleted ${selectedIds.size} file(s)"
                }
                .onFailure { _statusMessage.value = it.message ?: "Bulk delete failed" }
        }
    }

    fun openExternal(file: CloudFile) {
        val path = file.localPath ?: return
        fileExportHelper.openWithExternalApp(path, file.mime)
            .onFailure { _statusMessage.value = "No external app found to open ${file.name}" }
    }

    fun shareFile(file: CloudFile) {
        val path = file.localPath ?: return
        fileExportHelper.shareFile(path, file.mime, file.name)
            .onFailure { _statusMessage.value = it.message ?: "Share failed" }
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

    fun clearStatusMessage() {
        _statusMessage.value = null
    }
}
