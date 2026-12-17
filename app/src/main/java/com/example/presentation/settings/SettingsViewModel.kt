package com.example.presentation.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.prefs.UserPreferencesDataStore
import com.example.data.update.AppUpdateManager
import com.example.data.update.AppUpdateState
import com.example.data.worker.CacheCleanupWorker
import com.example.data.worker.TransferQueueManager
import com.example.data.worker.UpdateCheckWorker
import com.example.domain.model.Account
import com.example.domain.model.AppPreferences
import com.example.domain.model.StorageStats
import com.example.domain.model.ThemeMode
import com.example.domain.repository.AccountRepository
import com.example.domain.repository.FileRepository
import com.example.domain.repository.FolderRepository
import com.example.util.Formatters
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: UserPreferencesDataStore,
    private val accountRepository: AccountRepository,
    private val folderRepository: FolderRepository,
    private val fileRepository: FileRepository,
    private val transferQueueManager: TransferQueueManager,
    private val appUpdateManager: AppUpdateManager
) : ViewModel() {

    val updateState: StateFlow<AppUpdateState> = appUpdateManager.state

    val preferences: StateFlow<AppPreferences> = prefs.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppPreferences())

    val accounts: StateFlow<List<Account>> = accountRepository.observeAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val currentAccount: StateFlow<Account?> = accountRepository.observeCurrentAccount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _localCacheBytes = MutableStateFlow(0L)
    val localCacheBytes: StateFlow<Long> = _localCacheBytes.asStateFlow()

    private val _summaryStats = MutableStateFlow<StorageStats?>(null)
    val summaryStats: StateFlow<StorageStats?> = _summaryStats.asStateFlow()

    private val _showStorageStatsDialog = MutableStateFlow(false)
    val showStorageStatsDialog: StateFlow<Boolean> = _showStorageStatsDialog.asStateFlow()

    private val _isClearingCache = MutableStateFlow(false)
    val isClearingCache: StateFlow<Boolean> = _isClearingCache.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        refreshStorageMetrics()
        viewModelScope.launch {
            currentAccount.collectLatest { acc ->
                _localCacheBytes.value = fileRepository.getLocalCacheSizeBytes()
                if (acc != null) {
                    _summaryStats.value = folderRepository.getStorageStats(acc.id)
                } else {
                    _summaryStats.value = null
                }
            }
        }
    }

    fun refreshStorageMetrics() {
        viewModelScope.launch {
            _localCacheBytes.value = fileRepository.getLocalCacheSizeBytes()
            val accId = currentAccount.value?.id
            if (accId != null) {
                _summaryStats.value = folderRepository.getStorageStats(accId)
            }
        }
    }

    // --- Download & Data Settings ---

    fun setAutoDownloadEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setAutoDownloadEnabled(enabled) }
    }

    fun setAutoDownloadImages(enabled: Boolean) {
        viewModelScope.launch { prefs.setAutoDownloadImages(enabled) }
    }

    fun setAutoDownloadVideos(enabled: Boolean) {
        viewModelScope.launch { prefs.setAutoDownloadVideos(enabled) }
    }

    fun setAutoDownloadDocuments(enabled: Boolean) {
        viewModelScope.launch { prefs.setAutoDownloadDocuments(enabled) }
    }

    fun setWifiOnlyDownloads(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setWifiOnlyDownloads(enabled)
            transferQueueManager.refreshConstraintsForQueuedDownloads()
        }
    }

    fun setMaxConcurrentDownloads(count: Int) {
        viewModelScope.launch {
            prefs.setMaxConcurrentDownloads(count)
            transferQueueManager.scheduleQueueProcessing()
        }
    }

    fun setMaxConcurrentUploads(count: Int) {
        viewModelScope.launch {
            prefs.setMaxConcurrentUploads(count)
            transferQueueManager.scheduleQueueProcessing()
        }
    }

    // --- Appearance & Theme ---

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefs.setThemeMode(mode) }
    }

    fun setReduceMotionEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setReduceMotionEnabled(enabled) }
    }

    // --- Storage, Cache & Accounts ---

    fun setAutoCleanupDays(days: Int) {
        viewModelScope.launch {
            prefs.setAutoCleanupDays(days)
            CacheCleanupWorker.schedule(context, days > 0)
        }
    }

    fun setCustomDownloadFolder(uri: Uri?) {
        viewModelScope.launch {
            prefs.setCustomDownloadTreeUri(uri?.toString())
            _statusMessage.value = if (uri != null) {
                "Custom download folder updated"
            } else {
                "Reset download destination to app-specific storage"
            }
        }
    }

    fun clearAllCache() {
        if (_isClearingCache.value) return
        viewModelScope.launch {
            _isClearingCache.value = true
            try {
                val freed = fileRepository.clearLocalCache(accountId = null, olderThanDays = 0)
                _localCacheBytes.value = fileRepository.getLocalCacheSizeBytes()
                val accId = currentAccount.value?.id
                if (accId != null) {
                    _summaryStats.value = folderRepository.getStorageStats(accId)
                }
                _statusMessage.value = "Cleared ${Formatters.formatBytes(freed)} of local cache"
            } finally {
                _isClearingCache.value = false
            }
        }
    }

    fun openStorageStatsDialog() {
        viewModelScope.launch {
            val accId = currentAccount.value?.id
            if (accId != null) {
                _summaryStats.value = folderRepository.getStorageStats(accId)
                _showStorageStatsDialog.value = true
            } else {
                _statusMessage.value = "Sign in to view Telegram storage stats"
            }
        }
    }

    fun dismissStorageStatsDialog() {
        _showStorageStatsDialog.value = false
    }

    fun switchAccount(accountId: Long) {
        viewModelScope.launch { accountRepository.switchAccount(accountId) }
    }

    fun addAccount(onReadyForLogin: () -> Unit) {
        viewModelScope.launch {
            accountRepository.startNewAccountLogin()
            onReadyForLogin()
        }
    }

    fun logoutAccount(accountId: Long, onNavigateToLogin: () -> Unit) {
        viewModelScope.launch {
            val remaining = accounts.value.size
            accountRepository.logoutAccount(accountId)
            if (remaining <= 1) {
                onNavigateToLogin()
            } else {
                _statusMessage.value = "Logged out account"
            }
        }
    }

    // --- Security ---

    fun setBiometricLockEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setBiometricLockEnabled(enabled) }
    }

    // --- App Updates ---

    fun checkForUpdates() {
        viewModelScope.launch {
            appUpdateManager.checkForUpdates(manual = true, silent = false)
        }
    }

    fun openUpdateDialog() {
        appUpdateManager.showDialogOrCheck()
    }

    fun setAutoCheckUpdatesEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setAutoCheckUpdatesEnabled(enabled)
            UpdateCheckWorker.schedule(context, enabled)
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }
}
