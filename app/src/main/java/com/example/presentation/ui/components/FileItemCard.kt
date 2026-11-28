package com.example.presentation.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.domain.model.CloudFile
import com.example.domain.model.FileCategory
import com.example.domain.model.FileTransferState
import com.example.domain.model.TransferItem
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.presentation.ui.theme.TeledruvwPalette
import com.example.util.Formatters
import java.io.File

@Composable
fun FileGridItemCard(
    file: CloudFile,
    activeTransfer: TransferItem?,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val neu = LocalNeumorphicColors.current
    NeumorphicCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("file_grid_item_${file.messageId}"),
        cornerRadius = 18.dp,
        selected = selected,
        onClick = onClick,
        onLongClick = onLongClick,
        contentPadding = PaddingValues(10.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.25f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(neu.waterPrimary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                FileThumbnailContent(file = file)

                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Selected",
                        tint = neu.waterPrimary,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .size(22.dp)
                    )
                }

                if (file.isStarred) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = "Starred",
                        tint = TeledruvwPalette.WarningAmber,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(18.dp)
                    )
                }

                if (file.state == FileTransferState.DOWNLOADED) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .clip(CircleShape)
                            .background(TeledruvwPalette.SuccessTeal)
                            .padding(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CloudDone,
                            contentDescription = "Downloaded",
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = file.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "${Formatters.formatBytes(file.size)} • ${Formatters.formatDate(file.date)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (activeTransfer != null || file.state == FileTransferState.DOWNLOADING) {
                Spacer(modifier = Modifier.height(6.dp))
                val progress = activeTransfer?.progress
                if (progress != null && progress > 0f) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = neu.waterPrimary
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = neu.waterPrimary
                    )
                }
                Text(
                    text = if (progress != null && progress > 0f) {
                        "Downloading ${(progress * 100).toInt()}%"
                    } else {
                        "Queued for download..."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = neu.waterPrimary
                )
            }
        }
    }
}

@Composable
fun FileListItemCard(
    file: CloudFile,
    activeTransfer: TransferItem?,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val neu = LocalNeumorphicColors.current
    NeumorphicCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("file_list_item_${file.messageId}"),
        cornerRadius = 18.dp,
        selected = selected,
        onClick = onClick,
        onLongClick = onLongClick,
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(neu.waterPrimary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                FileThumbnailContent(file = file)
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = file.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (file.isStarred) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = "Starred",
                            tint = TeledruvwPalette.WarningAmber,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${Formatters.formatBytes(file.size)} • ${Formatters.formatDate(file.date)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                if (activeTransfer != null || file.state == FileTransferState.DOWNLOADING) {
                    Spacer(modifier = Modifier.height(6.dp))
                    val progress = activeTransfer?.progress
                    if (progress != null && progress > 0f) {
                        LinearProgressIndicator(
                            progress = { progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = neu.waterPrimary
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = neu.waterPrimary
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (progress != null && progress > 0f) {
                            "${(progress * 100).toInt()}% • ${Formatters.formatBytes(activeTransfer.bytesDone)} / ${Formatters.formatBytes(activeTransfer.bytesTotal)}"
                        } else {
                            "Starting download..."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = neu.waterPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            when {
                selected -> Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Selected",
                    tint = neu.waterPrimary
                )
                file.state == FileTransferState.DOWNLOADED -> Icon(
                    imageVector = Icons.Filled.CloudDone,
                    contentDescription = "Downloaded",
                    tint = TeledruvwPalette.SuccessTeal,
                    modifier = Modifier.size(20.dp)
                )
                else -> Icon(
                    imageVector = Icons.Filled.Download,
                    contentDescription = "Download",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun FileThumbnailContent(file: CloudFile) {
    val neu = LocalNeumorphicColors.current
    val previewFile = (file.localPath ?: file.thumbnailPath)?.let { File(it) }?.takeIf { it.exists() }
    if (previewFile != null && (file.category == FileCategory.IMAGES || file.category == FileCategory.VIDEOS)) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AsyncImage(
                model = previewFile,
                contentDescription = file.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (file.category == FileCategory.VIDEOS) {
                Icon(
                    imageVector = Icons.Filled.PlayCircle,
                    contentDescription = "Video",
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    } else {
        Icon(
            imageVector = fileCategoryIcon(file.category),
            contentDescription = file.category.label,
            tint = neu.waterPrimary,
            modifier = Modifier.size(26.dp)
        )
    }
}

@Composable
fun ApkQuickCard(
    file: CloudFile,
    activeTransfer: TransferItem?,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val neu = LocalNeumorphicColors.current
    NeumorphicCard(
        modifier = modifier
            .width(196.dp)
            .testTag("apk_quick_card_${file.messageId}"),
        cornerRadius = 18.dp,
        selected = selected,
        onClick = onClick,
        onLongClick = onLongClick,
        contentPadding = PaddingValues(12.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(TeledruvwPalette.SuccessTeal.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Android,
                        contentDescription = "APK Package",
                        tint = TeledruvwPalette.SuccessTeal,
                        modifier = Modifier.size(22.dp)
                    )
                }

                when {
                    selected -> Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Selected",
                        tint = neu.waterPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    file.state == FileTransferState.DOWNLOADED -> Icon(
                        imageVector = Icons.Filled.CloudDone,
                        contentDescription = "Ready to install",
                        tint = TeledruvwPalette.SuccessTeal,
                        modifier = Modifier.size(18.dp)
                    )
                    else -> Icon(
                        imageVector = Icons.Filled.Download,
                        contentDescription = "Download APK",
                        tint = neu.waterPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = file.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = if (file.state == FileTransferState.DOWNLOADED) {
                    "${Formatters.formatBytes(file.size)} • Tap to open"
                } else {
                    "${Formatters.formatBytes(file.size)} • Tap to download"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (activeTransfer != null || file.state == FileTransferState.DOWNLOADING) {
                Spacer(modifier = Modifier.height(6.dp))
                val progress = activeTransfer?.progress
                if (progress != null && progress > 0f) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = TeledruvwPalette.SuccessTeal
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = TeledruvwPalette.SuccessTeal
                    )
                }
            }
        }
    }
}
