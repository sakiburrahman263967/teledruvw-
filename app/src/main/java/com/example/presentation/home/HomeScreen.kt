package com.example.presentation.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.CloudFile
import com.example.domain.model.FileCategory
import com.example.domain.model.FileTransferState
import com.example.domain.model.Folder
import com.example.domain.model.MyFoldersSortOption
import com.example.presentation.settings.StorageStatsDialog
import com.example.presentation.ui.components.AccountSwitcherSheet
import com.example.presentation.ui.components.CreateFolderDialog
import com.example.presentation.ui.components.FileContextSheet
import com.example.presentation.ui.components.FileListItemCard
import com.example.presentation.ui.components.FolderActionsSheet
import com.example.presentation.ui.components.FolderCard
import com.example.presentation.ui.components.NeumorphicButton
import com.example.presentation.ui.components.NeumorphicCard
import com.example.presentation.ui.components.NeumorphicChip
import com.example.presentation.ui.components.NeumorphicIconButton
import com.example.presentation.ui.components.NeumorphicTextField
import com.example.presentation.ui.components.WaterBackground
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.presentation.ui.theme.TeledruvwPalette

@Composable
fun HomeScreen(
    openCreateDialogImmediately: Boolean = false,
    onOpenFolder: (accountId: Long, chatId: Long) -> Unit,
    onOpenAllGroups: () -> Unit,
    onOpenMediaViewer: (accountId: Long, chatId: Long, messageId: Long) -> Unit,
    onPlayAudio: (CloudFile, List<CloudFile>) -> Unit = { _, _ -> },
    onNavigateToLogin: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val neu = LocalNeumorphicColors.current
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val hasUserAddedFolders by viewModel.hasUserAddedFolders.collectAsStateWithLifecycle()
    val showOlderFoldersBanner by viewModel.showOlderFoldersBanner.collectAsStateWithLifecycle()
    val globalFiles by viewModel.globalSearchFiles.collectAsStateWithLifecycle()
    val activeTransfers by viewModel.activeTransfersByFileId.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val currentAccount by viewModel.currentAccount.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val showArchived by viewModel.showArchived.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val isReorderMode by viewModel.isReorderMode.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
    val selectedFolderIds by viewModel.selectedFolderChatIds.collectAsStateWithLifecycle()

    var showCreateFolder by remember(openCreateDialogImmediately) {
        mutableStateOf(openCreateDialogImmediately)
    }
    var showAccountSwitcher by remember { mutableStateOf(false) }
    var actionTargetFolder by remember { mutableStateOf<Folder?>(null) }
    var contextFile by remember { mutableStateOf<CloudFile?>(null) }

    val inSelectionMode = selectedFolderIds.isNotEmpty()
    if (inSelectionMode) {
        BackHandler { viewModel.clearFolderSelection() }
    } else if (isReorderMode) {
        BackHandler { viewModel.toggleReorderMode() }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusMessage) {
        statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatusMessage()
        }
    }

    val selectedFolders = remember(folders, selectedFolderIds) {
        folders.filter { selectedFolderIds.contains(it.chatId) }
    }
    val allSelectedArchived = selectedFolders.isNotEmpty() && selectedFolders.all { it.archived }
    val showEmptyStarterCard = searchQuery.isBlank() && !hasUserAddedFolders

    WaterBackground {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                if (!inSelectionMode) {
                    FloatingActionButton(
                        onClick = { showCreateFolder = true },
                        containerColor = neu.waterPrimary,
                        contentColor = Color.White,
                        modifier = Modifier.testTag("new_folder_fab")
                    ) {
                        Icon(imageVector = Icons.Filled.CreateNewFolder, contentDescription = "New Folder")
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 880.dp)
                            .fillMaxSize()
                    ) {
                        Spacer(modifier = Modifier.height(10.dp))

                        // Top bar or multi-select contextual header
                        if (inSelectionMode) {
                            NeumorphicCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("home_selection_header"),
                                cornerRadius = 18.dp,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = viewModel::clearFolderSelection,
                                            modifier = Modifier.testTag("clear_folder_selection_button")
                                        ) {
                                            Icon(Icons.Filled.Close, contentDescription = "Cancel selection")
                                        }
                                        Text(
                                            text = "${selectedFolderIds.size} selected",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        NeumorphicIconButton(
                                            icon = Icons.Filled.SelectAll,
                                            contentDescription = "Select all folders",
                                            onClick = viewModel::selectAllVisibleFolders,
                                            modifier = Modifier.testTag("select_all_folders_button")
                                        )
                                        if (selectedFolders.size == 1) {
                                            NeumorphicIconButton(
                                                icon = Icons.Filled.MoreVert,
                                                contentDescription = "Folder options",
                                                onClick = { actionTargetFolder = selectedFolders.first() },
                                                modifier = Modifier.testTag("single_folder_options_button")
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "My Folders",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        modifier = Modifier.testTag("home_title")
                                    )
                                    Text(
                                        text = currentAccount?.let { "${it.name} • ${it.phone.ifBlank { "Vault" }}" }
                                            ?: "Personal Telegram Cloud",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    NeumorphicCard(
                                        cornerRadius = 16.dp,
                                        onClick = {
                                            viewModel.dismissOlderFoldersBanner()
                                            onOpenAllGroups()
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("open_all_groups_button")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Groups,
                                                contentDescription = "Open All Groups",
                                                tint = neu.waterPrimary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = "All Groups",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = neu.waterPrimary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    NeumorphicIconButton(
                                        icon = Icons.Filled.SwitchAccount,
                                        contentDescription = "Switch Telegram account",
                                        onClick = { showAccountSwitcher = true },
                                        modifier = Modifier.testTag("account_switcher_button")
                                    )
                                }
                            }
                        }

                        if (!isOnline) {
                            Spacer(modifier = Modifier.height(10.dp))
                            NeumorphicCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 14.dp,
                                contentPadding = PaddingValues(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CloudOff,
                                        contentDescription = null,
                                        tint = TeledruvwPalette.WarningAmber,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Offline mode — showing cached folders & metadata",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TeledruvwPalette.WarningAmber
                                    )
                                }
                            }
                        }

                        if (isRefreshing) {
                            Spacer(modifier = Modifier.height(8.dp))
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = neu.waterPrimary
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        NeumorphicTextField(
                            value = searchQuery,
                            onValueChange = viewModel::onSearchQueryChange,
                            placeholder = "Search My Folders & files...",
                            leadingIcon = Icons.Filled.Search,
                            trailingContent = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Clear search"
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.testTag("home_search_input")
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Sort, Reorder, Archived, Sync & Stats controls
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MyFoldersSortOption.entries.forEach { option ->
                                NeumorphicChip(
                                    label = option.label,
                                    selected = sortOption == option,
                                    onClick = { viewModel.setSortOption(option) },
                                    modifier = Modifier.testTag("sort_chip_${option.name}")
                                )
                            }
                            if (folders.size > 1) {
                                NeumorphicChip(
                                    label = if (isReorderMode) "Done" else "Reorder",
                                    selected = isReorderMode,
                                    onClick = viewModel::toggleReorderMode,
                                    modifier = Modifier.testTag("reorder_folders_chip")
                                )
                            }
                            NeumorphicChip(
                                label = "Archived",
                                selected = showArchived,
                                onClick = viewModel::toggleShowArchived,
                                modifier = Modifier.testTag("toggle_archived_button")
                            )
                            NeumorphicIconButton(
                                icon = Icons.Filled.Refresh,
                                contentDescription = "Sync folders",
                                onClick = viewModel::refreshFolders,
                                modifier = Modifier.testTag("refresh_folders_button")
                            )
                            NeumorphicIconButton(
                                icon = Icons.Filled.PieChart,
                                contentDescription = "Storage statistics",
                                onClick = viewModel::loadStorageStats,
                                modifier = Modifier.testTag("storage_stats_button")
                            )
                        }

                        // One-time banner for older groups moved to All Groups
                        AnimatedVisibility(visible = showOlderFoldersBanner && !inSelectionMode) {
                            Column {
                                Spacer(modifier = Modifier.height(10.dp))
                                NeumorphicCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("older_folders_banner"),
                                    cornerRadius = 16.dp,
                                    onClick = {
                                        viewModel.dismissOlderFoldersBanner()
                                        onOpenAllGroups()
                                    },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Groups,
                                            contentDescription = null,
                                            tint = neu.waterPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = "Your older folders moved to All Groups. Tap to add them.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = viewModel::dismissOlderFoldersBanner,
                                            modifier = Modifier
                                                .size(36.dp)
                                                .testTag("dismiss_older_folders_banner")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = "Dismiss banner",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        if (folders.isEmpty() && globalFiles.isEmpty()) {
                            EmptyMyFoldersState(
                                isSearching = searchQuery.isNotBlank(),
                                onCreateFolder = { showCreateFolder = true },
                                onOpenAllGroups = {
                                    viewModel.dismissOlderFoldersBanner()
                                    onOpenAllGroups()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 160.dp),
                                contentPadding = PaddingValues(bottom = if (inSelectionMode) 108.dp else 96.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                itemsIndexed(folders, key = { _, it -> "${it.accountId}_${it.chatId}" }) { idx, folder ->
                                    val isSelected = selectedFolderIds.contains(folder.chatId)
                                    FolderCard(
                                        folder = folder,
                                        selected = isSelected,
                                        showReorderControls = isReorderMode && !inSelectionMode,
                                        canMoveEarlier = idx > 0,
                                        canMoveLater = idx < folders.lastIndex,
                                        onMoveEarlier = { viewModel.moveFolderByDelta(folder.chatId, -1) },
                                        onMoveLater = { viewModel.moveFolderByDelta(folder.chatId, 1) },
                                        onClick = {
                                            if (inSelectionMode) {
                                                viewModel.toggleFolderSelection(folder.chatId)
                                            } else if (!isReorderMode) {
                                                onOpenFolder(folder.accountId, folder.chatId)
                                            }
                                        },
                                        onLongClick = {
                                            viewModel.toggleFolderSelection(folder.chatId)
                                        }
                                    )
                                }

                                if (showEmptyStarterCard && !inSelectionMode) {
                                    item(span = { GridItemSpan(maxLineSpan) }) {
                                        EmptyMyFoldersStarterCard(
                                            onCreateFolder = { showCreateFolder = true },
                                            onOpenAllGroups = {
                                                viewModel.dismissOlderFoldersBanner()
                                                onOpenAllGroups()
                                            }
                                        )
                                    }
                                }

                                if (globalFiles.isNotEmpty()) {
                                    item(span = { GridItemSpan(maxLineSpan) }) {
                                        Text(
                                            text = "Matching Files Across Accounts (${globalFiles.size})",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = neu.waterPrimary,
                                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                                        )
                                    }
                                    itemsIndexed(
                                        items = globalFiles,
                                        key = { _, it -> "global_${it.id}" },
                                        span = { _, _ -> GridItemSpan(maxLineSpan) }
                                    ) { _, file: CloudFile ->
                                        val transfer = activeTransfers[file.fileId] ?: activeTransfers[file.messageId.toInt()]
                                        FileListItemCard(
                                            file = file,
                                            activeTransfer = transfer,
                                            selected = false,
                                            onClick = {
                                                if (file.category == FileCategory.IMAGES || file.category == FileCategory.VIDEOS) {
                                                    onOpenMediaViewer(file.accountId, file.chatId, file.messageId)
                                                } else if (file.category == FileCategory.AUDIO) {
                                                    val audioQueue = globalFiles.filter { it.category == FileCategory.AUDIO }.ifEmpty { listOf(file) }
                                                    onPlayAudio(file, audioQueue)
                                                } else if (file.state == FileTransferState.DOWNLOADED && !file.localPath.isNullOrBlank()) {
                                                    viewModel.openExternalFile(file)
                                                } else {
                                                    onOpenFolder(file.accountId, file.chatId)
                                                }
                                            },
                                            onLongClick = { contextFile = file }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Multi-select bottom action bar
                AnimatedVisibility(
                    visible = inSelectionMode,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    NeumorphicCard(
                        modifier = Modifier
                            .widthIn(max = 640.dp)
                            .fillMaxWidth()
                            .testTag("folder_multiselect_action_bar"),
                        cornerRadius = 22.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            NeumorphicButton(
                                onClick = viewModel::archiveSelectedFolders,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("multiselect_archive_button")
                            ) {
                                Icon(
                                    imageVector = if (allSelectedArchived) Icons.Filled.Unarchive else Icons.Filled.Archive,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (allSelectedArchived) "Unarchive" else "Archive",
                                    color = Color.White
                                )
                            }

                            OutlinedButton(
                                onClick = viewModel::removeSelectedFromMyFolders,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = TeledruvwPalette.WarningAmber
                                ),
                                modifier = Modifier
                                    .weight(1.25f)
                                    .height(50.dp)
                                    .testTag("multiselect_remove_my_folders_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.VisibilityOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Remove from My Folders")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateFolder) {
        CreateFolderDialog(
            onConfirm = { name, asChannel ->
                viewModel.createFolder(name, asChannel)
                showCreateFolder = false
            },
            onDismiss = { showCreateFolder = false }
        )
    }

    if (showAccountSwitcher) {
        AccountSwitcherSheet(
            accounts = accounts,
            onSelectAccount = {
                viewModel.switchAccount(it)
                showAccountSwitcher = false
            },
            onAddAccount = {
                showAccountSwitcher = false
                viewModel.addNewAccount(onNavigateToLogin)
            },
            onRemoveAccount = { id ->
                viewModel.removeAccount(id, onNavigateToLogin)
            },
            onDismiss = { showAccountSwitcher = false }
        )
    }

    actionTargetFolder?.let { folder ->
        FolderActionsSheet(
            folder = folder,
            onTogglePin = {
                viewModel.togglePinFolder(folder)
                viewModel.clearFolderSelection()
            },
            onRename = { newName ->
                viewModel.renameFolder(folder.chatId, newName)
                viewModel.clearFolderSelection()
            },
            onToggleArchive = {
                viewModel.toggleArchiveFolder(folder)
                viewModel.clearFolderSelection()
            },
            onRemoveFromMyFolders = {
                viewModel.removeFromMyFolders(folder)
                viewModel.clearFolderSelection()
            },
            onDismiss = { actionTargetFolder = null }
        )
    }

    storageStats?.let { stats ->
        StorageStatsDialog(
            stats = stats,
            onDismiss = viewModel::dismissStorageStats
        )
    }

    contextFile?.let { file ->
        val transfer = activeTransfers[file.fileId] ?: activeTransfers[file.messageId.toInt()]
        FileContextSheet(
            file = file,
            activeTransfer = transfer,
            onToggleStar = { viewModel.toggleStarFile(file) },
            onDownload = { viewModel.downloadSearchFile(file) },
            onPauseTransfer = viewModel::pauseTransfer,
            onResumeTransfer = viewModel::resumeTransfer,
            onSaveToDevice = { viewModel.saveFileToDevice(file) },
            onShare = { viewModel.shareSearchFile(file) },
            onDelete = { viewModel.deleteSearchFile(file) },
            onDismiss = { contextFile = null },
            onPlayAudio = if (file.category == FileCategory.AUDIO) {
                {
                    val audioQueue = globalFiles.filter { it.category == FileCategory.AUDIO }.ifEmpty { listOf(file) }
                    onPlayAudio(file, audioQueue)
                }
            } else {
                null
            }
        )
    }
}

@Composable
private fun EmptyMyFoldersState(
    isSearching: Boolean,
    onCreateFolder: () -> Unit,
    onOpenAllGroups: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (isSearching) {
            NeumorphicCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                cornerRadius = 24.dp,
                contentPadding = PaddingValues(24.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = LocalNeumorphicColors.current.waterPrimary,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = "No matching folders or files",
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Try a different keyword or browse All Groups.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            EmptyMyFoldersStarterCard(
                onCreateFolder = onCreateFolder,
                onOpenAllGroups = onOpenAllGroups,
                modifier = Modifier.padding(12.dp)
            )
        }
    }
}

@Composable
private fun EmptyMyFoldersStarterCard(
    onCreateFolder: () -> Unit,
    onOpenAllGroups: () -> Unit,
    modifier: Modifier = Modifier
) {
    val neu = LocalNeumorphicColors.current
    NeumorphicCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("my_folders_empty_card"),
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(22.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = null,
                tint = neu.waterPrimary,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = "Your personal drive is ready",
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Create a private Telegram folder or pick any existing group from All Groups.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            NeumorphicButton(
                onClick = onCreateFolder,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("empty_create_folder_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.CreateNewFolder,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Create your first folder", color = Color.White)
            }
            OutlinedButton(
                onClick = onOpenAllGroups,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("empty_add_existing_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Groups,
                    contentDescription = null,
                    tint = neu.waterPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Add an existing group", color = neu.waterPrimary)
            }
        }
    }
}
