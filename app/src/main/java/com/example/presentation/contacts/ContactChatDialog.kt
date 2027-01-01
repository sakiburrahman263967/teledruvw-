package com.example.presentation.contacts

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.domain.model.ContactChatMessage
import com.example.presentation.ui.components.NeumorphicButton
import com.example.presentation.ui.components.NeumorphicCard
import com.example.presentation.ui.components.NeumorphicIconButton
import com.example.presentation.ui.components.NeumorphicTextField
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.util.VCardHelper
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private sealed class ChatListEntry(val key: String) {
    data class DateHeader(val label: String, val dayKey: String) : ChatListEntry("date_$dayKey")
    data class Message(val item: ContactChatMessage) : ChatListEntry("msg_${item.id}")
}

@Composable
fun ContactChatDialog(
    chatState: ContactChatState,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onSendMessage: (String, () -> Unit) -> Unit,
    onSendVoice: (String, Int, () -> Unit) -> Unit,
    onActionError: (String) -> Unit
) {
    val neu = LocalNeumorphicColors.current
    val context = LocalContext.current
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    // Voice recording state
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var activeAudioFile by remember { mutableStateOf<File?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var recordSeconds by remember { mutableIntStateOf(0) }
    var showCallSheet by remember { mutableStateOf(false) }

    fun releaseRecorder(deleteFile: Boolean) {
        val currentRecorder = recorder
        recorder = null
        if (currentRecorder != null) {
            runCatching { currentRecorder.stop() }
            runCatching { currentRecorder.release() }
        }
        isRecording = false
        recordSeconds = 0
        if (deleteFile) {
            activeAudioFile?.let { file -> runCatching { file.delete() } }
            activeAudioFile = null
        }
    }

    fun startRecording() {
        if (isRecording || chatState.chatId == null || chatState.isSending) return
        val voiceDir = File(context.cacheDir, "voice_notes").apply { mkdirs() }
        val useOpusOgg = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val ext = if (useOpusOgg) "ogg" else "m4a"
        val outFile = File(voiceDir, "voice_${System.currentTimeMillis()}.$ext")
        val mr = createMediaRecorder(context)
        try {
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            if (useOpusOgg) {
                mr.setOutputFormat(MediaRecorder.OutputFormat.OGG)
                mr.setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
            } else {
                mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            }
            mr.setAudioSamplingRate(16000)
            mr.setAudioEncodingBitRate(32000)
            mr.setOutputFile(outFile.absolutePath)
            mr.prepare()
            mr.start()
            recorder = mr
            activeAudioFile = outFile
            recordSeconds = 0
            isRecording = true
        } catch (err: Exception) {
            runCatching { mr.release() }
            runCatching { outFile.delete() }
            onActionError("Could not start microphone recording: ${err.message ?: "unavailable"}")
        }
    }

    fun stopAndSendRecording() {
        val file = activeAudioFile
        val duration = recordSeconds.coerceAtLeast(1)
        val currentRecorder = recorder
        recorder = null
        isRecording = false
        recordSeconds = 0
        if (currentRecorder == null || file == null) {
            onActionError("No active recording to send.")
            return
        }
        val stoppedOk = runCatching {
            currentRecorder.stop()
            true
        }.getOrDefault(false)
        runCatching { currentRecorder.release() }
        activeAudioFile = null
        if (!stoppedOk || !file.exists() || file.length() < 128L) {
            runCatching { file.delete() }
            onActionError("Recording was too short. Hold and speak briefly, then tap Send.")
            return
        }
        onSendVoice(file.absolutePath, duration) {}
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startRecording()
        } else {
            onActionError("Microphone permission is required to record voice messages.")
        }
    }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            while (isRecording) {
                delay(1000L)
                recordSeconds += 1
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            releaseRecorder(deleteFile = true)
        }
    }

    val entries = remember(chatState.messages) {
        buildChatEntries(chatState.messages)
    }

    LaunchedEffect(entries.size) {
        if (entries.isNotEmpty()) {
            listState.animateScrollToItem(entries.lastIndex)
        }
    }

    val canInteract = chatState.chatId != null && !chatState.isLoading && !chatState.isSending

    Dialog(
        onDismissRequest = {
            releaseRecorder(deleteFile = true)
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        NeumorphicCard(
            cornerRadius = 26.dp,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.86f)
                .testTag("contact_chat_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(neu.base)
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(neu.surfaceElevated.copy(alpha = 0.72f))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(neu.waterPrimary, neu.waterAccent))),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = chatState.contact.initial,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = chatState.contact.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = chatState.contact.phone,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    NeumorphicIconButton(
                        icon = Icons.Filled.Refresh,
                        contentDescription = "Refresh chat",
                        onClick = onRefresh,
                        modifier = Modifier.testTag("contact_chat_refresh")
                    )
                    NeumorphicIconButton(
                        icon = Icons.Filled.Videocam,
                        contentDescription = "Video call or screen share",
                        tint = neu.waterPrimary,
                        onClick = { showCallSheet = true },
                        modifier = Modifier.testTag("contact_chat_video_call")
                    )
                    NeumorphicIconButton(
                        icon = Icons.Filled.Call,
                        contentDescription = "Call contact",
                        tint = Color(0xFF1E9E89),
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(chatState.contact.phone)}"))
                                )
                            }.onFailure { onActionError("No dialer app available") }
                        }
                    )
                    NeumorphicIconButton(
                        icon = Icons.Filled.Close,
                        contentDescription = "Close chat",
                        onClick = {
                            releaseRecorder(deleteFile = true)
                            onDismiss()
                        },
                        modifier = Modifier.testTag("contact_chat_close")
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

                // Recessed Chat Canvas
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    neu.waterPrimary.copy(alpha = if (neu.isDark) 0.12f else 0.08f),
                                    neu.surfaceRecessed.copy(alpha = 0.9f),
                                    neu.waterAccent.copy(alpha = if (neu.isDark) 0.08f else 0.05f)
                                )
                            )
                        )
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                            shape = RoundedCornerShape(20.dp)
                        )
                ) {
                    when {
                        chatState.isLoading -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(32.dp),
                                    color = neu.waterPrimary,
                                    strokeWidth = 3.dp
                                )
                                Text(
                                    text = "Opening Telegram chat…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        chatState.notFoundOnTelegram -> {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ErrorOutline,
                                    contentDescription = null,
                                    tint = Color(0xFFFFB300),
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "Not found on Telegram",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "No Telegram account was found for ${chatState.contact.phone}. Use SMS or WhatsApp instead.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    NeumorphicButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(chatState.contact.phone)}"))
                                                )
                                            }.onFailure { onActionError("No SMS app available") }
                                        },
                                        accent = false
                                    ) {
                                        Icon(Icons.Filled.Sms, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("SMS")
                                    }
                                    NeumorphicButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW, Uri.parse(VCardHelper.buildWhatsAppUrl(chatState.contact.phone)))
                                                )
                                            }.onFailure { onActionError("Could not open WhatsApp") }
                                        },
                                        accent = true
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("WhatsApp", color = Color.White)
                                    }
                                }
                            }
                        }
                        chatState.errorMessage != null && chatState.messages.isEmpty() -> {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = chatState.errorMessage,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                NeumorphicButton(onClick = onRefresh, accent = true) {
                                    Text("Retry", color = Color.White)
                                }
                            }
                        }
                        entries.isEmpty() -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(CircleShape)
                                        .background(neu.waterPrimary.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = null,
                                        tint = neu.waterPrimary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Text(
                                    text = "No messages yet",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Send a message or tap the mic for a voice note.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        else -> {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(vertical = 12.dp)
                            ) {
                                items(entries, key = { it.key }) { entry ->
                                    when (entry) {
                                        is ChatListEntry.DateHeader -> DateSeparatorPill(entry.label)
                                        is ChatListEntry.Message -> ChatMessageBubble(entry.item)
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

                // Composer or Recording Bar
                if (isRecording) {
                    RecordingComposerBar(
                        seconds = recordSeconds,
                        onCancel = { releaseRecorder(deleteFile = true) },
                        onSend = { stopAndSendRecording() }
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(neu.surfaceElevated.copy(alpha = 0.55f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NeumorphicTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            placeholder = if (chatState.notFoundOnTelegram) {
                                "Telegram unavailable"
                            } else {
                                "Message ${chatState.contact.name}…"
                            },
                            enabled = canInteract,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("contact_chat_input")
                        )

                        if (draft.isNotBlank()) {
                            GradientActionCircleButton(
                                icon = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send message",
                                enabled = canInteract,
                                isBusy = chatState.isSending,
                                onClick = { onSendMessage(draft) { draft = "" } },
                                testTag = "contact_chat_send"
                            )
                        } else {
                            GradientActionCircleButton(
                                icon = Icons.Filled.Mic,
                                contentDescription = "Record voice message",
                                enabled = canInteract,
                                isBusy = chatState.isSending,
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        startRecording()
                                    } else {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                testTag = "contact_chat_mic"
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCallSheet) {
        val roomSlug = remember(chatState.contact.name) {
            chatState.contact.name.lowercase(Locale.US)
                .replace(Regex("[^a-z0-9]+"), "")
                .take(14)
                .ifBlank { "call" }
        }
        val roomUrl = remember(showCallSheet) {
            "https://meet.jit.si/Teledruvw-$roomSlug-${(System.currentTimeMillis() % 100000).toString(36)}"
        }
        AlertDialog(
            onDismissRequest = { showCallSheet = false },
            containerColor = neu.base,
            title = {
                Text(
                    text = "Video Call & Screen Share",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Start a live 2-way WebRTC video/screen-share room (meet.jit.si) and send the invite to ${chatState.contact.name}, or open the native Telegram app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    NeumorphicButton(
                        onClick = {
                            if (chatState.chatId != null) {
                                onSendMessage("Video call & screen share invite:\n$roomUrl") {}
                            }
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(roomUrl)))
                            }.onFailure { onActionError("Could not open browser for video call") }
                            showCallSheet = false
                        },
                        accent = true,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Videocam, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Start Video Call & Invite", color = Color.White)
                    }
                    NeumorphicButton(
                        onClick = {
                            if (chatState.chatId != null) {
                                onSendMessage("Screen share room invite:\n$roomUrl") {}
                            }
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(roomUrl)))
                            }.onFailure { onActionError("Could not open browser for screen share") }
                            showCallSheet = false
                        },
                        accent = false,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.ScreenShare, contentDescription = null, tint = neu.waterPrimary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Live Screen Share Room")
                    }
                    NeumorphicButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(VCardHelper.buildTelegramUrl(chatState.contact.phone)))
                                )
                            }.onFailure { onActionError("Telegram app is not installed") }
                            showCallSheet = false
                        },
                        accent = false,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.OpenInNew, contentDescription = null, tint = Color(0xFF26A5E4), modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open in Telegram App")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCallSheet = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun RecordingComposerBar(
    seconds: Int,
    onCancel: () -> Unit,
    onSend: () -> Unit
) {
    val neu = LocalNeumorphicColors.current
    val pulseTransition = rememberInfiniteTransition(label = "rec_pulse")
    val dotAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rec_dot_alpha"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(neu.surfaceElevated.copy(alpha = 0.72f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        NeumorphicIconButton(
            icon = Icons.Filled.Delete,
            contentDescription = "Cancel voice recording",
            tint = MaterialTheme.colorScheme.error,
            onClick = onCancel,
            modifier = Modifier.testTag("contact_chat_rec_cancel")
        )

        Row(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFFEF4444).copy(alpha = if (neu.isDark) 0.18f else 0.10f))
                .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.35f), RoundedCornerShape(24.dp))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .alpha(dotAlpha)
                    .clip(CircleShape)
                    .background(Color(0xFFEF4444))
            )
            Text(
                text = "Recording ${formatDuration(seconds)}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFEF4444),
                modifier = Modifier.weight(1f)
            )
            AnimatedWaveBars(tint = Color(0xFFEF4444))
        }

        GradientActionCircleButton(
            icon = Icons.AutoMirrored.Filled.Send,
            contentDescription = "Send voice message",
            enabled = true,
            isBusy = false,
            onClick = onSend,
            testTag = "contact_chat_rec_send"
        )
    }
}

@Composable
private fun AnimatedWaveBars(tint: Color) {
    val transition = rememberInfiniteTransition(label = "wave")
    val bars = listOf(0.45f, 0.9f, 0.6f, 1f, 0.5f)
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        bars.forEachIndexed { idx, peak ->
            val scale by transition.animateFloat(
                initialValue = 0.35f,
                targetValue = peak,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 360 + idx * 90),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "bar_$idx"
            )
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height((18f * scale).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(tint)
            )
        }
    }
}

@Composable
private fun GradientActionCircleButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    isBusy: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val neu = LocalNeumorphicColors.current
    val bgBrush = if (enabled) {
        Brush.linearGradient(listOf(neu.waterPrimary, neu.waterAccent))
    } else {
        Brush.linearGradient(
            listOf(
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f),
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
            )
        )
    }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(bgBrush)
            .clickable(enabled = enabled && !isBusy, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        if (isBusy) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = Color.White
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun DateSeparatorPill(label: String) {
    val neu = LocalNeumorphicColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(99.dp),
            color = neu.surfaceElevated.copy(alpha = 0.92f),
            tonalElevation = 1.dp,
            shadowElevation = 1.dp
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun ChatMessageBubble(message: ContactChatMessage) {
    val neu = LocalNeumorphicColors.current
    val timeText = remember(message.dateMillis) {
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(message.dateMillis))
    }
    val hasAttachment = !message.mediaKind.isNullOrBlank() || !message.mediaLabel.isNullOrBlank()

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (message.isOutgoing) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 278.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (message.isOutgoing) 18.dp else 5.dp,
                        bottomEnd = if (message.isOutgoing) 5.dp else 18.dp
                    )
                )
                .background(
                    if (message.isOutgoing) {
                        Brush.linearGradient(listOf(neu.waterPrimary, neu.waterAccent))
                    } else {
                        Brush.linearGradient(listOf(neu.surfaceElevated, neu.base))
                    }
                )
                .border(
                    width = 1.dp,
                    color = if (message.isOutgoing) {
                        Color.White.copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                    },
                    shape = RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (message.isOutgoing) 18.dp else 5.dp,
                        bottomEnd = if (message.isOutgoing) 5.dp else 18.dp
                    )
                )
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (hasAttachment) {
                ChatAttachmentCard(message = message)
            }
            if (message.text.isNotBlank()) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (message.isOutgoing) Color.White else MaterialTheme.colorScheme.onSurface
                )
            }
            Row(
                modifier = Modifier.align(Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (message.isOutgoing) {
                        Color.White.copy(alpha = 0.78f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                if (message.isOutgoing) {
                    Icon(
                        imageVector = Icons.Filled.DoneAll,
                        contentDescription = "Sent",
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatAttachmentCard(message: ContactChatMessage) {
    val neu = LocalNeumorphicColors.current
    val icon = when (message.mediaKind) {
        "photo" -> Icons.Filled.Image
        "video" -> Icons.Filled.Videocam
        "audio" -> Icons.Filled.MusicNote
        "voice" -> Icons.Filled.Mic
        "contact" -> Icons.Filled.Person
        "location" -> Icons.Filled.LocationOn
        else -> Icons.AutoMirrored.Filled.InsertDriveFile
    }
    val title = message.mediaName?.takeIf { it.isNotBlank() }
        ?: message.mediaLabel?.takeIf { it.isNotBlank() }
        ?: "Attachment"
    val metaParts = buildList {
        if (message.durationSec > 0) add(formatDuration(message.durationSec))
        if (message.mediaSize > 0L) add(formatBytes(message.mediaSize))
    }
    val metaText = metaParts.joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (message.isOutgoing) {
                    Color.White.copy(alpha = 0.16f)
                } else {
                    neu.waterPrimary.copy(alpha = 0.10f)
                }
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (message.isOutgoing) Color.White.copy(alpha = 0.24f) else neu.waterPrimary
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (message.isOutgoing) Color.White else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (metaText.isNotEmpty()) {
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (message.isOutgoing) {
                        Color.White.copy(alpha = 0.8f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

private fun buildChatEntries(messages: List<ContactChatMessage>): List<ChatListEntry> {
    val result = mutableListOf<ChatListEntry>()
    val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val labelFmt = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
    val sameYearFmt = SimpleDateFormat("MMM d", Locale.getDefault())
    val today = Calendar.getInstance()
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    val todayKey = dayFmt.format(today.time)
    val yesterdayKey = dayFmt.format(yesterday.time)
    val currentYear = today.get(Calendar.YEAR)

    var lastDayKey = ""
    for (msg in messages) {
        val date = Date(msg.dateMillis)
        val key = dayFmt.format(date)
        if (key != lastDayKey) {
            lastDayKey = key
            val msgCal = Calendar.getInstance().apply { time = date }
            val label = when (key) {
                todayKey -> "Today"
                yesterdayKey -> "Yesterday"
                else -> if (msgCal.get(Calendar.YEAR) == currentYear) {
                    sameYearFmt.format(date)
                } else {
                    labelFmt.format(date)
                }
            }
            result.add(ChatListEntry.DateHeader(label = label, dayKey = key))
        }
        result.add(ChatListEntry.Message(msg))
    }
    return result
}

private fun createMediaRecorder(context: Context): MediaRecorder {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        MediaRecorder(context)
    } else {
        @Suppress("DEPRECATION")
        MediaRecorder()
    }
}

private fun formatDuration(totalSeconds: Int): String {
    val secs = totalSeconds.coerceAtLeast(0)
    val m = secs / 60
    val s = secs % 60
    return String.format(Locale.US, "%d:%02d", m, s)
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
