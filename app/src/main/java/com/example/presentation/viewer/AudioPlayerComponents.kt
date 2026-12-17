package com.example.presentation.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Stream
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.media.AudioPlaybackState
import com.example.data.media.AudioRepeatMode
import com.example.data.tdlib.StreamMetrics
import com.example.domain.model.CloudFile
import com.example.domain.model.FileTransferState
import com.example.presentation.ui.components.NeumorphicCard
import com.example.presentation.ui.components.NeumorphicChip
import com.example.presentation.ui.components.NeumorphicIconButton
import com.example.presentation.ui.components.neumorphicPressed
import com.example.presentation.ui.components.neumorphicRaised
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.presentation.ui.theme.TeledruvwPalette
import com.example.util.Formatters
import java.io.File
import java.util.Locale

@Composable
fun AudioMiniPlayer(
    visible: Boolean,
    state: AudioPlaybackState,
    streamMetrics: StreamMetrics?,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val neu = LocalNeumorphicColors.current
    val accent = if (neu.isDark) neu.waterAccent else neu.waterPrimary

    AnimatedVisibility(
        visible = visible && state.hasActiveTrack,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = modifier
    ) {
        val file = state.currentFile ?: return@AnimatedVisibility
        val progress = if (state.durationMs > 0L) {
            (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val subtitle = when {
            state.errorMessage != null -> stringResource(R.string.audio_tap_to_retry)
            state.isBuffering && state.isStreaming -> {
                val speed = streamMetrics?.speedBytesPerSec ?: 0L
                if (speed > 0L) "Buffering • ${Formatters.formatSpeed(speed)}" else stringResource(R.string.audio_buffering)
            }
            state.isBuffering -> stringResource(R.string.audio_loading)
            state.durationMs > 0L ->
                "${Formatters.formatDuration(state.positionMs)} / ${Formatters.formatDuration(state.durationMs)}"
            else -> if (state.isStreaming) stringResource(R.string.audio_streaming) else Formatters.formatBytes(file.size)
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            NeumorphicCard(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .testTag("audio_mini_player"),
                cornerRadius = 20.dp,
                onClick = onExpand,
                contentPadding = PaddingValues(0.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (state.isBuffering && state.errorMessage == null && state.durationMs <= 0L) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp),
                            color = accent,
                            trackColor = accent.copy(alpha = 0.16f)
                        )
                    } else {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp),
                            color = if (state.errorMessage != null) TeledruvwPalette.ErrorCoral else accent,
                            trackColor = accent.copy(alpha = 0.16f)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AudioArtworkThumb(
                            file = file,
                            isPlaying = state.isPlaying,
                            sizeDp = 42
                        )

                        Spacer(modifier = Modifier.width(10.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = file.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (state.errorMessage != null) {
                                    TeledruvwPalette.ErrorCoral
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        IconButton(
                            onClick = onTogglePlayPause,
                            modifier = Modifier.testTag("audio_mini_play_pause_button")
                        ) {
                            if (state.isBuffering && state.errorMessage == null) {
                                CircularProgressIndicator(
                                    color = accent,
                                    strokeWidth = 2.4.dp,
                                    modifier = Modifier.size(22.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = when {
                                        state.errorMessage != null -> Icons.Filled.Refresh
                                        state.isPlaying -> Icons.Filled.Pause
                                        else -> Icons.Filled.PlayArrow
                                    },
                                    contentDescription = if (state.isPlaying) {
                                        stringResource(R.string.audio_cd_pause)
                                    } else {
                                        stringResource(R.string.audio_cd_play)
                                    },
                                    tint = accent,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("audio_mini_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.audio_cd_close),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AudioPlayerSheet(
    state: AudioPlaybackState,
    streamMetrics: StreamMetrics?,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onRewind10: () -> Unit,
    onForward10: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onCycleSpeed: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleMute: () -> Unit,
    onRetry: () -> Unit,
    onDownload: (CloudFile) -> Unit,
    onOpenExternal: (CloudFile) -> Unit,
    onStop: () -> Unit
) {
    val file = state.currentFile ?: return
    val neu = LocalNeumorphicColors.current
    val accent = if (neu.isDark) neu.waterAccent else neu.waterPrimary
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var isScrubbing by remember(file.id) { mutableStateOf(false) }
    var scrubPositionMs by remember(file.id) { mutableFloatStateOf(state.positionMs.toFloat()) }

    LaunchedEffect(state.positionMs, isScrubbing) {
        if (!isScrubbing) {
            scrubPositionMs = state.positionMs.toFloat()
        }
    }

    val durationMs = state.durationMs.coerceAtLeast(0L)
    val sliderValue = if (durationMs > 0L) {
        scrubPositionMs.coerceIn(0f, durationMs.toFloat())
    } else {
        0f
    }
    val bufferedFraction = when {
        durationMs > 0L && state.bufferedPositionMs > 0L ->
            (state.bufferedPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        streamMetrics != null && maxOf(streamMetrics.totalBytes, file.size) > 0L ->
            (streamMetrics.downloadedBytes.toFloat() / maxOf(streamMetrics.totalBytes, file.size).toFloat()).coerceIn(0f, 1f)
        else -> 0f
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = neu.base
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp)
                .testTag("audio_player_sheet"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header with queue indicator and stop button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.audio_now_playing).uppercase(Locale.US),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = accent
                    )
                    if (state.queue.size > 1 && state.currentIndex >= 0) {
                        Text(
                            text = "Track ${state.currentIndex + 1} of ${state.queue.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onStop,
                    modifier = Modifier.testTag("audio_sheet_stop_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Stop,
                        contentDescription = stringResource(R.string.audio_cd_stop),
                        tint = TeledruvwPalette.ErrorCoral
                    )
                }
            }

            // Large neumorphic disc / album art
            Box(
                modifier = Modifier
                    .size(180.dp)
                    .neumorphicRaised(cornerRadius = 90.dp, shadowOffset = 6.dp, blurRadius = 14.dp)
                    .padding(14.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                neu.waterPrimary.copy(alpha = 0.24f),
                                neu.waterAccent.copy(alpha = 0.14f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                val thumbFile = file.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
                if (thumbFile != null) {
                    AsyncImage(
                        model = thumbFile,
                        contentDescription = file.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Filled.GraphicEq else Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(72.dp)
                    )
                }
            }

            // Title & metadata badges
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val ext = file.name.substringAfterLast('.', "").uppercase(Locale.US)
                    if (ext.isNotBlank() && ext.length <= 5) {
                        AudioMetaBadge(text = ext, tint = accent)
                    }
                    if (file.size > 0L) {
                        AudioMetaBadge(text = Formatters.formatBytes(file.size), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (file.state == FileTransferState.DOWNLOADED) {
                        AudioMetaBadge(
                            text = stringResource(R.string.audio_downloaded),
                            tint = TeledruvwPalette.SuccessTeal,
                            icon = Icons.Filled.CloudDone
                        )
                    } else if (state.isStreaming) {
                        val speed = streamMetrics?.speedBytesPerSec ?: 0L
                        val label = if (speed > 0L) "Streaming • ${Formatters.formatSpeed(speed)}" else stringResource(R.string.audio_streaming)
                        AudioMetaBadge(
                            text = label,
                            tint = accent,
                            icon = Icons.Filled.Stream
                        )
                    }
                }
            }

            // Error panel if playback failed
            if (state.errorMessage != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .neumorphicPressed(cornerRadius = 16.dp)
                        .padding(14.dp)
                        .testTag("audio_error_panel"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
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
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onRetry,
                            colors = ButtonDefaults.buttonColors(containerColor = neu.waterPrimary),
                            modifier = Modifier.testTag("audio_retry_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.common_retry))
                        }
                        OutlinedButton(
                            onClick = { onOpenExternal(file) },
                            modifier = Modifier.testTag("audio_error_external_button")
                        ) {
                            Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.audio_open_external))
                        }
                    }
                }
            }

            // Seek bar with buffered indicator overlay
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (bufferedFraction > 0f) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp)
                                .height(4.dp)
                        ) {
                            val trackHeight = size.height
                            drawRoundRect(
                                color = accent.copy(alpha = 0.28f),
                                topLeft = Offset.Zero,
                                size = Size(size.width * bufferedFraction, trackHeight),
                                cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                            )
                        }
                    }
                    Slider(
                        value = sliderValue,
                        onValueChange = { next ->
                            isScrubbing = true
                            scrubPositionMs = next
                        },
                        onValueChangeFinished = {
                            val target = scrubPositionMs.toLong()
                            isScrubbing = false
                            onSeekTo(target)
                        },
                        enabled = durationMs > 0L,
                        valueRange = 0f..durationMs.coerceAtLeast(1L).toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent,
                            inactiveTrackColor = neu.darkShadow.copy(alpha = if (neu.isDark) 0.45f else 0.25f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("audio_seek_slider")
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = Formatters.formatDuration(sliderValue.toLong()),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (state.isBuffering && durationMs <= 0L) {
                            stringResource(R.string.audio_buffering)
                        } else {
                            Formatters.formatDuration(durationMs)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Primary transport controls (all >= 48dp touch targets)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                NeumorphicIconButton(
                    icon = Icons.Filled.SkipPrevious,
                    contentDescription = stringResource(R.string.audio_cd_previous),
                    onClick = onSkipPrevious,
                    modifier = Modifier.testTag("audio_prev_button")
                )
                NeumorphicIconButton(
                    icon = Icons.Filled.Replay10,
                    contentDescription = stringResource(R.string.audio_cd_rewind_10),
                    onClick = onRewind10,
                    modifier = Modifier.testTag("audio_rewind_button")
                )

                // Large central Play/Pause button
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(66.dp)
                        .neumorphicRaised(
                            cornerRadius = 33.dp,
                            shadowOffset = 5.dp,
                            blurRadius = 11.dp,
                            backgroundColor = neu.waterPrimary
                        )
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(listOf(neu.waterPrimary, neu.waterAccent))
                        )
                        .clickable(
                            role = Role.Button,
                            onClick = onTogglePlayPause
                        )
                        .testTag("audio_sheet_play_pause_button"),
                    contentAlignment = Alignment.Center
                ) {
                    if (state.isBuffering && state.errorMessage == null) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(28.dp)
                        )
                    } else {
                        Icon(
                            imageVector = when {
                                state.errorMessage != null -> Icons.Filled.Refresh
                                state.isPlaying -> Icons.Filled.Pause
                                else -> Icons.Filled.PlayArrow
                            },
                            contentDescription = if (state.isPlaying) {
                                stringResource(R.string.audio_cd_pause)
                            } else {
                                stringResource(R.string.audio_cd_play)
                            },
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                NeumorphicIconButton(
                    icon = Icons.Filled.Forward10,
                    contentDescription = stringResource(R.string.audio_cd_forward_10),
                    onClick = onForward10,
                    modifier = Modifier.testTag("audio_forward_button")
                )
                NeumorphicIconButton(
                    icon = Icons.Filled.SkipNext,
                    contentDescription = stringResource(R.string.audio_cd_next),
                    onClick = onSkipNext,
                    modifier = Modifier.testTag("audio_next_button")
                )
            }

            // Secondary actions row: speed, repeat, mute, download, external app
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val speedLabel = if (state.playbackSpeed % 1.0f == 0f) {
                    "${state.playbackSpeed.toInt()}x"
                } else {
                    String.format(Locale.US, "%.2gx", state.playbackSpeed)
                }
                NeumorphicChip(
                    label = speedLabel,
                    selected = kotlin.math.abs(state.playbackSpeed - 1.0f) > 0.01f,
                    onClick = onCycleSpeed,
                    modifier = Modifier.testTag("audio_speed_button")
                )
                NeumorphicIconButton(
                    icon = when (state.repeatMode) {
                        AudioRepeatMode.ONE -> Icons.Filled.RepeatOne
                        else -> Icons.Filled.Repeat
                    },
                    contentDescription = stringResource(R.string.audio_cd_repeat),
                    active = state.repeatMode != AudioRepeatMode.OFF,
                    onClick = onCycleRepeat,
                    modifier = Modifier.testTag("audio_repeat_button")
                )
                NeumorphicIconButton(
                    icon = if (state.isMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                    contentDescription = stringResource(R.string.audio_cd_mute),
                    active = state.isMuted,
                    onClick = onToggleMute,
                    modifier = Modifier.testTag("audio_mute_button")
                )
                if (file.state != FileTransferState.DOWNLOADED) {
                    NeumorphicIconButton(
                        icon = Icons.Filled.Download,
                        contentDescription = stringResource(R.string.audio_cd_download),
                        onClick = { onDownload(file) },
                        modifier = Modifier.testTag("audio_download_button")
                    )
                }
                NeumorphicIconButton(
                    icon = Icons.Filled.OpenInNew,
                    contentDescription = stringResource(R.string.audio_open_external),
                    onClick = { onOpenExternal(file) },
                    modifier = Modifier.testTag("audio_external_button")
                )
            }

            if (state.isMuted) {
                Text(
                    text = stringResource(R.string.audio_muted_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = TeledruvwPalette.WarningAmber
                )
            }
        }
    }
}

@Composable
private fun AudioArtworkThumb(
    file: CloudFile,
    isPlaying: Boolean,
    sizeDp: Int
) {
    val neu = LocalNeumorphicColors.current
    val accent = if (neu.isDark) neu.waterAccent else neu.waterPrimary
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        val thumb = file.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
        if (thumb != null) {
            AsyncImage(
                model = thumb,
                contentDescription = file.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = if (isPlaying) Icons.Filled.GraphicEq else Icons.Filled.MusicNote,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun AudioMetaBadge(
    text: String,
    tint: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    val neu = LocalNeumorphicColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(neu.surfaceRecessed)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = tint
        )
    }
}
