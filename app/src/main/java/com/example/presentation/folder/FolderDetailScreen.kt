package com.example.presentation.folder

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.CloudFile
import com.example.domain.model.FileCategory
import com.example.domain.model.FileSortOption
import com.example.domain.model.FileTransferState
import androidx.compose.foundation.layout.size
import com.example.presentation.ui.components.ActionRowCard
import com.example.presentation.ui.components.ApkQuickCard
import com.example.presentation.ui.components.FileContextSheet
import com.example.presentation.ui.components.FileGridItemCard
import com.example.presentation.ui.components.FileListItemCard
import com.example.presentation.ui.components.NeumorphicButton
import com.example.presentation.ui.components.NeumorphicCard
import com.example.presentation.ui.components.NeumorphicChip
import com.example.presentation.ui.components.NeumorphicIconButton
import com.example.presentation.ui.components.NeumorphicTextField
import com.example.presentation.ui.components.WaterBackground
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.presentation.ui.theme.TeledruvwPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderDetailScreen(
    onBack: () -> Unit,
    onOpenMediaViewer: (accountId: Long, chatId: Long, messageId: Long) -> Unit,
    viewModel: FolderDetailViewModel = hiltViewModel()
) {
    val neu = LocalNeumorphicColors.current
    val folder by viewModel.folder.collectAsStateWithLifecycle()
    val files by viewModel.files.collectAsStateWithLifecycle()
    val apkFiles by viewModel.apkFiles.collectAsStateWithLifecycle()
    val isGridMode by viewModel.isGridMode.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedIds by viewModel.selectedMessageIds.collectAsStateWithLifecycle()
    val isLoadingMore by viewModel.isLoadingMore.collectAsStateWithLifecycle()
    val activeTransfers by viewModel.activeTransfersByFileId.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    var showSortMenu by remember { mutableStateOf(false) }
    var showUploadSheet by remember { mutableStateOf(false) }
    var contextFile by remember { mutableStateOf<CloudFile?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusMessage) {
        statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatusMessage()
        }
    }

    if (selectedIds.isNotEmpty()) {
        BackHandler { viewModel.clearSelection() }
    }

    // Zero-permission Photo Picker for images/videos (Google Play compliant)
    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25)
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.uploadFiles(uris)
    }

    // SAF OpenMultipleDocuments for general files
    val safDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.uploadFiles(uris)
    }

    val handleFileTap: (CloudFile) -> Unit = { file ->
        if (selectedIds.isNotEmpty()) {
            viewModel.toggleSelection(file.messageId)
        } else if (file.category == FileCategory.IMAGES || file.category == FileCategory.VIDEOS) {
            onOpenMediaViewer(file.accountId, file.chatId, file.messageId)
        } else if (file.state == FileTransferState.DOWNLOADED && !file.localPath.isNullOrBlank()) {
            viewModel.openExternal(file)
        } else {
            viewModel.downloadFile(file)
        }
    }

    WaterBackground {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { showUploadSheet = true },
                    containerColor = neu.waterPrimary,
                    contentColor = Color.White,
                    modifier = Modifier.testTag("upload_file_fab")
                ) {
                    Icon(imageVector = Icons.Filled.Upload, contentDescription = "Upload files")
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
                    Spacer(modifier = Modifier.height(8.dp))

                    // Top bar or multi-select contextual bar
                    if (selectedIds.isNotEmpty()) {
                        NeumorphicCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 18.dp,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = viewModel::clearSelection) {
                                        Icon(Icons.Filled.Close, contentDescription = "Clear selection")
                                    }
                                    Text(
                                        text = "${selectedIds.size} selected",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    NeumorphicIconButton(
                                        icon = Icons.Filled.Download,
                                        contentDescription = "Download selected",
                                        onClick = viewModel::bulkDownloadSelected,
                                        modifier = Modifier.testTag("bulk_download_button")
                                    )
                                    NeumorphicIconButton(
                                        icon = Icons.Filled.Delete,
                                        contentDescription = "Delete selected",
                                        tint = TeledruvwPalette.ErrorCoral,
                                        onClick = viewModel::bulkDeleteSelected,
                                        modifier = Modifier.testTag("bulk_delete_button")
                                    )
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            NeumorphicIconButton(
                                icon = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to folders",
                                onClick = onBack,
                                modifier = Modifier.testTag("folder_back_button")
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = folder?.name ?: "Folder",
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${files.size} items",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            NeumorphicIconButton(
                                icon = Icons.Filled.Refresh,
                                contentDescription = "Refresh folder from Telegram",
                                onClick = viewModel::refreshHistory,
                                modifier = Modifier.testTag("refresh_folder_button")
                            )
                            NeumorphicIconButton(
                                icon = Icons.Filled.CloudDownload,
                                contentDescription = "Download all files",
                                onClick = viewModel::downloadAll,
                                modifier = Modifier.testTag("download_all_button")
                            )
                            Box {
                                NeumorphicIconButton(
                                    icon = Icons.AutoMirrored.Filled.Sort,
                                    contentDescription = "Sort files",
                                    onClick = { showSortMenu = true },
                                    modifier = Modifier.testTag("sort_files_button")
                                )
                                DropdownMenu(
                                    expanded = showSortMenu,
                                    onDismissRequest = { showSortMenu = false }
                                ) {
                                    FileSortOption.entries.forEach { option ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = if (option == sortOption) "✓ ${option.label}" else option.label
                                                )
                                            },
                                            onClick = {
                                                viewModel.setSortOption(option)
                                                showSortMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                            NeumorphicIconButton(
                                icon = if (isGridMode) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.GridView,
                                contentDescription = "Toggle list or grid view",
                                onClick = viewModel::toggleGridMode,
                                modifier = Modifier.testTag("toggle_view_mode_button")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    NeumorphicTextField(
                        value = searchQuery,
                        onValueChange = viewModel::onSearchQueryChange,
                        placeholder = "Search in ${folder?.name ?: "folder"}...",
                        leadingIcon = Icons.Filled.Search,
                        trailingContent = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        modifier = Modifier.testTag("folder_search_input")
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        items(FileCategory.entries) { category ->
                            NeumorphicChip(
                                label = category.label,
                                selected = category == selectedCategory,
                                onClick = { viewModel.selectCategory(category) },
                                modifier = Modifier.testTag("filter_chip_${category.name}")
                            )
                        }
                    }

                    if (isLoadingMore) {
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = neu.waterPrimary
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    if (apkFiles.isNotEmpty() &&
                        (selectedCategory == FileCategory.ALL || selectedCategory == FileCategory.DOCUMENTS)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("apk_files_section")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(bottom = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Android,
                                    contentDescription = null,
                                    tint = TeledruvwPalette.SuccessTeal,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "APK Files (${apkFiles.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            }
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(vertical = 2.dp)
                            ) {
                                items(apkFiles, key = { "apk_${it.id}" }) { apk ->
                                    val transfer = activeTransfers[apk.fileId] ?: activeTransfers[apk.messageId.toInt()]
                                    ApkQuickCard(
                                        file = apk,
                                        activeTransfer = transfer,
                                        selected = selectedIds.contains(apk.messageId),
                                        onClick = { handleFileTap(apk) },
                                        onLongClick = { contextFile = apk }
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }

                    if (files.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            NeumorphicCard(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(24.dp)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (isLoadingMore) "Fetching files from Telegram..." else "No files found",
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    Text(
                                        text = if (isLoadingMore) {
                                            "Scanning chat history for documents, APKs, photos, videos, and audio."
                                        } else {
                                            "Tap Refresh to sync older messages from Telegram, or tap Upload to back up new files."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (!isLoadingMore) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        NeumorphicButton(
                                            onClick = viewModel::refreshHistory,
                                            modifier = Modifier.testTag("empty_refresh_folder_button")
                                        ) {
                                            Icon(Icons.Filled.Refresh, contentDescription = null, tint = Color.White)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Refresh from Telegram", color = Color.White)
                                        }
                                    }
                                }
                            }
                        }
                    } else if (isGridMode) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 152.dp),
                            contentPadding = PaddingValues(bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            itemsIndexed(files, key = { _, f -> f.id }) { idx, file ->
                                if (idx >= files.lastIndex - 6) {
                                    LaunchedEffect(files.size) { viewModel.loadMoreHistory() }
                                }
                                val transfer = activeTransfers[file.fileId] ?: activeTransfers[file.messageId.toInt()]
                                FileGridItemCard(
                                    file = file,
                                    activeTransfer = transfer,
                                    selected = selectedIds.contains(file.messageId),
                                    onClick = { handleFileTap(file) },
                                    onLongClick = { contextFile = file }
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            itemsIndexed(files, key = { _, f -> f.id }) { idx, file ->
                                if (idx >= files.lastIndex - 6) {
                                    LaunchedEffect(files.size) { viewModel.loadMoreHistory() }
                                }
                                val transfer = activeTransfers[file.fileId] ?: activeTransfers[file.messageId.toInt()]
                                FileListItemCard(
                                    file = file,
                                    activeTransfer = transfer,
                                    selected = selectedIds.contains(file.messageId),
                                    onClick = { handleFileTap(file) },
                                    onLongClick = { contextFile = file }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showUploadSheet) {
        ModalBottomSheet(
            onDismissRequest = { showUploadSheet = false },
            containerColor = neu.base
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Upload to ${folder?.name ?: "Folder"}",
                    style = MaterialTheme.typography.headlineSmall
                )
                ActionRowCard(
                    icon = Icons.Filled.PhotoLibrary,
                    label = "Pick Photos & Videos (Gallery)",
                    tint = neu.waterPrimary,
                    onClick = {
                        showUploadSheet = false
                        mediaPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                        )
                    }
                )
                ActionRowCard(
                    icon = Icons.Filled.AttachFile,
                    label = "Pick Documents, Archives & Any File (SAF)",
                    tint = neu.waterPrimary,
                    onClick = {
                        showUploadSheet = false
                        safDocumentLauncher.launch(arrayOf("*/*"))
                    }
                )
            }
        }
    }

    contextFile?.let { file ->
        FileContextSheet(
            file = file,
            onToggleStar = { viewModel.toggleStar(file) },
            onDownload = { viewModel.downloadFile(file) },
            onSaveToDevice = { viewModel.saveToDevice(file) },
            onShare = { viewModel.shareFile(file) },
            onDelete = { viewModel.deleteFile(file) },
            onDismiss = { contextFile = null }
        )
    }
}
