package com.example.presentation.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.presentation.ui.components.NeumorphicButton
import com.example.presentation.ui.components.NeumorphicCard
import com.example.presentation.ui.components.NeumorphicChip
import com.example.presentation.ui.components.neumorphicPressed
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.util.DriveBackupHelper
import kotlin.math.roundToInt

private const val PREFS_NAME = "teledruvw_drive_backup_prefs"
private const val KEY_FOLDER_URI = "folder_tree_uri"
private const val KEY_SCHEDULE = "backup_schedule"
private const val KEY_CACHE_LIMIT_GB = "cache_limit_gb"
private const val KEY_LINUX_AUTOSTART = "linux_autostart"

private const val LINUX_INSTALL_CMD =
    "curl -fsSL https://raw.githubusercontent.com/sakiburrahman263967/teledruvw-/main/teledruvw-drive/scripts/install-zorin.sh | bash"
private const val LINUX_UNMOUNT_CMD =
    "teledruvw-drive unmount && pkill -f \"teledruvw-drive mount\" || true"

@Composable
fun DriveBackupSection(
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val neu = LocalNeumorphicColors.current
    val prefs = remember(context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    var selectedFolderUri by remember {
        mutableStateOf(prefs.getString(KEY_FOLDER_URI, null))
    }
    var schedule by remember {
        mutableStateOf(prefs.getString(KEY_SCHEDULE, "daily") ?: "daily")
    }
    var cacheLimitGb by remember {
        mutableIntStateOf(
            prefs.getInt(KEY_CACHE_LIMIT_GB, DriveBackupHelper.DEFAULT_CACHE_LIMIT_GB)
                .coerceIn(1, 20)
        )
    }
    var linuxAutostart by remember {
        mutableStateOf(prefs.getBoolean(KEY_LINUX_AUTOSTART, false))
    }

    val backupFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, flags)
            } catch (_: SecurityException) {
                // ignore if provider does not support persistable permissions
            }
            val uriStr = uri.toString()
            prefs.edit().putString(KEY_FOLDER_URI, uriStr).apply()
            selectedFolderUri = uriStr
            onShowMessage("Backup folder saved")
        }
    }

    fun copyCommand(label: String, command: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, command))
        onShowMessage("$label copied")
    }

    SettingsSectionHeader(
        icon = Icons.Filled.Backup,
        title = "Drive & Backup"
    )
    NeumorphicCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("drive_backup_section_card"),
        contentPadding = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Incremental folder backup (SHA-256 diff, ${DriveBackupHelper.MIN_VERSIONS_TO_KEEP}+ versions retained) & Linux SSD mount helper (Rust FUSE 3).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Folder selection
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.FolderOpen,
                        contentDescription = null,
                        tint = neu.waterPrimary
                    )
                    Column {
                        Text("Backup Source Folder", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = if (selectedFolderUri != null) "SAF folder selected" else "Not selected yet",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("drive_backup_folder_label")
                        )
                    }
                }
                TextButton(
                    onClick = { backupFolderPicker.launch(null) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("drive_backup_choose_folder_button")
                ) {
                    Text("Choose")
                }
            }

            // Backup schedule chips
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Backup Schedule",
                    style = MaterialTheme.typography.bodyMedium
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("manual" to "Manual", "daily" to "Daily", "weekly" to "Weekly").forEach { (key, label) ->
                        NeumorphicChip(
                            label = label,
                            selected = schedule == key,
                            onClick = {
                                schedule = key
                                prefs.edit().putString(KEY_SCHEDULE, key).apply()
                                onShowMessage("Backup schedule set to $label")
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("drive_schedule_$key")
                        )
                    }
                }
            }

            SettingsDivider()

            // Linux LRU cache limit preference
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Storage,
                            contentDescription = null,
                            tint = neu.waterPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Linux Drive Cache Limit",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Text(
                        text = "$cacheLimitGb GB",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = neu.waterPrimary
                    )
                }
                Slider(
                    value = cacheLimitGb.toFloat(),
                    onValueChange = { cacheLimitGb = it.roundToInt().coerceIn(1, 20) },
                    onValueChangeFinished = {
                        prefs.edit().putInt(KEY_CACHE_LIMIT_GB, cacheLimitGb).apply()
                    },
                    valueRange = 1f..20f,
                    steps = 18,
                    colors = SliderDefaults.colors(
                        thumbColor = neu.waterPrimary,
                        activeTrackColor = neu.waterPrimary
                    ),
                    modifier = Modifier.testTag("drive_cache_limit_slider")
                )
            }

            SettingsToggleRow(
                icon = Icons.Filled.PowerSettingsNew,
                title = "Linux Auto-start on Login",
                subtitle = "Default off — mount ~/TeledruvwDrive only when you start it",
                checked = linuxAutostart,
                onCheckedChange = { enabled ->
                    linuxAutostart = enabled
                    prefs.edit().putBoolean(KEY_LINUX_AUTOSTART, enabled).apply()
                },
                switchTestTag = "drive_linux_autostart_switch"
            )

            SettingsDivider()

            // Zorin OS / Ubuntu 24.04 commands
            CommandCopyBox(
                title = "Install & start (Zorin OS / Ubuntu 24.04)",
                command = LINUX_INSTALL_CMD,
                copyTestTag = "copy_linux_install_cmd",
                onCopy = { copyCommand("Install command", LINUX_INSTALL_CMD) }
            )

            CommandCopyBox(
                title = "Unmount & stop cleanly",
                command = LINUX_UNMOUNT_CMD,
                copyTestTag = "copy_linux_unmount_cmd",
                onCopy = { copyCommand("Unmount command", LINUX_UNMOUNT_CMD) }
            )

            NeumorphicButton(
                onClick = {
                    val autostartFlag = if (linuxAutostart) " --autostart" else ""
                    copyCommand(
                        "Configured command",
                        "$LINUX_INSTALL_CMD -s -- --cache-gb $cacheLimitGb$autostartFlag"
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("copy_configured_linux_cmd")
            ) {
                Text(
                    text = "Copy Custom Mount Command ($cacheLimitGb GB cache)",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun CommandCopyBox(
    title: String,
    command: String,
    copyTestTag: String,
    onCopy: () -> Unit
) {
    val neu = LocalNeumorphicColors.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Terminal,
                    contentDescription = null,
                    tint = neu.waterPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onCopy,
                modifier = Modifier.testTag(copyTestTag)
            ) {
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = "Copy $title",
                    tint = neu.waterPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .neumorphicPressed(cornerRadius = 10.dp)
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                text = command,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
