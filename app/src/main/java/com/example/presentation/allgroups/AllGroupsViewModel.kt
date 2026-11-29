package com.example.presentation.allgroups

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.domain.model.Account
import com.example.domain.model.Folder
import com.example.domain.model.FolderType
import com.example.domain.repository.AccountRepository
import com.example.domain.repository.FolderRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AllGroupsViewModel @Inject constructor(
    accountRepository: AccountRepository,
    private val folderRepository: FolderRepository
) : ViewModel() {

    val currentAccount: StateFlow<Account?> = accountRepository.observeCurrentAccount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _selectedChatIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedChatIds: StateFlow<Set<Long>> = _selectedChatIds.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    val groups: StateFlow<List<Folder>> = combine(
        currentAccount,
        _searchQuery
    ) { account, query ->
        Pair(account?.id ?: -1L, query)
    }.flatMapLatest { (accountId, query) ->
        if (accountId <= 0L) {
            flowOf(emptyList())
        } else {
            folderRepository.observeFolders(accountId, includeArchived = true).map { list ->
                val filtered = if (query.isBlank()) {
                    list
                } else {
                    val q = query.trim()
                    list.filter { it.name.contains(q, ignoreCase = true) }
                }
                filtered.sortedWith(
                    compareBy<Folder> { if (it.type == FolderType.SAVED_MESSAGES) 0 else 1 }
                        .thenByDescending { it.lastUpdated }
                        .thenBy { it.name.lowercase() }
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun refreshGroups() {
        val accId = currentAccount.value?.id ?: return
        viewModelScope.launch {
            _isRefreshing.value = true
            folderRepository.refreshFolders(accId)
            _isRefreshing.value = false
        }
    }

    fun toggleInMyFolders(folder: Folder) {
        viewModelScope.launch {
            if (folder.isInMyFolders) {
                folderRepository.removeFromMyFolders(folder.accountId, folder.chatId)
                _statusMessage.value = "Removed \"${folder.name}\" from My Folders"
            } else {
                folderRepository.addToMyFolders(
                    accountId = folder.accountId,
                    chatId = folder.chatId,
                    pinned = folder.type == FolderType.SAVED_MESSAGES
                )
                _statusMessage.value = "Added \"${folder.name}\" to My Folders"
            }
        }
    }

    fun toggleSelection(chatId: Long) {
        val current = _selectedChatIds.value
        _selectedChatIds.value = if (current.contains(chatId)) current - chatId else current + chatId
    }

    fun selectAllVisible() {
        _selectedChatIds.value = groups.value.map { it.chatId }.toSet()
    }

    fun clearSelection() {
        _selectedChatIds.value = emptySet()
    }

    fun addSelectedToMyFolders() {
        val accId = currentAccount.value?.id ?: return
        val selected = _selectedChatIds.value
        if (selected.isEmpty()) return
        viewModelScope.launch {
            folderRepository.addMultipleToMyFolders(accId, selected.toList())
            _selectedChatIds.value = emptySet()
            _statusMessage.value = "Added ${selected.size} group(s) to My Folders"
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }
}
