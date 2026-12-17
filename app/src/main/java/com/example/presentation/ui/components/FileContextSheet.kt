package com.example.presentation.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.model.CloudFile
import com.example.domain.model.FileCategory
import com.example.domain.model.FileTransferState
import com.example.domain.model.TransferItem
import com.example.domain.model.TransferState
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.presentation.ui.theme.TeledruvwPalette
import com.example.util.Formatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileContextSheet(
    file: CloudFile,
    activeTransfer: TransferItem? = null,
    onToggleStar: () -> Unit,
    onDownload: () -> Unit,
    onPauseTransfer: ((Long) -> Unit)? = null,
    onResumeTransfer: ((Long) -> Unit)? = null,
    onSaveToDevice: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    onPlayAudio: (() -> Unit)? = null
) {
    val neu = LocalNeumorphicColors.current
    var showInfo by remember { mutableStateOf(false) }

    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            containerColor = neu.base,
            title = { Text("File Details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Name: ${file.name}", style = MaterialTheme.typography.bodyMedium)
                    Text("Category: ${file.category.label}", style = MaterialTheme.typography.bodyMedium)
                    Text("Size: ${Formatters.formatBytes(file.size)}", style = MaterialTheme.typography.bodyMedium)
                    Text("MIME: ${file.mime}", style = MaterialTheme.typography.bodyMedium)
                    Text("Date: ${Formatters.formatDateTime(file.date)}", style = MaterialTheme.typography.bodyMedium)
                    Text("State: ${file.state.name}", style = MaterialTheme.typography.bodyMedium)
                    file.localPath?.let {
                        Text("Local cache: $it", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showInfo = false }) { Text("Close") }
            }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = neu.base
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = file.name,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2
            )
            if (file.category == FileCategory.AUDIO && onPlayAudio != null) {
                ActionRowCard(
                    icon = Icons.Filled.PlayArrow,
                    label = "Play Audio",
                    tint = neu.waterPrimary,
                    onClick = {
                        onPlayAudio()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("context_play_audio")
                )
            }
            ActionRowCard(
                icon = if (file.isStarred) Icons.Filled.Star else Icons.Outlined.StarOutline,
                label = if (file.isStarred) "Remove from Favorites" else "Add to Favorites",
                tint = TeledruvwPalette.WarningAmber,
                onClick = {
                    onToggleStar()
                    onDismiss()
                },
                modifier = Modifier.testTag("context_toggle_favorite")
            )
            if (activeTransfer != null && activeTransfer.state == TransferState.RUNNING && onPauseTransfer != null) {
                ActionRowCard(
                    icon = Icons.Filled.Pause,
                    label = "Pause Download (${(activeTransfer.progress * 100).toInt()}%)",
                    tint = TeledruvwPalette.WarningAmber,
                    onClick = {
                        onPauseTransfer(activeTransfer.id)
                        onDismiss()
                    },
                    modifier = Modifier.testTag("context_pause_download")
                )
            } else if (activeTransfer != null && activeTransfer.state == TransferState.PAUSED && onResumeTransfer != null) {
                ActionRowCard(
                    icon = Icons.Filled.PlayArrow,
                    label = "Resume Download (${(activeTransfer.progress * 100).toInt()}%)",
                    tint = neu.waterPrimary,
                    onClick = {
                        onResumeTransfer(activeTransfer.id)
                        onDismiss()
                    },
                    modifier = Modifier.testTag("context_resume_download")
                )
            } else {
                ActionRowCard(
                    icon = Icons.Filled.Download,
                    label = if (file.state == FileTransferState.DOWNLOADED) "Re-download File" else "Download File",
                    tint = neu.waterPrimary,
                    onClick = {
                        onDownload()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("context_download_file")
                )
            }
            if (file.state == FileTransferState.DOWNLOADED && !file.localPath.isNullOrBlank()) {
                ActionRowCard(
                    icon = Icons.Filled.SaveAlt,
                    label = "Save to Device Downloads",
                    onClick = {
                        onSaveToDevice()
                        onDismiss()
                    }
                )
                ActionRowCard(
                    icon = Icons.Filled.Share,
                    label = "Share File",
                    onClick = {
                        onShare()
                        onDismiss()
                    }
                )
            }
            ActionRowCard(
                icon = Icons.Filled.Info,
                label = "File Info",
                onClick = { showInfo = true }
            )
            ActionRowCard(
                icon = Icons.Filled.DeleteOutline,
                label = "Delete from Telegram",
                tint = TeledruvwPalette.ErrorCoral,
                onClick = {
                    onDelete()
                    onDismiss()
                }
            )
        }
    }
}
