package com.example.presentation.favorites

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.CloudFile
import com.example.domain.model.FileCategory
import com.example.domain.model.FileTransferState
import com.example.presentation.ui.components.FileContextSheet
import com.example.presentation.ui.components.FileListItemCard
import com.example.presentation.ui.components.NeumorphicCard
import com.example.presentation.ui.components.WaterBackground
import com.example.presentation.ui.theme.TeledruvwPalette

@Composable
fun FavoritesScreen(
    onOpenMediaViewer: (accountId: Long, chatId: Long, messageId: Long) -> Unit,
    onPlayAudio: (CloudFile, List<CloudFile>) -> Unit = { _, _ -> },
    viewModel: FavoritesViewModel = hiltViewModel()
) {
    val files by viewModel.starredFiles.collectAsStateWithLifecycle()
    val activeTransfers by viewModel.activeTransfersByFileId.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    var contextFile by remember { mutableStateOf<CloudFile?>(null) }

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
            snackbarHost = { SnackbarHost(snackbarHostState) }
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
                    Text(
                        text = "Favorites",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "${files.size} starred files in this account",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))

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
                                    Icon(
                                        imageVector = Icons.Filled.Star,
                                        contentDescription = null,
                                        tint = TeledruvwPalette.WarningAmber,
                                        modifier = Modifier.size(38.dp)
                                    )
                                    Text(
                                        text = "No starred files yet",
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    Text(
                                        text = "Long-press any file or tap the Star in Media Viewer to add it to Favorites.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(files, key = { "${it.accountId}_${it.chatId}_${it.messageId}" }) { file ->
                                val transfer = activeTransfers[file.fileId] ?: activeTransfers[file.messageId.toInt()]
                                FileListItemCard(
                                    file = file,
                                    activeTransfer = transfer,
                                    selected = false,
                                    onClick = {
                                        if (file.category == FileCategory.IMAGES || file.category == FileCategory.VIDEOS) {
                                            onOpenMediaViewer(file.accountId, file.chatId, file.messageId)
                                        } else if (file.category == FileCategory.AUDIO) {
                                            val audioQueue = files.filter { it.category == FileCategory.AUDIO }.ifEmpty { listOf(file) }
                                            onPlayAudio(file, audioQueue)
                                        } else if (file.state == FileTransferState.DOWNLOADED && !file.localPath.isNullOrBlank()) {
                                            viewModel.openExternal(file)
                                        } else {
                                            viewModel.downloadFile(file)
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
    }

    contextFile?.let { file ->
        val transfer = activeTransfers[file.fileId] ?: activeTransfers[file.messageId.toInt()]
        FileContextSheet(
            file = file,
            activeTransfer = transfer,
            onToggleStar = { viewModel.toggleStar(file) },
            onDownload = { viewModel.downloadFile(file) },
            onPauseTransfer = viewModel::pauseTransfer,
            onResumeTransfer = viewModel::resumeTransfer,
            onSaveToDevice = { viewModel.saveToDevice(file) },
            onShare = { viewModel.shareFile(file) },
            onDelete = { viewModel.deleteFile(file) },
            onDismiss = { contextFile = null },
            onPlayAudio = if (file.category == FileCategory.AUDIO) {
                {
                    val audioQueue = files.filter { it.category == FileCategory.AUDIO }.ifEmpty { listOf(file) }
                    onPlayAudio(file, audioQueue)
                }
            } else {
                null
            }
        )
    }
}
