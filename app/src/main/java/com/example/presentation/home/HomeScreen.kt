package com.example.presentation.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.CloudFile
import com.example.domain.model.FileCategory
import com.example.domain.model.FileTransferState
import com.example.domain.model.Folder
import com.example.presentation.settings.StorageStatsDialog
import com.example.presentation.ui.components.AccountSwitcherSheet
import com.example.presentation.ui.components.CreateFolderDialog
import com.example.presentation.ui.components.FileContextSheet
import com.example.presentation.ui.components.FileListItemCard
import com.example.presentation.ui.components.FolderActionsSheet
import com.example.presentation.ui.components.FolderCard
import com.example.presentation.ui.components.NeumorphicButton
import com.example.presentation.ui.components.NeumorphicCard
import com.example.presentation.ui.components.NeumorphicIconButton
import com.example.presentation.ui.components.NeumorphicTextField
import com.example.presentation.ui.components.WaterBackground
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.presentation.ui.theme.TeledruvwPalette

@Composable
fun HomeScreen(
    openCreateDialogImmediately: Boolean = false,
    onOpenFolder: (accountId: Long, chatId: Long) -> Unit,
    onOpenMediaViewer: (accountId: Long, chatId: Long, messageId: Long) -> Unit,
    onNavigateToLogin: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val neu = LocalNeumorphicColors.current
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val globalFiles by viewModel.globalSearchFiles.collectAsStateWithLifecycle()
    val activeTransfers by viewModel.activeTransfersByFileId.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val currentAccount by viewModel.currentAccount.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val showArchived by viewModel.showArchived.collectAsStateWithLifecycle()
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
    var showRemoveConfirmDialog by remember { mutableStateOf(false) }

    val inSelectionMode = selectedFolderIds.isNotEmpty()
    if (inSelectionMode) {
        BackHandler { viewModel.clearFolderSelection() }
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
                                        text = "Teledruvw",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    Text(
                                        text = currentAccount?.let { "${it.name} • ${it.phone.ifBlank { "Vault" }}" }
                                            ?: "Personal Telegram Cloud",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    NeumorphicIconButton(
                                        icon = Icons.Filled.PieChart,
                                        contentDescription = "Storage statistics",
                                        onClick = viewModel::loadStorageStats,
                                        modifier = Modifier.testTag("storage_stats_button")
                                    )
                                    NeumorphicIconButton(
                                        icon = Icons.Filled.Archive,
                                        contentDescription = "Toggle archived folders",
                                        active = showArchived,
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

                        Spacer(modifier = Modifier.height(14.dp))

                        NeumorphicTextField(
                            value = searchQuery,
                            onValueChange = viewModel::onSearchQueryChange,
                            placeholder = "Search folders & files across accounts...",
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

                        Spacer(modifier = Modifier.height(14.dp))

                        if (folders.isEmpty() && globalFiles.isEmpty()) {
                            EmptyFoldersState(
                                isSearching = searchQuery.isNotBlank(),
                                onCreateFolder = { showCreateFolder = true },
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
                                items(folders, key = { "${it.accountId}_${it.chatId}" }) { folder ->
                                    val isSelected = selectedFolderIds.contains(folder.chatId)
                                    FolderCard(
                                        folder = folder,
                                        selected = isSelected,
                                        onClick = {
                                            if (inSelectionMode) {
                                                viewModel.toggleFolderSelection(folder.chatId)
                                            } else {
                                                onOpenFolder(folder.accountId, folder.chatId)
                                            }
                                        },
                                        onLongClick = {
                                            viewModel.toggleFolderSelection(folder.chatId)
                                        }
                                    )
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
                                    items(
                                        items = globalFiles,
                                        key = { "global_${it.id}" },
                                        span = { GridItemSpan(maxLineSpan) }
                                    ) { file: CloudFile ->
                                        val transfer = activeTransfers[file.fileId] ?: activeTransfers[file.messageId.toInt()]
                                        FileListItemCard(
                                            file = file,
                                            activeTransfer = transfer,
                                            selected = false,
                                            onClick = {
                                                if (file.category == FileCategory.IMAGES || file.category == FileCategory.VIDEOS) {
                                                    onOpenMediaViewer(file.accountId, file.chatId, file.messageId)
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
                                onClick = { showRemoveConfirmDialog = true },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = TeledruvwPalette.ErrorCoral
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("multiselect_remove_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Leave / Remove")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRemoveConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showRemoveConfirmDialog = false },
            containerColor = neu.base,
            title = { Text("Leave & Remove Folders?") },
            text = {
                Text(
                    "Remove ${selectedFolderIds.size} selected folder(s)? Teledruvw will leave those Telegram groups/channels and remove their local cache. Saved Messages will be skipped."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRemoveConfirmDialog = false
                        viewModel.removeSelectedFolders()
                    }
                ) {
                    Text("Leave / Remove", color = TeledruvwPalette.ErrorCoral)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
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
            onRename = { newName ->
                viewModel.renameFolder(folder.chatId, newName)
                viewModel.clearFolderSelection()
            },
            onToggleArchive = {
                viewModel.toggleArchiveFolder(folder)
                viewModel.clearFolderSelection()
            },
            onDelete = {
                viewModel.deleteFolder(folder)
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
            onDismiss = { contextFile = null }
        )
    }
}

@Composable
private fun EmptyFoldersState(
    isSearching: Boolean,
    onCreateFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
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
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    tint = LocalNeumorphicColors.current.waterPrimary,
                    modifier = Modifier.size(40.dp)
                )
                Text(
                    text = if (isSearching) "No matching folders or files" else "No cloud folders yet",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = if (isSearching) {
                        "Try a different keyword or sync your Telegram chats."
                    } else {
                        "Tap New Folder to create a private Telegram group or channel for your files."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!isSearching) {
                    Spacer(modifier = Modifier.height(6.dp))
                    NeumorphicButton(onClick = onCreateFolder) {
                        Text("Create First Folder", color = Color.White)
                    }
                }
            }
        }
    }
}
