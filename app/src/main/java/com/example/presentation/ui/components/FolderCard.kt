package com.example.presentation.ui.components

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.domain.model.CloudFile
import com.example.domain.model.FileCategory
import com.example.domain.model.Folder
import com.example.domain.model.FolderType
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.util.Formatters
import java.io.File

@Composable
fun FolderCard(
    folder: Folder,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    showReorderControls: Boolean = false,
    canMoveEarlier: Boolean = false,
    canMoveLater: Boolean = false,
    onMoveEarlier: (() -> Unit)? = null,
    onMoveLater: (() -> Unit)? = null
) {
    val neu = LocalNeumorphicColors.current
    val typeIcon = when (folder.type) {
        FolderType.SAVED_MESSAGES -> Icons.Filled.Bookmark
        FolderType.CHANNEL -> Icons.Filled.Campaign
        FolderType.SUPERGROUP, FolderType.GROUP -> Icons.Filled.Group
    }

    NeumorphicCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("folder_card_${folder.chatId}"),
        cornerRadius = 22.dp,
        selected = selected,
        onClick = onClick,
        onLongClick = onLongClick,
        contentPadding = PaddingValues(12.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Cover thumbnail banner from latest group media (or folder icon fallback)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                neu.waterPrimary.copy(alpha = 0.22f),
                                neu.waterAccent.copy(alpha = 0.14f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                val thumbFile = folder.latestThumbnailPath?.let { File(it) }?.takeIf { it.exists() }
                if (thumbFile != null) {
                    AsyncImage(
                        model = thumbFile,
                        contentDescription = "${folder.name} cover preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.25f),
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.35f)
                                    )
                                )
                            )
                    )
                } else {
                    val previewIcon = when {
                        folder.latestFileMime != null -> fileCategoryIcon(
                            CloudFile.categorizeMimeAndName(folder.latestFileMime, "")
                        )
                        else -> Icons.Filled.Folder
                    }
                    Icon(
                        imageVector = previewIcon,
                        contentDescription = folder.name,
                        tint = neu.waterPrimary,
                        modifier = Modifier.size(36.dp)
                    )
                }

                // Selection checkmark or pin badge (top-left)
                if (selected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .padding(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "Selected folder",
                            tint = neu.waterPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else if (folder.isPinned) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (thumbFile != null) Color.Black.copy(alpha = 0.45f)
                                else neu.surfaceElevated.copy(alpha = 0.9f)
                            )
                            .padding(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PushPin,
                            contentDescription = "Pinned folder",
                            tint = if (thumbFile != null) Color.White else neu.waterPrimary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }

                // Type badge + unread count (top-right)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (folder.unreadCount > 0) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(neu.waterPrimary)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (folder.unreadCount > 99) "99+" else folder.unreadCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (thumbFile != null) Color.Black.copy(alpha = 0.45f)
                                else neu.surfaceElevated.copy(alpha = 0.85f)
                            )
                            .padding(5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = typeIcon,
                            contentDescription = folder.type.name,
                            tint = if (thumbFile != null) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = folder.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(3.dp))

            val memberLabel = if (folder.type == FolderType.GROUP || folder.type == FolderType.SUPERGROUP) {
                if (folder.memberCount > 0) "${folder.memberCount} members • " else ""
            } else ""

            Text(
                text = "$memberLabel${folder.fileCount} files",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = Formatters.formatBytes(folder.totalBytes),
                    style = MaterialTheme.typography.labelMedium,
                    color = neu.waterPrimary
                )
                if (showReorderControls) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onMoveEarlier?.invoke() },
                            enabled = canMoveEarlier,
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("reorder_earlier_${folder.chatId}")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = "Move folder earlier",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { onMoveLater?.invoke() },
                            enabled = canMoveLater,
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("reorder_later_${folder.chatId}")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Move folder later",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else if (folder.archived) {
                    Text(
                        text = "Archived",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

fun fileCategoryIcon(category: FileCategory) = when (category) {
    FileCategory.IMAGES -> Icons.Outlined.Image
    FileCategory.VIDEOS -> Icons.Outlined.VideoFile
    FileCategory.AUDIO -> Icons.Outlined.AudioFile
    FileCategory.DOCUMENTS -> Icons.Outlined.Description
    FileCategory.ARCHIVES -> Icons.Outlined.FolderZip
    FileCategory.ALL, FileCategory.OTHER -> Icons.AutoMirrored.Outlined.InsertDriveFile
}
