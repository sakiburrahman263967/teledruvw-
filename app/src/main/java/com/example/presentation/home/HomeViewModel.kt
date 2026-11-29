package com.example.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.prefs.UserPreferencesDataStore
import com.example.domain.model.Account
import com.example.domain.model.CloudFile
import com.example.domain.model.Folder
import com.example.domain.model.FolderType
import com.example.domain.model.MyFoldersSortOption
import com.example.domain.model.StorageStats
import com.example.domain.model.TransferItem
import com.example.domain.model.TransferState
import com.example.domain.repository.AccountRepository
import com.example.domain.repository.FileRepository
import com.example.domain.repository.FolderRepository
import com.example.domain.repository.TransferRepository
import com.example.util.FileExportHelper
import com.example.util.NetworkMonitor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val folderRepository: FolderRepository,
    private val fileRepository: FileRepository,
    private val transferRepository: TransferRepository,
    private val prefs: UserPreferencesDataStore,
    private val fileExportHelper: FileExportHelper,
    networkMonitor: NetworkMonitor
) : ViewModel() {

    val accounts: StateFlow<List<Account>> = accountRepository.observeAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val currentAccount: StateFlow<Account?> = accountRepository.observeCurrentAccount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnline
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _showArchived = MutableStateFlow(false)
    val showArchived: StateFlow<Boolean> = _showArchived.asStateFlow()

    private val _sortOption = MutableStateFlow(MyFoldersSortOption.MANUAL)
    val sortOption: StateFlow<MyFoldersSortOption> = _sortOption.asStateFlow()

    private val _isReorderMode = MutableStateFlow(false)
    val isReorderMode: StateFlow<Boolean> = _isReorderMode.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _storageStats = MutableStateFlow<StorageStats?>(null)
    val storageStats: StateFlow<StorageStats?> = _storageStats.asStateFlow()

    private val _selectedFolderChatIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedFolderChatIds: StateFlow<Set<Long>> = _selectedFolderChatIds.asStateFlow()

    val folders: StateFlow<List<Folder>> = combine(
        currentAccount,
        _showArchived,
        _searchQuery,
        _sortOption
    ) { account, includeArchived, query, sort ->
        DataQueryParams(account?.id ?: -1L, includeArchived, query, sort)
    }.flatMapLatest { params ->
        if (params.accountId <= 0L) {
            flowOf(emptyList())
        } else {
            folderRepository.observeMyFolders(params.accountId, params.includeArchived).map { list ->
                val filtered = if (params.query.isBlank()) {
                    list
                } else {
                    val q = params.query.trim()
                    list.filter { it.name.contains(q, ignoreCase = true) }
                }
                when (params.sort) {
                    MyFoldersSortOption.MANUAL -> filtered.sortedWith(
                        compareByDescending<Folder> { it.isPinned }
                            .thenBy { it.sortOrder }
                            .thenByDescending { it.addedToMyFoldersAt }
                    )
                    MyFoldersSortOption.RECENT -> filtered.sortedWith(
                        compareByDescending<Folder> { it.isPinned }
                            .thenByDescending { it.lastUpdated }
                            .thenBy { it.name.lowercase() }
                    )
                    MyFoldersSortOption.NAME -> filtered.sortedWith(
                        compareByDescending<Folder> { it.isPinned }
                            .thenBy { it.name.lowercase() }
                    )
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val hasUserAddedFolders: StateFlow<Boolean> = currentAccount
        .flatMapLatest { account ->
            if (account == null || account.id <= 0L) {
                flowOf(false)
            } else {
                folderRepository.observeMyFolders(account.id, includeArchived = true).map { list ->
                    list.any { it.type != FolderType.SAVED_MESSAGES }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val showOlderFoldersBanner: StateFlow<Boolean> = combine(
        currentAccount,
        prefs.observeOlderFoldersBannerDismissed()
    ) { account, dismissed ->
        Pair(account?.id ?: -1L, dismissed)
    }.flatMapLatest { (accountId, dismissed) ->
        if (dismissed || accountId <= 0L) {
            flowOf(false)
        } else {
            folderRepository.observeFolders(accountId, includeArchived = true).map { all ->
                all.any { it.type != FolderType.SAVED_MESSAGES && !it.isInMyFolders }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val globalSearchFiles: StateFlow<List<CloudFile>> = _searchQuery
        .flatMapLatest { query ->
            if (query.trim().length < 2) flowOf(emptyList()) else fileRepository.searchGlobalFiles(query)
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

    fun dismissOlderFoldersBanner() {
        viewModelScope.launch {
            prefs.setOlderFoldersBannerDismissed(true)
        }
    }

    fun setSortOption(option: MyFoldersSortOption) {
        _sortOption.value = option
        if (option != MyFoldersSortOption.MANUAL) {
            _isReorderMode.value = false
        }
    }

    fun toggleReorderMode() {
        val next = !_isReorderMode.value
        _isReorderMode.value = next
        if (next) {
            _sortOption.value = MyFoldersSortOption.MANUAL
        }
    }

    fun moveFolderByDelta(chatId: Long, delta: Int) {
        val accId = currentAccount.value?.id ?: return
        val currentList = folders.value
        val index = currentList.indexOfFirst { it.chatId == chatId }
        if (index == -1) return
        val targetIndex = index + delta
        if (targetIndex !in currentList.indices) return

        val mutable = currentList.toMutableList()
        val moved = mutable.removeAt(index)
        mutable.add(targetIndex, moved)
        viewModelScope.launch {
            _sortOption.value = MyFoldersSortOption.MANUAL
            folderRepository.reorderMyFolders(accId, mutable.map { it.chatId })
        }
    }

    fun togglePinFolder(folder: Folder) {
        viewModelScope.launch {
            folderRepository.setMyFolderPinned(folder.accountId, folder.chatId, !folder.isPinned)
        }
    }

    fun toggleStarFile(file: CloudFile) {
        viewModelScope.launch { fileRepository.toggleStar(file) }
    }

    fun downloadSearchFile(file: CloudFile) {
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

    fun saveFileToDevice(file: CloudFile) {
        val path = file.localPath ?: return
        viewModelScope.launch {
            val treeUri = prefs.preferences.first().customDownloadTreeUri
            fileExportHelper.saveToDevice(path, file.name, file.mime, treeUri)
                .onSuccess { _statusMessage.value = "Saved \"${file.name}\" to Downloads" }
                .onFailure { _statusMessage.value = it.message ?: "Save failed" }
        }
    }

    fun shareSearchFile(file: CloudFile) {
        val path = file.localPath ?: return
        fileExportHelper.shareFile(path, file.mime, file.name)
            .onFailure { _statusMessage.value = it.message ?: "Share failed" }
    }

    fun openExternalFile(file: CloudFile) {
        val path = file.localPath ?: return
        fileExportHelper.openWithExternalApp(path, file.mime)
            .onFailure { _statusMessage.value = "No app found to open ${file.name}" }
    }

    fun deleteSearchFile(file: CloudFile) {
        viewModelScope.launch {
            fileRepository.deleteFiles(file.accountId, file.chatId, listOf(file.messageId))
                .onSuccess { _statusMessage.value = "Deleted \"${file.name}\"" }
                .onFailure { _statusMessage.value = it.message ?: "Delete failed" }
        }
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun toggleShowArchived() {
        _showArchived.value = !_showArchived.value
    }

    fun refreshFolders() {
        val accId = currentAccount.value?.id ?: return
        viewModelScope.launch {
            _isRefreshing.value = true
            folderRepository.refreshFolders(accId)
            _isRefreshing.value = false
        }
    }

    fun createFolder(name: String, asChannel: Boolean) {
        val accId = currentAccount.value?.id ?: return
        viewModelScope.launch {
            folderRepository.createFolder(accId, name, asChannel)
                .onSuccess { _statusMessage.value = "Created folder \"${it.name}\"" }
                .onFailure { _statusMessage.value = it.message ?: "Failed to create folder" }
        }
    }

    fun renameFolder(chatId: Long, newName: String) {
        val accId = currentAccount.value?.id ?: return
        viewModelScope.launch {
            folderRepository.renameFolder(accId, chatId, newName)
                .onFailure { _statusMessage.value = it.message ?: "Rename failed" }
        }
    }

    fun toggleArchiveFolder(folder: Folder) {
        viewModelScope.launch {
            folderRepository.setFolderArchived(folder.accountId, folder.chatId, !folder.archived)
        }
    }

    fun removeFromMyFolders(folder: Folder) {
        viewModelScope.launch {
            folderRepository.removeFromMyFolders(folder.accountId, folder.chatId)
            _statusMessage.value = "Removed \"${folder.name}\" from My Folders"
        }
    }

    fun toggleFolderSelection(chatId: Long) {
        val current = _selectedFolderChatIds.value
        _selectedFolderChatIds.value = if (current.contains(chatId)) {
            current - chatId
        } else {
            current + chatId
        }
    }

    fun selectAllVisibleFolders() {
        _selectedFolderChatIds.value = folders.value.map { it.chatId }.toSet()
    }

    fun clearFolderSelection() {
        _selectedFolderChatIds.value = emptySet()
    }

    fun archiveSelectedFolders() {
        val selectedIds = _selectedFolderChatIds.value
        val targets = folders.value.filter { selectedIds.contains(it.chatId) }
        if (targets.isEmpty()) return
        val shouldArchive = targets.any { !it.archived }
        viewModelScope.launch {
            targets.forEach { folder ->
                folderRepository.setFolderArchived(folder.accountId, folder.chatId, shouldArchive)
            }
            clearFolderSelection()
            _statusMessage.value = if (shouldArchive) {
                "Archived ${targets.size} folder(s)"
            } else {
                "Unarchived ${targets.size} folder(s)"
            }
        }
    }

    fun removeSelectedFromMyFolders() {
        val accId = currentAccount.value?.id ?: return
        val selectedIds = _selectedFolderChatIds.value
        if (selectedIds.isEmpty()) return
        viewModelScope.launch {
            folderRepository.removeMultipleFromMyFolders(accId, selectedIds.toList())
            clearFolderSelection()
            _statusMessage.value = "Removed ${selectedIds.size} folder(s) from My Folders"
        }
    }

    fun switchAccount(accountId: Long) {
        viewModelScope.launch {
            clearFolderSelection()
            _isReorderMode.value = false
            accountRepository.switchAccount(accountId)
        }
    }

    fun addNewAccount(onReadyForLogin: () -> Unit) {
        viewModelScope.launch {
            accountRepository.startNewAccountLogin()
            onReadyForLogin()
        }
    }

    fun removeAccount(accountId: Long, onLoggedOutToLogin: () -> Unit) {
        viewModelScope.launch {
            accountRepository.logoutAccount(accountId)
            if (accounts.value.size <= 1) {
                onLoggedOutToLogin()
            }
        }
    }

    fun loadStorageStats() {
        val accId = currentAccount.value?.id ?: return
        viewModelScope.launch {
            _storageStats.value = folderRepository.getStorageStats(accId)
        }
    }

    fun dismissStorageStats() {
        _storageStats.value = null
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    private data class DataQueryParams(
        val accountId: Long,
        val includeArchived: Boolean,
        val query: String,
        val sort: MyFoldersSortOption
    )
}
