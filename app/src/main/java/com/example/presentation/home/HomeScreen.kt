package com.example.presentation.home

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.CloudFile
import com.example.domain.model.Folder
import com.example.presentation.settings.StorageStatsDialog
import com.example.presentation.ui.components.AccountSwitcherSheet
import com.example.presentation.ui.components.CreateFolderDialog
import com.example.presentation.ui.components.FileListItemCard
import com.example.presentation.ui.components.FolderActionsSheet
import com.example.presentation.ui.components.FolderCard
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
    onNavigateToLogin: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val neu = LocalNeumorphicColors.current
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val globalFiles by viewModel.globalSearchFiles.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val currentAccount by viewModel.currentAccount.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val showArchived by viewModel.showArchived.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()

    var showCreateFolder by remember(openCreateDialogImmediately) {
        mutableStateOf(openCreateDialogImmediately)
    }
    var showAccountSwitcher by remember { mutableStateOf(false) }
    var actionTargetFolder by remember { mutableStateOf<Folder?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusMessage) {
        statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatusMessage()
        }
    }

    WaterBackground {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { showCreateFolder = true },
                    containerColor = neu.waterPrimary,
                    contentColor = Color.White,
                    modifier = Modifier.testTag("new_folder_fab")
                ) {
                    Icon(imageVector = Icons.Filled.CreateNewFolder, contentDescription = "New Folder")
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 880.dp)
                        .fillMaxSize()
                ) {
                    Spacer(modifier = Modifier.height(10.dp))

                    // Top bar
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
                            contentPadding = PaddingValues(bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(folders, key = { "${it.accountId}_${it.chatId}" }) { folder ->
                                FolderCard(
                                    folder = folder,
                                    onClick = { onOpenFolder(folder.accountId, folder.chatId) },
                                    onLongClick = { actionTargetFolder = folder }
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
                                    FileListItemCard(
                                        file = file,
                                        activeTransfer = null,
                                        selected = false,
                                        onClick = { onOpenFolder(file.accountId, file.chatId) },
                                        onLongClick = { onOpenFolder(file.accountId, file.chatId) }
                                    )
                                }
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
            onRename = { newName -> viewModel.renameFolder(folder.chatId, newName) },
            onToggleArchive = { viewModel.toggleArchiveFolder(folder) },
            onDelete = { viewModel.deleteFolder(folder) },
            onDismiss = { actionTargetFolder = null }
        )
    }

    storageStats?.let { stats ->
        StorageStatsDialog(
            stats = stats,
            onDismiss = viewModel::dismissStorageStats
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
                    com.example.presentation.ui.components.NeumorphicButton(onClick = onCreateFolder) {
                        Text("Create First Folder", color = Color.White)
                    }
                }
            }
        }
    }
}
