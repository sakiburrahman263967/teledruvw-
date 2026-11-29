package com.example.presentation.allgroups

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.domain.model.Folder
import com.example.domain.model.FolderType
import com.example.presentation.ui.components.NeumorphicButton
import com.example.presentation.ui.components.NeumorphicCard
import com.example.presentation.ui.components.NeumorphicIconButton
import com.example.presentation.ui.components.NeumorphicTextField
import com.example.presentation.ui.components.WaterBackground
import com.example.presentation.ui.components.neumorphicPressed
import com.example.presentation.ui.components.neumorphicRaised
import com.example.presentation.ui.components.rippleWater
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.util.Formatters
import java.io.File

@Composable
fun AllGroupsScreen(
    onBack: () -> Unit,
    onOpenFolder: (accountId: Long, chatId: Long) -> Unit,
    viewModel: AllGroupsViewModel = hiltViewModel()
) {
    val neu = LocalNeumorphicColors.current
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val selectedChatIds by viewModel.selectedChatIds.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    val inSelectionMode = selectedChatIds.isNotEmpty()
    if (inSelectionMode) {
        BackHandler { viewModel.clearSelection() }
    }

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

                        if (inSelectionMode) {
                            NeumorphicCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("all_groups_selection_header"),
                                cornerRadius = 18.dp,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = viewModel::clearSelection) {
                                            Icon(Icons.Filled.Close, contentDescription = "Cancel selection")
                                        }
                                        Text(
                                            text = "${selectedChatIds.size} selected",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                    }
                                    NeumorphicIconButton(
                                        icon = Icons.Filled.SelectAll,
                                        contentDescription = "Select all groups",
                                        onClick = viewModel::selectAllVisible,
                                        modifier = Modifier.testTag("all_groups_select_all_button")
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    NeumorphicIconButton(
                                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Back to My Folders",
                                        onClick = onBack,
                                        modifier = Modifier.testTag("all_groups_back_button")
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "All Groups",
                                            style = MaterialTheme.typography.headlineMedium,
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                        val addedCount = groups.count { it.isInMyFolders }
                                        Text(
                                            text = "${groups.size} Telegram chats • $addedCount in My Folders",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                NeumorphicIconButton(
                                    icon = Icons.Filled.Refresh,
                                    contentDescription = "Refresh groups",
                                    onClick = viewModel::refreshGroups,
                                    modifier = Modifier.testTag("all_groups_refresh_button")
                                )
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
                            placeholder = "Search all groups, channels & Saved Messages...",
                            leadingIcon = Icons.Filled.Search,
                            trailingContent = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            modifier = Modifier.testTag("all_groups_search_input")
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        if (groups.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                NeumorphicCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 22.dp,
                                    contentPadding = PaddingValues(24.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Folder,
                                            contentDescription = null,
                                            tint = neu.waterPrimary,
                                            modifier = Modifier.size(38.dp)
                                        )
                                        Text(
                                            text = if (searchQuery.isNotBlank()) "No matching groups" else "No Telegram chats synced yet",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Text(
                                            text = "Tap refresh to sync your Telegram groups and channels.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(bottom = if (inSelectionMode) 104.dp else 24.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(groups, key = { "${it.accountId}_${it.chatId}" }) { folder ->
                                    val selected = selectedChatIds.contains(folder.chatId)
                                    AllGroupRowCard(
                                        folder = folder,
                                        selected = selected,
                                        onClick = {
                                            if (inSelectionMode) {
                                                viewModel.toggleSelection(folder.chatId)
                                            } else {
                                                onOpenFolder(folder.accountId, folder.chatId)
                                            }
                                        },
                                        onLongClick = { viewModel.toggleSelection(folder.chatId) },
                                        onToggleMyFolders = { viewModel.toggleInMyFolders(folder) }
                                    )
                                }
                            }
                        }
                    }
                }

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
                            .testTag("all_groups_multiselect_bar"),
                        cornerRadius = 22.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        NeumorphicButton(
                            onClick = viewModel::addSelectedToMyFolders,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("all_groups_add_selected_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Add selected to My Folders (${selectedChatIds.size})",
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AllGroupRowCard(
    folder: Folder,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleMyFolders: () -> Unit
) {
    val neu = LocalNeumorphicColors.current
    val typeIcon = when (folder.type) {
        FolderType.SAVED_MESSAGES -> Icons.Filled.Bookmark
        FolderType.CHANNEL -> Icons.Filled.Campaign
        FolderType.SUPERGROUP, FolderType.GROUP -> Icons.Filled.Group
    }
    val typeLabel = when (folder.type) {
        FolderType.SAVED_MESSAGES -> "Saved"
        FolderType.CHANNEL -> "Channel"
        FolderType.SUPERGROUP -> "Supergroup"
        FolderType.GROUP -> "Group"
    }

    NeumorphicCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("all_group_card_${folder.chatId}"),
        cornerRadius = 18.dp,
        selected = selected,
        onClick = onClick,
        onLongClick = onLongClick,
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(neu.waterPrimary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                val thumbFile = folder.latestThumbnailPath?.let { File(it) }?.takeIf { it.exists() }
                if (thumbFile != null) {
                    AsyncImage(
                        model = thumbFile,
                        contentDescription = folder.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = typeIcon,
                        contentDescription = typeLabel,
                        tint = neu.waterPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                if (selected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "Selected",
                            tint = neu.waterPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = folder.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (folder.unreadCount > 0) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(neu.waterPrimary)
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = if (folder.unreadCount > 99) "99+" else folder.unreadCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
                }
                Text(
                    text = "$typeLabel • ${folder.fileCount} files • ${Formatters.formatBytes(folder.totalBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Neumorphic Add / Added toggle button
            val added = folder.isInMyFolders
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .defaultMinSize(minHeight = 42.dp)
                    .then(
                        if (added) {
                            Modifier
                                .neumorphicPressed(
                                    cornerRadius = 14.dp,
                                    backgroundColor = neu.waterPrimary.copy(alpha = 0.16f)
                                )
                                .border(1.2.dp, neu.waterPrimary, RoundedCornerShape(14.dp))
                        } else {
                            Modifier.neumorphicRaised(
                                cornerRadius = 14.dp,
                                shadowOffset = 3.dp,
                                blurRadius = 6.dp
                            )
                        }
                    )
                    .rippleWater(onClick = onToggleMyFolders)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("all_groups_toggle_${folder.chatId}"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (added) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = neu.waterPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = if (added) "Added ✓" else "Add to My Folders",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (added) neu.waterPrimary else MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
