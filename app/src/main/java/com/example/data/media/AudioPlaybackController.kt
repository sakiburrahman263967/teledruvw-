package com.example.data.media

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.example.data.tdlib.TdLibManager
import com.example.domain.model.CloudFile
import com.example.domain.model.FileTransferState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

enum class AudioRepeatMode {
    OFF,
    ALL,
    ONE
}

data class AudioPlaybackState(
    val currentFile: CloudFile? = null,
    val queue: List<CloudFile> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val repeatMode: AudioRepeatMode = AudioRepeatMode.OFF,
    val isMuted: Boolean = false,
    val isStreaming: Boolean = false,
    val errorMessage: String? = null,
    val isSheetExpanded: Boolean = false
) {
    val hasActiveTrack: Boolean get() = currentFile != null
    val hasNext: Boolean get() = queue.isNotEmpty() && (currentIndex in 0 until queue.lastIndex || repeatMode == AudioRepeatMode.ALL)
    val hasPrevious: Boolean get() = queue.isNotEmpty() && (currentIndex > 0 || repeatMode == AudioRepeatMode.ALL)
}

/**
 * Singleton Media3 ExoPlayer controller dedicated to in-app audio & voice-note playback.
 * Supports progressive streaming directly from TDLib via [TdFileDataSourceFactory] as well as
 * instant local playback for downloaded files, with proper Android media AudioAttributes,
 * automatic audio focus handling, becoming-noisy pause, queue navigation, speed & repeat modes.
 */
@OptIn(UnstableApi::class)
@Singleton
class AudioPlaybackController @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val tdLibManager: TdLibManager
) {
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(AudioPlaybackState())
    val state: StateFlow<AudioPlaybackState> = _state.asStateFlow()

    val streamMetrics = tdLibManager.streamMetrics

    private var player: ExoPlayer? = null
    private var positionTickerJob: Job? = null
    private var activeStreamSession: Pair<Long, Int>? = null

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val p = player ?: return
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    _state.update {
                        it.copy(
                            isBuffering = true,
                            durationMs = p.duration.coerceAtLeast(0L).takeIf { d -> d > 0L } ?: it.durationMs
                        )
                    }
                    startPositionTicker()
                }
                Player.STATE_READY -> {
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            errorMessage = null,
                            durationMs = p.duration.coerceAtLeast(0L),
                            positionMs = p.currentPosition.coerceAtLeast(0L),
                            bufferedPositionMs = p.bufferedPosition.coerceAtLeast(0L)
                        )
                    }
                    if (p.isPlaying) startPositionTicker()
                }
                Player.STATE_ENDED -> {
                    handleTrackEnded()
                }
                Player.STATE_IDLE -> {
                    _state.update { it.copy(isBuffering = false, isPlaying = false) }
                    stopPositionTicker()
                }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                startPositionTicker()
            } else if (!_state.value.isBuffering) {
                stopPositionTicker()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val fileName = _state.value.currentFile?.name ?: "audio"
            Log.e(TAG, "Audio playback error for $fileName: ${error.errorCodeName}", error)
            stopPositionTicker()
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = buildAudioErrorMessage(fileName, error)
                )
            }
        }
    }

    private fun getOrCreatePlayer(): ExoPlayer {
        val existing = player
        if (existing != null) return existing

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 60_000,
                /* bufferForPlaybackMs = */ 1_500,
                /* bufferForPlaybackAfterRebufferMs = */ 3_000
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        return ExoPlayer.Builder(appContext)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { created ->
                created.addListener(playerListener)
                created.setPlaybackSpeed(_state.value.playbackSpeed)
                created.volume = if (_state.value.isMuted) 0f else 1f
                player = created
            }
    }

    fun play(
        file: CloudFile,
        queue: List<CloudFile> = listOf(file),
        expandSheet: Boolean = true
    ) {
        mainScope.launch {
            val normalizedQueue = queue.ifEmpty { listOf(file) }
            val index = normalizedQueue.indexOfFirst {
                it.accountId == file.accountId && it.chatId == file.chatId && it.messageId == file.messageId
            }.let { idx -> if (idx >= 0) idx else 0 }

            val current = _state.value.currentFile
            val isSameTrack = current != null &&
                current.accountId == file.accountId &&
                current.chatId == file.chatId &&
                current.messageId == file.messageId &&
                _state.value.errorMessage == null &&
                player != null

            if (isSameTrack) {
                val p = player ?: return@launch
                if (!p.isPlaying) {
                    if (p.playbackState == Player.STATE_ENDED) {
                        p.seekTo(0L)
                    }
                    p.playWhenReady = true
                    p.play()
                }
                _state.update {
                    it.copy(
                        queue = normalizedQueue,
                        currentIndex = index,
                        isSheetExpanded = expandSheet || it.isSheetExpanded
                    )
                }
                return@launch
            }

            startTrackInternal(
                file = file,
                queue = normalizedQueue,
                index = index,
                expandSheet = expandSheet || _state.value.isSheetExpanded
            )
        }
    }

    private fun startTrackInternal(
        file: CloudFile,
        queue: List<CloudFile>,
        index: Int,
        expandSheet: Boolean
    ) {
        val localFile = file.localPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
        val isFullyLocal = localFile != null && file.state == FileTransferState.DOWNLOADED

        val prevStream = activeStreamSession
        if (prevStream != null && prevStream.second != file.fileId) {
            ioScope.launch { tdLibManager.endVideoStreaming(prevStream.first, prevStream.second) }
            activeStreamSession = null
        }

        val isStreaming = !isFullyLocal && file.fileId > 0
        if (isStreaming) {
            val session = file.accountId to file.fileId
            if (activeStreamSession != session) {
                activeStreamSession = session
                ioScope.launch { tdLibManager.beginVideoStreaming(file.accountId, file.fileId) }
            }
        } else if (prevStream != null) {
            ioScope.launch { tdLibManager.endVideoStreaming(prevStream.first, prevStream.second) }
            activeStreamSession = null
        }

        _state.update {
            it.copy(
                currentFile = file,
                queue = queue,
                currentIndex = index,
                isPlaying = false,
                isBuffering = true,
                positionMs = 0L,
                bufferedPositionMs = 0L,
                durationMs = 0L,
                isStreaming = isStreaming,
                errorMessage = null,
                isSheetExpanded = expandSheet
            )
        }

        val p = getOrCreatePlayer()
        p.stop()
        p.clearMediaItems()

        if (isFullyLocal && localFile != null) {
            p.setMediaItem(MediaItem.fromUri(Uri.fromFile(localFile)))
        } else if (file.fileId > 0) {
            val dataSourceFactory = TdFileDataSourceFactory(tdLibManager, file.accountId)
            val streamUri = TdFileDataSourceFactory.buildStreamUri(
                accountId = file.accountId,
                fileId = file.fileId,
                totalSize = file.size
            )
            val mediaSource = ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(MediaItem.fromUri(streamUri))
            p.setMediaSource(mediaSource)
        } else {
            _state.update {
                it.copy(
                    isBuffering = false,
                    errorMessage = "Audio file is unavailable for playback."
                )
            }
            return
        }

        p.setPlaybackSpeed(_state.value.playbackSpeed)
        p.volume = if (_state.value.isMuted) 0f else 1f
        p.prepare()
        p.playWhenReady = true
        startPositionTicker()
    }

    fun togglePlayPause() {
        mainScope.launch {
            val s = _state.value
            val current = s.currentFile ?: return@launch
            if (s.errorMessage != null) {
                retry()
                return@launch
            }
            val p = player ?: run {
                startTrackInternal(current, s.queue, s.currentIndex, s.isSheetExpanded)
                return@launch
            }
            if (p.isPlaying) {
                p.pause()
            } else {
                if (p.playbackState == Player.STATE_ENDED) {
                    p.seekTo(0L)
                }
                p.playWhenReady = true
                p.play()
            }
        }
    }

    fun pause() {
        mainScope.launch {
            player?.let { p ->
                p.playWhenReady = false
                if (p.isPlaying) p.pause()
            }
        }
    }

    fun seekTo(positionMs: Long) {
        mainScope.launch {
            val p = player ?: return@launch
            val duration = p.duration.takeIf { it > 0L } ?: _state.value.durationMs
            val target = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
            p.seekTo(target)
            _state.update { it.copy(positionMs = target) }
        }
    }

    fun seekBy(deltaMs: Long) {
        mainScope.launch {
            val p = player ?: return@launch
            seekTo(p.currentPosition + deltaMs)
        }
    }

    fun skipNext() {
        mainScope.launch {
            val s = _state.value
            if (s.queue.isEmpty()) return@launch
            val nextIdx = when {
                s.currentIndex in 0 until s.queue.lastIndex -> s.currentIndex + 1
                s.repeatMode == AudioRepeatMode.ALL -> 0
                else -> return@launch
            }
            startTrackInternal(s.queue[nextIdx], s.queue, nextIdx, s.isSheetExpanded)
        }
    }

    fun skipPrevious() {
        mainScope.launch {
            val s = _state.value
            if (s.queue.isEmpty()) return@launch
            val p = player
            if (p != null && p.currentPosition > 3_500L) {
                p.seekTo(0L)
                _state.update { it.copy(positionMs = 0L) }
                return@launch
            }
            val prevIdx = when {
                s.currentIndex > 0 -> s.currentIndex - 1
                s.repeatMode == AudioRepeatMode.ALL -> s.queue.lastIndex
                else -> {
                    p?.seekTo(0L)
                    _state.update { it.copy(positionMs = 0L) }
                    return@launch
                }
            }
            startTrackInternal(s.queue[prevIdx], s.queue, prevIdx, s.isSheetExpanded)
        }
    }

    fun cyclePlaybackSpeed() {
        mainScope.launch {
            val current = _state.value.playbackSpeed
            val idx = SPEED_OPTIONS.indexOfFirst { kotlin.math.abs(it - current) < 0.01f }
            val next = SPEED_OPTIONS[(idx + 1) % SPEED_OPTIONS.size]
            player?.setPlaybackSpeed(next)
            _state.update { it.copy(playbackSpeed = next) }
        }
    }

    fun cycleRepeatMode() {
        mainScope.launch {
            val next = when (_state.value.repeatMode) {
                AudioRepeatMode.OFF -> AudioRepeatMode.ALL
                AudioRepeatMode.ALL -> AudioRepeatMode.ONE
                AudioRepeatMode.ONE -> AudioRepeatMode.OFF
            }
            _state.update { it.copy(repeatMode = next) }
        }
    }

    fun toggleMute() {
        mainScope.launch {
            val nextMuted = !_state.value.isMuted
            player?.volume = if (nextMuted) 0f else 1f
            _state.update { it.copy(isMuted = nextMuted) }
        }
    }

    fun retry() {
        mainScope.launch {
            val s = _state.value
            val current = s.currentFile ?: return@launch
            startTrackInternal(current, s.queue, s.currentIndex, s.isSheetExpanded)
        }
    }

    fun setSheetExpanded(expanded: Boolean) {
        _state.update { it.copy(isSheetExpanded = expanded) }
    }

    fun stopAndDismiss() {
        mainScope.launch {
            stopPositionTicker()
            player?.let { p ->
                p.removeListener(playerListener)
                p.release()
            }
            player = null
            val stream = activeStreamSession
            activeStreamSession = null
            if (stream != null) {
                ioScope.launch { tdLibManager.endVideoStreaming(stream.first, stream.second) }
            }
            _state.value = AudioPlaybackState(
                playbackSpeed = _state.value.playbackSpeed,
                repeatMode = _state.value.repeatMode
            )
        }
    }

    private fun handleTrackEnded() {
        val s = _state.value
        val p = player
        when (s.repeatMode) {
            AudioRepeatMode.ONE -> {
                p?.seekTo(0L)
                p?.playWhenReady = true
                p?.play()
            }
            AudioRepeatMode.ALL -> {
                if (s.queue.isNotEmpty()) {
                    val nextIdx = (s.currentIndex + 1) % s.queue.size
                    startTrackInternal(s.queue[nextIdx], s.queue, nextIdx, s.isSheetExpanded)
                }
            }
            AudioRepeatMode.OFF -> {
                if (s.currentIndex in 0 until s.queue.lastIndex) {
                    val nextIdx = s.currentIndex + 1
                    startTrackInternal(s.queue[nextIdx], s.queue, nextIdx, s.isSheetExpanded)
                } else {
                    stopPositionTicker()
                    val endPos = p?.duration?.coerceAtLeast(0L) ?: s.durationMs
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            isBuffering = false,
                            positionMs = endPos
                        )
                    }
                }
            }
        }
    }

    private fun startPositionTicker() {
        if (positionTickerJob?.isActive == true) return
        positionTickerJob = mainScope.launch {
            while (isActive) {
                val p = player ?: break
                val dur = p.duration.coerceAtLeast(0L)
                val pos = p.currentPosition.coerceAtLeast(0L)
                val buf = p.bufferedPosition.coerceAtLeast(0L)
                _state.update {
                    it.copy(
                        positionMs = pos,
                        bufferedPositionMs = buf,
                        durationMs = if (dur > 0L) dur else it.durationMs
                    )
                }
                delay(300L)
            }
        }
    }

    private fun stopPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = null
    }

    private fun buildAudioErrorMessage(fileName: String, error: PlaybackException): String {
        val ext = fileName.substringAfterLast('.', "").uppercase()
        return when {
            ext in setOf("WMA", "RA", "RM") ||
                error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                "Audio format .$ext isn't supported natively. Try opening \"$fileName\" with an external player."
            else ->
                "Couldn't play \"$fileName\" (${error.errorCodeName}). Tap Retry."
        }
    }

    companion object {
        private const val TAG = "AudioPlayer"
        val SPEED_OPTIONS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    }
}
