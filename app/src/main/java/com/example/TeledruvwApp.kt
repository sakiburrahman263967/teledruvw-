package com.example

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import com.example.data.prefs.UserPreferencesDataStore
import com.example.data.worker.CacheCleanupWorker
import com.example.data.worker.UpdateCheckWorker
import com.example.domain.model.AuthState
import com.example.domain.repository.AccountRepository
import com.example.domain.repository.TransferRepository
import com.example.util.NetworkMonitor
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class TeledruvwApp : Application(), Configuration.Provider, ImageLoaderFactory {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var prefs: UserPreferencesDataStore
    @Inject lateinit var accountRepository: AccountRepository
    @Inject lateinit var transferRepository: TransferRepository
    @Inject lateinit var networkMonitor: NetworkMonitor

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()

        appScope.launch {
            accountRepository.initializeActiveAccountSession()
        }

        appScope.launch {
            accountRepository.authState
                .collectLatest { state ->
                    if (state is AuthState.Ready) {
                        transferRepository.reconcileDownloadsOnStartup(state.accountId)
                    }
                }
        }

        appScope.launch {
            networkMonitor.isOnline
                .distinctUntilChanged()
                .collectLatest { online ->
                    if (online) {
                        transferRepository.resumeNetworkPausedDownloads()
                    }
                }
        }

        appScope.launch {
            val currentPrefs = prefs.preferences.first()
            CacheCleanupWorker.schedule(this@TeledruvwApp, currentPrefs.autoCleanupDays > 0)
            UpdateCheckWorker.schedule(this@TeledruvwApp, currentPrefs.autoCheckUpdatesEnabled)
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(VideoFrameDecoder.Factory())
            }
            .crossfade(true)
            .build()
    }
}
