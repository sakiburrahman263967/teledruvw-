package com.example.presentation.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.data.update.AppUpdateStatus
import com.example.domain.model.ThemeMode
import com.example.presentation.ui.components.AccountSwitcherSheet
import com.example.presentation.ui.components.NeumorphicButton
import com.example.presentation.ui.components.NeumorphicCard
import com.example.presentation.ui.components.NeumorphicChip
import com.example.presentation.ui.components.WaterBackground
import com.example.presentation.ui.components.neumorphicPressed
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.presentation.ui.theme.TeledruvwPalette
import com.example.util.Formatters
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    onNavigateToLogin: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val neu = LocalNeumorphicColors.current
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val currentAccount by viewModel.currentAccount.collectAsStateWithLifecycle()
    val localCacheBytes by viewModel.localCacheBytes.collectAsStateWithLifecycle()
    val summaryStats by viewModel.summaryStats.collectAsStateWithLifecycle()
    val showStorageStatsDialog by viewModel.showStorageStatsDialog.collectAsStateWithLifecycle()
    val isClearingCache by viewModel.isClearingCache.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()

    var showAccountsSheet by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showLogoutConfirm by remember { mutableStateOf(false) }
    var lastUpToDateToken by remember { mutableLongStateOf(updateState.upToDateNoticeToken) }

    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val upToDateMessage = stringResource(R.string.update_settings_up_to_date)

    LaunchedEffect(statusMessage) {
        statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatusMessage()
        }
    }

    LaunchedEffect(updateState.upToDateNoticeToken) {
        if (updateState.upToDateNoticeToken > 0L && updateState.upToDateNoticeToken != lastUpToDateToken) {
            lastUpToDateToken = updateState.upToDateNoticeToken
            snackbarHostState.showSnackbar("$upToDateMessage (v${updateState.currentVersion})")
        }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshStorageMetrics()
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.setCustomDownloadFolder(uri)
        }
    }

    WaterBackground {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.headlineMedium
                    )

                    // 1. DOWNLOAD & DATA SETTINGS
                    SettingsSectionHeader(
                        icon = Icons.Filled.CloudDownload,
                        title = "Download & Data"
                    )
                    NeumorphicCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            SettingsToggleRow(
                                icon = Icons.Filled.Download,
                                title = "Auto-Download",
                                subtitle = "Automatically fetch incoming files from folders",
                                checked = prefs.autoDownloadEnabled,
                                onCheckedChange = viewModel::setAutoDownloadEnabled,
                                switchTestTag = "auto_download_switch"
                            )

                            AnimatedVisibility(
                                visible = prefs.autoDownloadEnabled,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut()
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Auto-download file types",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        SettingsFilterToggleChip(
                                            label = "Images",
                                            icon = Icons.Filled.Image,
                                            selected = prefs.autoDownloadImages,
                                            onClick = { viewModel.setAutoDownloadImages(!prefs.autoDownloadImages) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("auto_download_images_chip")
                                        )
                                        SettingsFilterToggleChip(
                                            label = "Videos",
                                            icon = Icons.Filled.VideoFile,
                                            selected = prefs.autoDownloadVideos,
                                            onClick = { viewModel.setAutoDownloadVideos(!prefs.autoDownloadVideos) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("auto_download_videos_chip")
                                        )
                                        SettingsFilterToggleChip(
                                            label = "Docs",
                                            icon = Icons.Filled.Description,
                                            selected = prefs.autoDownloadDocuments,
                                            onClick = { viewModel.setAutoDownloadDocuments(!prefs.autoDownloadDocuments) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("auto_download_documents_chip")
                                        )
                                    }
                                }
                            }

                            SettingsDivider()

                            SettingsToggleRow(
                                icon = Icons.Filled.Wifi,
                                title = "Wi-Fi Only",
                                subtitle = "If enabled, files won't download on mobile data",
                                checked = prefs.wifiOnlyDownloads,
                                onCheckedChange = viewModel::setWifiOnlyDownloads,
                                switchTestTag = "wifi_only_switch"
                            )

                            SettingsDivider()

                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Parallel Downloads",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(neu.waterPrimary.copy(alpha = 0.14f))
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = "${prefs.maxConcurrentDownloads} / 5",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = neu.waterPrimary
                                        )
                                    }
                                }
                                Slider(
                                    value = prefs.maxConcurrentDownloads.toFloat(),
                                    onValueChange = { viewModel.setMaxConcurrentDownloads(it.roundToInt()) },
                                    valueRange = 1f..5f,
                                    steps = 3,
                                    colors = SliderDefaults.colors(
                                        thumbColor = neu.waterPrimary,
                                        activeTrackColor = neu.waterPrimary
                                    ),
                                    modifier = Modifier.testTag("parallel_downloads_slider")
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Parallel Uploads",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "${prefs.maxConcurrentUploads} / 5",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = neu.waterPrimary
                                    )
                                }
                                Slider(
                                    value = prefs.maxConcurrentUploads.toFloat(),
                                    onValueChange = { viewModel.setMaxConcurrentUploads(it.roundToInt()) },
                                    valueRange = 1f..5f,
                                    steps = 3,
                                    colors = SliderDefaults.colors(
                                        thumbColor = neu.waterPrimary,
                                        activeTrackColor = neu.waterPrimary
                                    ),
                                    modifier = Modifier.testTag("parallel_uploads_slider")
                                )
                            }

                            // Network Merge Hint
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .neumorphicPressed(cornerRadius = 14.dp)
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Speed,
                                    contentDescription = null,
                                    tint = neu.waterPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = stringResource(R.string.settings_net_merge_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // 2. APPEARANCE & THEME
                    SettingsSectionHeader(
                        icon = Icons.Filled.Palette,
                        title = "Appearance & Theme"
                    )
                    NeumorphicCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Theme", style = MaterialTheme.typography.titleSmall)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ThemeMode.entries.forEach { mode ->
                                        NeumorphicChip(
                                            label = mode.label,
                                            selected = prefs.themeMode == mode,
                                            onClick = { viewModel.setThemeMode(mode) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("theme_chip_${mode.name}")
                                        )
                                    }
                                }
                            }

                            SettingsDivider()

                            SettingsToggleRow(
                                icon = Icons.Filled.Animation,
                                title = "Reduce Motion",
                                subtitle = "Turns off animated water waves for battery saving",
                                checked = prefs.reduceMotionEnabled,
                                onCheckedChange = viewModel::setReduceMotionEnabled,
                                switchTestTag = "reduce_motion_switch"
                            )
                        }
                    }

                    // 3. STORAGE & CACHE
                    SettingsSectionHeader(
                        icon = Icons.Filled.Storage,
                        title = "Storage & Cache"
                    )
                    NeumorphicCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            // Manage Accounts inline summary + actions
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(neu.waterPrimary.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Person,
                                        contentDescription = null,
                                        tint = neu.waterPrimary
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = currentAccount?.name?.ifBlank { "Telegram Account" } ?: "No Active Account",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    val accountDetail = when {
                                        currentAccount == null -> "Sign in to sync your cloud folders"
                                        !currentAccount?.username.isNullOrBlank() ->
                                            "${currentAccount?.phone} • @${currentAccount?.username}"
                                        else -> currentAccount?.phone.orEmpty()
                                    }
                                    Text(
                                        text = accountDetail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (accounts.size > 1) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(neu.waterPrimary.copy(alpha = 0.14f))
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = "${accounts.size} accounts",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = neu.waterPrimary
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { showAccountsSheet = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("manage_accounts_button")
                                ) {
                                    Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Manage")
                                }
                                OutlinedButton(
                                    onClick = { viewModel.addAccount(onNavigateToLogin) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_add_account_button")
                                ) {
                                    Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Add")
                                }
                                if (currentAccount != null) {
                                    OutlinedButton(
                                        onClick = { showLogoutConfirm = true },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("settings_logout_button")
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.Logout,
                                            contentDescription = null,
                                            tint = TeledruvwPalette.ErrorCoral,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("Logout", color = TeledruvwPalette.ErrorCoral)
                                    }
                                }
                            }

                            SettingsDivider()

                            // Storage Stats inline + button
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PieChart,
                                        contentDescription = null,
                                        tint = neu.waterPrimary
                                    )
                                    Column {
                                        Text("Telegram Storage Stats", style = MaterialTheme.typography.titleSmall)
                                        val statsText = summaryStats?.let {
                                            "Total space used: ${Formatters.formatBytes(it.totalBytes)} (${it.totalFiles} files)"
                                        } ?: "No Telegram files indexed yet"
                                        Text(
                                            text = statsText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.testTag("storage_stats_summary")
                                        )
                                    }
                                }
                                TextButton(
                                    onClick = viewModel::openStorageStatsDialog,
                                    modifier = Modifier.testTag("storage_stats_button")
                                ) {
                                    Text("Breakdown")
                                }
                            }

                            SettingsDivider()

                            // Clear Cache row with live size + Clear Cache button
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CleaningServices,
                                        contentDescription = null,
                                        tint = TeledruvwPalette.WarningAmber
                                    )
                                    Column {
                                        Text("Local Cache", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = "Current cache size: ${Formatters.formatBytes(localCacheBytes)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.testTag("cache_size_text")
                                        )
                                    }
                                }
                                NeumorphicButton(
                                    onClick = viewModel::clearAllCache,
                                    enabled = !isClearingCache,
                                    modifier = Modifier.testTag("clear_cache_button")
                                ) {
                                    Text(
                                        text = if (isClearingCache) "Clearing..." else "Clear Cache",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White
                                    )
                                }
                            }

                            SettingsDivider()

                            // Export folder & Auto-cleanup
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.FolderOpen,
                                        contentDescription = null,
                                        tint = neu.waterPrimary
                                    )
                                    Column {
                                        Text("Export Destination", style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            text = if (prefs.customDownloadTreeUri != null) "Custom SAF folder selected"
                                            else "Default (MediaStore Downloads)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                TextButton(onClick = { folderPicker.launch(null) }) {
                                    Text("Choose")
                                }
                                if (prefs.customDownloadTreeUri != null) {
                                    TextButton(onClick = { viewModel.setCustomDownloadFolder(null) }) {
                                        Text("Reset")
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Auto-cleanup cached downloads",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(0 to "Off", 7 to "7d", 14 to "14d", 30 to "30d").forEach { (days, label) ->
                                        NeumorphicChip(
                                            label = label,
                                            selected = prefs.autoCleanupDays == days,
                                            onClick = { viewModel.setAutoCleanupDays(days) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 4. SECURITY
                    SettingsSectionHeader(
                        icon = Icons.Filled.Security,
                        title = "Security"
                    )
                    NeumorphicCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        SettingsToggleRow(
                            icon = Icons.Filled.Fingerprint,
                            title = "Biometric App Lock",
                            subtitle = "Ask for fingerprint or face unlock when opening the app",
                            checked = prefs.biometricLockEnabled,
                            onCheckedChange = viewModel::setBiometricLockEnabled,
                            switchTestTag = "biometric_lock_switch"
                        )
                    }

                    // 4.5. DRIVE & BACKUP (Linux FUSE helper + Backup preferences)
                    DriveBackupSection(
                        onShowMessage = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                    )

                    // 5. ABOUT
                    SettingsSectionHeader(
                        icon = Icons.Filled.Info,
                        title = "About"
                    )
                    NeumorphicCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = stringResource(R.string.app_name),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                    Text(
                                        text = "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = neu.waterPrimary,
                                        modifier = Modifier.testTag("about_app_version")
                                    )
                                }
                                TextButton(
                                    onClick = { showAboutDialog = true },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Details")
                                }
                            }

                            SettingsDivider()

                            val uStatus = updateState.status
                            val isChecking = uStatus is AppUpdateStatus.Checking
                            val hasUpdate = uStatus is AppUpdateStatus.Available ||
                                uStatus is AppUpdateStatus.ReadyToInstall ||
                                uStatus is AppUpdateStatus.Downloading ||
                                updateState.latestInfo != null
                            val updateSubtitle = when (uStatus) {
                                is AppUpdateStatus.Checking -> stringResource(R.string.update_settings_checking)
                                is AppUpdateStatus.Available -> "${uStatus.info.tagName} available on GitHub"
                                is AppUpdateStatus.Downloading -> "Downloading ${uStatus.info.tagName} (${(uStatus.progress * 100).toInt()}%)"
                                is AppUpdateStatus.ReadyToInstall -> "${uStatus.info.tagName} downloaded · Tap to install"
                                is AppUpdateStatus.UpToDate -> stringResource(R.string.update_settings_up_to_date)
                                is AppUpdateStatus.Error -> uStatus.message
                                AppUpdateStatus.Idle -> "Check GitHub Releases for new versions"
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(neu.waterPrimary.copy(alpha = 0.13f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.SystemUpdateAlt,
                                            contentDescription = null,
                                            tint = if (hasUpdate) TeledruvwPalette.SuccessTeal else neu.waterPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = stringResource(R.string.update_settings_title),
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = updateSubtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = when {
                                                hasUpdate -> TeledruvwPalette.SuccessTeal
                                                uStatus is AppUpdateStatus.Error -> TeledruvwPalette.ErrorCoral
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.testTag("settings_update_status")
                                        )
                                    }
                                }

                                NeumorphicButton(
                                    onClick = {
                                        if (hasUpdate) viewModel.openUpdateDialog() else viewModel.checkForUpdates()
                                    },
                                    enabled = !isChecking,
                                    modifier = Modifier.testTag("check_updates_button")
                                ) {
                                    if (isChecking) {
                                        CircularProgressIndicator(
                                            color = neu.waterPrimary,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    } else {
                                        Text(
                                            text = stringResource(
                                                if (hasUpdate) R.string.update_settings_update else R.string.update_settings_check
                                            ),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = Color.White
                                        )
                                    }
                                }
                            }

                            SettingsDivider()

                            SettingsToggleRow(
                                icon = Icons.Filled.NotificationsActive,
                                title = stringResource(R.string.update_settings_auto_title),
                                subtitle = stringResource(R.string.update_settings_auto_subtitle),
                                checked = prefs.autoCheckUpdatesEnabled,
                                onCheckedChange = viewModel::setAutoCheckUpdatesEnabled,
                                switchTestTag = "auto_check_updates_switch"
                            )

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .neumorphicPressed(cornerRadius = 12.dp)
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_about_disclaimer),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("about_disclaimer_text")
                                )
                            }
                        }
                    }

                    AboutCreditsCard(
                        onShowMessage = { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                    )

                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }

    if (showAccountsSheet) {
        AccountSwitcherSheet(
            accounts = accounts,
            onSelectAccount = {
                viewModel.switchAccount(it)
                showAccountsSheet = false
            },
            onAddAccount = {
                showAccountsSheet = false
                viewModel.addAccount(onNavigateToLogin)
            },
            onRemoveAccount = { id ->
                viewModel.logoutAccount(id, onNavigateToLogin)
            },
            onDismiss = { showAccountsSheet = false }
        )
    }

    if (showLogoutConfirm && currentAccount != null) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            containerColor = neu.base,
            title = { Text("Log out of ${currentAccount?.name?.ifBlank { "account" }}?") },
            text = {
                Text("This will close the TDLib session and delete local cached files and database records for this account. Your files on Telegram remain safe.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val accId = currentAccount?.id
                        showLogoutConfirm = false
                        if (accId != null) {
                            viewModel.logoutAccount(accId, onNavigateToLogin)
                        }
                    }
                ) {
                    Text("Log Out", color = TeledruvwPalette.ErrorCoral)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showStorageStatsDialog) {
        summaryStats?.let { stats ->
            StorageStatsDialog(stats = stats, onDismiss = viewModel::dismissStorageStatsDialog)
        }
    }

    if (showAboutDialog) {
        AboutDialog(onDismiss = { showAboutDialog = false })
    }
}
