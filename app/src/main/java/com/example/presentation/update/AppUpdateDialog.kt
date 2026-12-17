package com.example.presentation.update

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.update.AppUpdateInfo
import com.example.data.update.AppUpdateState
import com.example.data.update.AppUpdateStatus
import com.example.presentation.ui.components.NeumorphicButton
import com.example.presentation.ui.components.NeumorphicCard
import com.example.presentation.ui.components.neumorphicPressed
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.presentation.ui.theme.TeledruvwPalette
import com.example.util.Formatters

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppUpdateDialog(
    state: AppUpdateState,
    onDownload: (AppUpdateInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallApk: (String) -> Unit,
    onOpenInstallSettings: () -> Unit,
    onOpenGitHub: (String?) -> Unit,
    onSkipVersion: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val neu = LocalNeumorphicColors.current
    val accent = if (neu.isDark) neu.waterAccent else neu.waterPrimary
    val status = state.status
    val info: AppUpdateInfo? = when (status) {
        is AppUpdateStatus.Available -> status.info
        is AppUpdateStatus.Downloading -> status.info
        is AppUpdateStatus.ReadyToInstall -> status.info
        is AppUpdateStatus.Error -> status.info ?: state.latestInfo
        else -> state.latestInfo
    }
    if (info == null && status !is AppUpdateStatus.Error) return

    val currentVer = state.currentVersion.removePrefix("v").removePrefix("V")
    val isDownloading = status is AppUpdateStatus.Downloading

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = !isDownloading,
            dismissOnClickOutside = !isDownloading,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            NeumorphicCard(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .testTag("app_update_dialog"),
                cornerRadius = 26.dp,
                contentPadding = PaddingValues(22.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Header badge icon
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(listOf(neu.waterPrimary, neu.waterAccent))
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when (status) {
                                is AppUpdateStatus.ReadyToInstall -> Icons.Filled.InstallMobile
                                is AppUpdateStatus.Error -> Icons.Filled.ErrorOutline
                                else -> Icons.Filled.SystemUpdateAlt
                            },
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    // Title & version transition
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = when (status) {
                                is AppUpdateStatus.Downloading -> stringResource(R.string.update_downloading_title)
                                is AppUpdateStatus.ReadyToInstall -> stringResource(R.string.update_ready_title)
                                is AppUpdateStatus.Error -> stringResource(R.string.update_error_title)
                                else -> stringResource(R.string.update_available_title)
                            },
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )

                        if (info != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(accent.copy(alpha = 0.14f))
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "v$currentVer",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = info.tagName,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = accent
                                )
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (info.publishedDate.isNotBlank()) {
                                    Text(
                                        text = info.publishedDate,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (info.apkSizeBytes > 0L) {
                                    val prefix = if (info.publishedDate.isNotBlank()) "• " else ""
                                    Text(
                                        text = "$prefix${Formatters.formatBytes(info.apkSizeBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // Scrollable "What's New" feature list
                    if (info != null) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .neumorphicPressed(cornerRadius = 18.dp)
                                .padding(14.dp)
                                .testTag("update_whats_new_card"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.update_whats_new).uppercase(),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = accent
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (info.highlights.isNotEmpty()) {
                                    info.highlights.forEach { bullet ->
                                        Row(
                                            verticalAlignment = Alignment.Top,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.CheckCircle,
                                                contentDescription = null,
                                                tint = accent,
                                                modifier = Modifier
                                                    .padding(top = 2.dp)
                                                    .size(16.dp)
                                            )
                                            Text(
                                                text = bullet,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                } else {
                                    Text(
                                        text = stringResource(R.string.update_no_notes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // Status-specific progress & action buttons
                    when (status) {
                        is AppUpdateStatus.Downloading -> {
                            val pct = (status.progress * 100f).toInt().coerceIn(0, 100)
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (status.totalBytes > 0L) {
                                    LinearProgressIndicator(
                                        progress = { status.progress },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(RoundedCornerShape(4.dp)),
                                        color = accent,
                                        trackColor = accent.copy(alpha = 0.2f)
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(RoundedCornerShape(4.dp)),
                                        color = accent,
                                        trackColor = accent.copy(alpha = 0.2f)
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (status.totalBytes > 0L) {
                                            "${Formatters.formatBytes(status.bytesDownloaded)} / ${Formatters.formatBytes(status.totalBytes)}"
                                        } else {
                                            Formatters.formatBytes(status.bytesDownloaded)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "$pct%",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = accent
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onDismiss,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("update_hide_button")
                                ) {
                                    Text(stringResource(R.string.update_hide))
                                }
                                OutlinedButton(
                                    onClick = onCancelDownload,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("update_cancel_download_button")
                                ) {
                                    Text(stringResource(R.string.common_cancel), color = TeledruvwPalette.ErrorCoral)
                                }
                            }
                        }

                        is AppUpdateStatus.ReadyToInstall -> {
                            if (status.needsInstallPermission) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(TeledruvwPalette.WarningAmber.copy(alpha = 0.14f))
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Security,
                                        contentDescription = null,
                                        tint = TeledruvwPalette.WarningAmber,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.update_permission_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                NeumorphicButton(
                                    onClick = onOpenInstallSettings,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("update_allow_install_button")
                                ) {
                                    Icon(Icons.Filled.Security, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.update_allow_and_install), color = Color.White)
                                }
                            } else {
                                NeumorphicButton(
                                    onClick = { onInstallApk(status.apkPath) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("update_install_now_button")
                                ) {
                                    Icon(Icons.Filled.InstallMobile, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.update_install_now), color = Color.White)
                                }
                            }
                            TextButton(
                                onClick = onDismiss,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text(stringResource(R.string.update_later))
                            }
                        }

                        is AppUpdateStatus.Error -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(TeledruvwPalette.ErrorCoral.copy(alpha = 0.14f))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ErrorOutline,
                                    contentDescription = null,
                                    tint = TeledruvwPalette.ErrorCoral,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = status.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (info != null && !info.apkDownloadUrl.isNullOrBlank()) {
                                NeumorphicButton(
                                    onClick = { onDownload(info) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("update_retry_button")
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.common_retry), color = Color.White)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                TextButton(
                                    onClick = { onOpenGitHub(info?.htmlUrl) },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.update_view_github))
                                }
                                TextButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text(stringResource(R.string.common_close))
                                }
                            }
                        }

                        else -> {
                            if (info != null) {
                                if (!info.apkDownloadUrl.isNullOrBlank()) {
                                    NeumorphicButton(
                                        onClick = { onDownload(info) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("update_now_button")
                                    ) {
                                        Icon(Icons.Filled.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(stringResource(R.string.update_now), color = Color.White)
                                    }
                                } else {
                                    NeumorphicButton(
                                        onClick = { onOpenGitHub(info.htmlUrl) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("update_open_github_primary_button")
                                    ) {
                                        Icon(Icons.Filled.OpenInNew, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(stringResource(R.string.update_view_github), color = Color.White)
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = { onSkipVersion(info.tagName) },
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("update_skip_button")
                                    ) {
                                        Text(
                                            text = stringResource(R.string.update_skip),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(
                                        onClick = { onOpenGitHub(info.htmlUrl) },
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("update_github_button")
                                    ) {
                                        Text(stringResource(R.string.credits_label_github))
                                    }
                                    TextButton(
                                        onClick = onDismiss,
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("update_later_button")
                                    ) {
                                        Text(stringResource(R.string.update_later))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
