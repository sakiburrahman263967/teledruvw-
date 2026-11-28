package com.example.presentation.transfers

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.TransferItem
import com.example.domain.model.TransferState
import com.example.domain.model.TransferType
import com.example.presentation.ui.components.NeumorphicCard
import com.example.presentation.ui.components.NeumorphicChip
import com.example.presentation.ui.components.NeumorphicIconButton
import com.example.presentation.ui.components.NeumorphicTextField
import com.example.presentation.ui.components.WaterBackground
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.presentation.ui.theme.TeledruvwPalette
import com.example.util.Formatters

@Composable
fun TransfersScreen(
    viewModel: TransfersViewModel = hiltViewModel()
) {
    val neu = LocalNeumorphicColors.current
    val transfers by viewModel.filteredTransfers.collectAsStateWithLifecycle()
    val allTransfers by viewModel.allTransfers.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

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

                    val hasActiveDownloads = allTransfers.any {
                        it.type == TransferType.DOWNLOAD &&
                            (it.state == TransferState.RUNNING || it.state == TransferState.QUEUED)
                    }
                    val hasPausedDownloads = allTransfers.any {
                        it.type == TransferType.DOWNLOAD && it.state == TransferState.PAUSED
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Transfers",
                                style = MaterialTheme.typography.headlineMedium
                            )
                            Text(
                                text = "${allTransfers.count { it.state == TransferState.RUNNING }} running • ${allTransfers.count { it.state == TransferState.QUEUED }} queued • ${allTransfers.count { it.state == TransferState.PAUSED }} paused",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (selectedTab != TransferTab.COMPLETED && hasActiveDownloads) {
                                NeumorphicIconButton(
                                    icon = Icons.Filled.Pause,
                                    contentDescription = "Pause all downloads",
                                    onClick = viewModel::pauseAll,
                                    modifier = Modifier.testTag("pause_all_downloads_button")
                                )
                            }
                            if (selectedTab != TransferTab.COMPLETED && hasPausedDownloads) {
                                NeumorphicIconButton(
                                    icon = Icons.Filled.PlayArrow,
                                    contentDescription = "Resume all downloads",
                                    onClick = viewModel::resumeAll,
                                    tint = neu.waterPrimary,
                                    modifier = Modifier.testTag("resume_all_downloads_button")
                                )
                            }
                            if (selectedTab == TransferTab.COMPLETED && transfers.isNotEmpty()) {
                                NeumorphicIconButton(
                                    icon = Icons.Filled.ClearAll,
                                    contentDescription = "Clear completed history",
                                    onClick = viewModel::clearCompleted,
                                    modifier = Modifier.testTag("clear_completed_transfers_button")
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TransferTab.entries.forEach { tab ->
                            NeumorphicChip(
                                label = tab.label,
                                selected = tab == selectedTab,
                                onClick = { viewModel.selectTab(tab) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("transfer_tab_${tab.name}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    NeumorphicTextField(
                        value = searchQuery,
                        onValueChange = viewModel::onSearchQueryChange,
                        placeholder = "Search transfers & download history...",
                        leadingIcon = Icons.Filled.Search,
                        trailingContent = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        modifier = Modifier.testTag("transfers_search_input")
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    if (transfers.isEmpty()) {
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
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "No ${selectedTab.label.lowercase()} transfers",
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    Text(
                                        text = "Background uploads and parallel downloads appear here with live speeds and retry controls.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(transfers, key = { it.id }) { item ->
                                TransferRowCard(
                                    item = item,
                                    onPause = { viewModel.pause(item.id) },
                                    onResume = { viewModel.resume(item.id) },
                                    onCancel = { viewModel.cancel(item.id) },
                                    onRetry = { viewModel.retry(item.id) },
                                    onOpen = { viewModel.openFile(item) },
                                    onSaveToDevice = { viewModel.saveToDevice(item) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TransferRowCard(
    item: TransferItem,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onOpen: () -> Unit,
    onSaveToDevice: () -> Unit
) {
    val neu = LocalNeumorphicColors.current
    val directionIcon = when {
        item.state == TransferState.DONE -> Icons.Filled.CheckCircle
        item.state == TransferState.FAILED -> Icons.Filled.ErrorOutline
        item.state == TransferState.QUEUED -> Icons.Filled.HourglassTop
        item.type == TransferType.UPLOAD -> Icons.Filled.ArrowUpward
        else -> Icons.Filled.ArrowDownward
    }
    val directionTint = when (item.state) {
        TransferState.DONE -> TeledruvwPalette.SuccessTeal
        TransferState.FAILED -> TeledruvwPalette.ErrorCoral
        TransferState.QUEUED -> TeledruvwPalette.WarningAmber
        else -> neu.waterPrimary
    }

    NeumorphicCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("transfer_card_${item.id}"),
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = directionIcon,
                    contentDescription = item.state.name,
                    tint = directionTint,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = when (item.state) {
                        TransferState.RUNNING -> "${Formatters.formatBytes(item.bytesDone)} / ${Formatters.formatBytes(item.bytesTotal)} • ${Formatters.formatSpeed(item.speedBytesPerSec)}"
                        TransferState.QUEUED -> "Queued • ${Formatters.formatBytes(item.bytesTotal)}"
                        TransferState.PAUSED -> "Paused • ${(item.progress * 100).toInt()}%"
                        TransferState.DONE -> "${if (item.type == TransferType.UPLOAD) "Uploaded" else "Downloaded"} • ${Formatters.formatBytes(item.bytesTotal)}"
                        TransferState.FAILED -> item.error ?: "Failed"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (item.state == TransferState.FAILED) TeledruvwPalette.ErrorCoral else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    when (item.state) {
                        TransferState.RUNNING -> {
                            IconButton(onClick = onPause) {
                                Icon(Icons.Filled.Pause, contentDescription = "Pause")
                            }
                            IconButton(onClick = onCancel) {
                                Icon(Icons.Filled.Cancel, contentDescription = "Cancel", tint = TeledruvwPalette.ErrorCoral)
                            }
                        }
                        TransferState.PAUSED, TransferState.QUEUED -> {
                            if (item.state == TransferState.PAUSED) {
                                IconButton(onClick = onResume) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = "Resume", tint = neu.waterPrimary)
                                }
                            }
                            IconButton(onClick = onCancel) {
                                Icon(Icons.Filled.Cancel, contentDescription = "Cancel", tint = TeledruvwPalette.ErrorCoral)
                            }
                        }
                        TransferState.FAILED -> {
                            IconButton(onClick = onRetry) {
                                Icon(Icons.Filled.Refresh, contentDescription = "Retry", tint = neu.waterPrimary)
                            }
                            IconButton(onClick = onCancel) {
                                Icon(Icons.Filled.Cancel, contentDescription = "Remove")
                            }
                        }
                        TransferState.DONE -> {
                            if (item.type == TransferType.DOWNLOAD && !item.localPath.isNullOrBlank()) {
                                IconButton(onClick = onOpen) {
                                    Icon(Icons.Filled.OpenInNew, contentDescription = "Open file", tint = neu.waterPrimary)
                                }
                                IconButton(onClick = onSaveToDevice) {
                                    Icon(Icons.Filled.SaveAlt, contentDescription = "Save to device")
                                }
                            }
                        }
                    }
                }
            }

            if (item.state == TransferState.RUNNING || item.state == TransferState.PAUSED) {
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { item.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = neu.waterPrimary
                )
            }
        }
    }
}
