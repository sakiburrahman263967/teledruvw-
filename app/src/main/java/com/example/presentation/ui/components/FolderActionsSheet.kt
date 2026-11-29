package com.example.presentation.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.model.Folder
import com.example.domain.model.FolderType
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.presentation.ui.theme.TeledruvwPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderActionsSheet(
    folder: Folder,
    onTogglePin: () -> Unit,
    onRename: (String) -> Unit,
    onToggleArchive: () -> Unit,
    onRemoveFromMyFolders: () -> Unit,
    onDismiss: () -> Unit
) {
    val neu = LocalNeumorphicColors.current
    var showRenameDialog by remember { mutableStateOf(false) }

    if (showRenameDialog) {
        var newName by remember { mutableStateOf(folder.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = neu.base,
            title = { Text("Rename Folder") },
            text = {
                NeumorphicTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = "Folder name"
                )
            },
            confirmButton = {
                NeumorphicButton(
                    onClick = {
                        onRename(newName)
                        showRenameDialog = false
                        onDismiss()
                    },
                    enabled = newName.isNotBlank()
                ) {
                    Text("Save", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel")
                }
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
                text = folder.name,
                style = MaterialTheme.typography.headlineSmall
            )
            ActionRowCard(
                icon = if (folder.isPinned) Icons.Outlined.PushPin else Icons.Filled.PushPin,
                label = if (folder.isPinned) "Unpin Folder" else "Pin to Top",
                tint = neu.waterPrimary,
                onClick = {
                    onTogglePin()
                    onDismiss()
                },
                modifier = Modifier.testTag("folder_action_pin")
            )
            if (folder.type != FolderType.SAVED_MESSAGES) {
                ActionRowCard(
                    icon = Icons.Filled.DriveFileRenameOutline,
                    label = "Rename Folder",
                    onClick = { showRenameDialog = true },
                    modifier = Modifier.testTag("folder_action_rename")
                )
            }
            ActionRowCard(
                icon = if (folder.archived) Icons.Filled.Unarchive else Icons.Filled.Archive,
                label = if (folder.archived) "Unarchive Folder" else "Archive (Hide from Grid)",
                onClick = {
                    onToggleArchive()
                    onDismiss()
                },
                modifier = Modifier.testTag("folder_action_archive")
            )
            ActionRowCard(
                icon = Icons.Filled.VisibilityOff,
                label = "Remove from My Folders",
                tint = TeledruvwPalette.WarningAmber,
                onClick = {
                    onRemoveFromMyFolders()
                    onDismiss()
                },
                modifier = Modifier.testTag("folder_action_remove_my_folders")
            )
        }
    }
}

@Composable
fun ActionRowCard(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    NeumorphicCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tint)
            Spacer(modifier = Modifier.width(12.dp))
            Text(text = label, style = MaterialTheme.typography.titleSmall, color = tint)
        }
    }
}
