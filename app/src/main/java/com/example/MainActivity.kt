package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.data.media.AudioPlaybackController
import com.example.data.prefs.UserPreferencesDataStore
import com.example.data.update.AppUpdateManager
import com.example.domain.model.AppPreferences
import com.example.domain.model.AuthState
import com.example.domain.repository.AccountRepository
import com.example.domain.repository.FileRepository
import com.example.domain.repository.TransferRepository
import com.example.presentation.navigation.TeledruvwNavHost
import com.example.presentation.ui.components.NeumorphicButton
import com.example.presentation.ui.components.NeumorphicCard
import com.example.presentation.ui.components.WaterBackground
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.presentation.ui.theme.TeledruvwTheme
import com.example.presentation.update.AppUpdateDialog
import com.example.util.BiometricHelper
import com.example.util.FileExportHelper
import com.example.util.NotificationHelper
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var accountRepository: AccountRepository
    @Inject lateinit var transferRepository: TransferRepository
    @Inject lateinit var fileRepository: FileRepository
    @Inject lateinit var prefs: UserPreferencesDataStore
    @Inject lateinit var audioPlaybackController: AudioPlaybackController
    @Inject lateinit var appUpdateManager: AppUpdateManager
    @Inject lateinit var fileExportHelper: FileExportHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        volumeControlStream = AudioManager.STREAM_MUSIC

        if (accountRepository.authState.value == AuthState.Initializing) {
            lifecycleScope.launch {
                accountRepository.initializeActiveAccountSession()
            }
        }

        val openUpdateFromNotification = intent?.getBooleanExtra(NotificationHelper.EXTRA_OPEN_UPDATE, false) == true
        if (openUpdateFromNotification) {
            intent?.removeExtra(NotificationHelper.EXTRA_OPEN_UPDATE)
            appUpdateManager.showDialogOrCheck()
        }

        val shortcutAction = intent?.action

        setContent {
            val appPrefs by prefs.preferences.collectAsStateWithLifecycle(initialValue = AppPreferences())
            val authState by accountRepository.authState.collectAsStateWithLifecycle()
            val currentAccount by accountRepository.observeCurrentAccount()
                .collectAsStateWithLifecycle(initialValue = null)
            val activeTransfers by transferRepository.observeActiveCount()
                .collectAsStateWithLifecycle(initialValue = 0)
            val starredCountFlow = remember(currentAccount?.id) {
                val accId = currentAccount?.id ?: 0L
                if (accId > 0L) fileRepository.observeStarredCount(accId) else flowOf(0)
            }
            val starredCount by starredCountFlow.collectAsStateWithLifecycle(initialValue = 0)

            var biometricUnlocked by rememberSaveable { mutableStateOf(false) }
            var biometricError by remember { mutableStateOf<String?>(null) }

            val notificationPermLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { }

            val updateState by appUpdateManager.state.collectAsStateWithLifecycle()
            val lifecycleOwner = LocalLifecycleOwner.current

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        appUpdateManager.onAppResumed()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val granted = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                if (!openUpdateFromNotification) {
                    appUpdateManager.checkForUpdatesIfDue()
                }
            }

            LaunchedEffect(appPrefs.biometricLockEnabled) {
                if (appPrefs.biometricLockEnabled && !biometricUnlocked) {
                    if (BiometricHelper.isBiometricAvailable(this@MainActivity)) {
                        BiometricHelper.authenticate(
                            activity = this@MainActivity,
                            onSuccess = { biometricUnlocked = true },
                            onError = { msg -> biometricError = msg }
                        )
                    } else {
                        biometricUnlocked = true
                    }
                }
            }

            TeledruvwTheme(
                themeMode = appPrefs.themeMode,
                reduceMotion = appPrefs.reduceMotionEnabled
            ) {
                if (appPrefs.biometricLockEnabled && !biometricUnlocked) {
                    WaterBackground {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            NeumorphicCard(contentPadding = PaddingValues(24.dp)) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Fingerprint,
                                        contentDescription = "Biometric Lock",
                                        tint = LocalNeumorphicColors.current.waterPrimary,
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Text(
                                        text = "Teledruvw Locked",
                                        style = MaterialTheme.typography.headlineSmall
                                    )
                                    biometricError?.let {
                                        Text(
                                            text = it,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    NeumorphicButton(
                                        onClick = {
                                            BiometricHelper.authenticate(
                                                activity = this@MainActivity,
                                                onSuccess = { biometricUnlocked = true },
                                                onError = { msg -> biometricError = msg }
                                            )
                                        }
                                    ) {
                                        Text("Unlock Vault", color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    TeledruvwNavHost(
                        authState = authState,
                        currentAccount = currentAccount,
                        activeTransferCount = activeTransfers,
                        starredCount = starredCount,
                        initialShortcutAction = shortcutAction,
                        audioPlaybackController = audioPlaybackController,
                        onDownloadAudio = { file ->
                            lifecycleScope.launch { transferRepository.enqueueDownload(file) }
                        },
                        onOpenExternalAudio = { file ->
                            val local = file.localPath?.takeIf { File(it).exists() }
                            if (local != null) {
                                fileExportHelper.openWithExternalApp(local, file.mime)
                                    .onFailure {
                                        Toast.makeText(
                                            this@MainActivity,
                                            "No external app found to open ${file.name}",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                            } else {
                                lifecycleScope.launch { transferRepository.enqueueDownload(file) }
                                Toast.makeText(
                                    this@MainActivity,
                                    "Downloading \"${file.name}\" to open with another app…",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    )

                    if (updateState.dialogVisible) {
                        AppUpdateDialog(
                            state = updateState,
                            onDownload = appUpdateManager::downloadUpdate,
                            onCancelDownload = appUpdateManager::cancelDownload,
                            onInstallApk = { path -> appUpdateManager.installApk(path) },
                            onOpenInstallSettings = {
                                appUpdateManager.openUnknownSourcesSettings().onFailure {
                                    Toast.makeText(
                                        this@MainActivity,
                                        "Unable to open install permission settings",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            onOpenGitHub = { url ->
                                appUpdateManager.openReleasePage(url).onFailure {
                                    Toast.makeText(
                                        this@MainActivity,
                                        getString(R.string.credits_link_open_error),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            onSkipVersion = appUpdateManager::skipVersion,
                            onDismiss = appUpdateManager::dismissDialog
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(NotificationHelper.EXTRA_OPEN_UPDATE, false)) {
            intent.removeExtra(NotificationHelper.EXTRA_OPEN_UPDATE)
            appUpdateManager.showDialogOrCheck()
        }
    }
}
