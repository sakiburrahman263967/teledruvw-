package com.example.presentation.viewer

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.ui.PlayerView
import androidx.navigation.toRoute
import coil.compose.AsyncImage
import com.example.data.media.AudioPlaybackController
import com.example.data.media.TdFileDataSourceFactory
import com.example.data.prefs.UserPreferencesDataStore
import com.example.data.tdlib.StreamMetrics
import com.example.data.tdlib.TdLibManager
import com.example.domain.model.CloudFile
import com.example.domain.model.FileCategory
import com.example.domain.model.FileSortOption
import com.example.domain.model.FileTransferState
import com.example.domain.model.TransferItem
import com.example.domain.model.TransferState
import com.example.domain.repository.FileRepository
import com.example.domain.repository.TransferRepository
import com.example.presentation.navigation.MediaViewerRoute
import com.example.presentation.ui.theme.TeledruvwPalette
import com.example.util.FileExportHelper
import com.example.util.Formatters
import com.example.util.NetworkMonitor
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

data class VideoPlayerUiState(
    val isPreparing: Boolean = false,
    val isBuffering: Boolean = true,
    val isPlaying: Boolean = false,
    val errorMessage: String? = null
)

@OptIn(UnstableApi::class)
@HiltViewModel
class MediaViewerViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    savedStateHandle: SavedStateHandle,
    private val fileRepository: FileRepository,
    private val transferRepository: TransferRepository,
    val tdLibManager: TdLibManager,
    private val fileExportHelper: FileExportHelper,
    private val prefs: UserPreferencesDataStore,
    private val networkMonitor: NetworkMonitor,
    private val audioPlaybackController: AudioPlaybackController
) : ViewModel() {
    private val route = savedStateHandle.toRoute<MediaViewerRoute>()
    val initialMessageId: Long = route.messageId

    private val filterCategory: FileCategory =
        runCatching { FileCategory.valueOf(route.filterCategory) }.getOrDefault(FileCategory.ALL)
    private val sortOption: FileSortOption =
        runCatching { FileSortOption.valueOf(route.sortOption) }.getOrDefault(FileSortOption.DATE_DESC)
    private val searchQuery: String = route.searchQuery

    private val playbackPositions = ConcurrentHashMap<Long, Long>()
    private val retainedPlayers = ConcurrentHashMap<Long, ExoPlayer>()
    private val playerListeners = ConcurrentHashMap<Long, Player.Listener>()
    private val preparedKeys = ConcurrentHashMap<Long, String>()
    private val prepareJobs = ConcurrentHashMap<Long, Job>()
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var activeStreamSession: Pair<Long, Int>? = null

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _videoStates = MutableStateFlow<Map<Long, VideoPlayerUiState>>(emptyMap())
    val videoStates: StateFlow<Map<Long, VideoPlayerUiState>> = _videoStates.asStateFlow()

    val streamMetrics: StateFlow<Map<Int, StreamMetrics>> = tdLibManager.streamMetrics

    val mediaItems: StateFlow<List<CloudFile>> = fileRepository
        .observeFilesInFolder(route.accountId, route.chatId)
        .map { list ->
            val filtered = list.filter { file ->
                val isMedia = file.category == FileCategory.IMAGES || file.category == FileCategory.VIDEOS
                val matchesCat = when (filterCategory) {
                    FileCategory.IMAGES -> file.category == FileCategory.IMAGES
                    FileCategory.VIDEOS -> file.category == FileCategory.VIDEOS
                    else -> isMedia
                }
                val matchesQuery = searchQuery.isBlank() ||
                    file.name.contains(searchQuery.trim(), ignoreCase = true)
                matchesCat && matchesQuery
            }
            when (sortOption) {
                FileSortOption.DATE_DESC -> filtered.sortedByDescending { it.date }
                FileSortOption.DATE_ASC -> filtered.sortedBy { it.date }
                FileSortOption.NAME_ASC -> filtered.sortedBy { it.name.lowercase() }
                FileSortOption.NAME_DESC -> filtered.sortedByDescending { it.name.lowercase() }
                FileSortOption.SIZE_DESC -> filtered.sortedByDescending { it.size }
                FileSortOption.SIZE_ASC -> filtered.sortedBy { it.size }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeTransfers: StateFlow<Map<Int, TransferItem>> = transferRepository
        .observeTransfers()
        .map { transfers ->
            transfers.filter {
                it.accountId == route.accountId &&
                    it.chatId == route.chatId &&
                    (it.state == TransferState.RUNNING ||
                        it.state == TransferState.QUEUED ||
                        it.state == TransferState.PAUSED)
            }.associateBy { if (it.fileId != 0) it.fileId else it.messageId.toInt() }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    fun getOrCreatePlayer(file: CloudFile): ExoPlayer {
        val existing = retainedPlayers[file.messageId]
        if (existing != null) return existing

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 20_000,
                /* maxBufferMs = */ 120_000,
                /* bufferForPlaybackMs = */ 2_500,
                /* bufferForPlaybackAfterRebufferMs = */ 5_500
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val player = ExoPlayer.Builder(appContext)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                updateVideoState(file.messageId) { prev ->
                    prev.copy(
                        isBuffering = playbackState == Player.STATE_BUFFERING,
                        errorMessage = if (playbackState == Player.STATE_READY) null else prev.errorMessage
                    )
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateVideoState(file.messageId) { prev ->
                    prev.copy(isPlaying = isPlaying)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e(TdLibManager.TAG_STREAM, "ExoPlayer error messageId=${file.messageId}: ${error.errorCodeName}", error)
                updateVideoState(file.messageId) { prev ->
                    prev.copy(
                        isPreparing = false,
                        isBuffering = false,
                        isPlaying = false,
                        errorMessage = buildPlayerErrorMessage(file.name, error)
                    )
                }
            }
        }
        player.addListener(listener)
        playerListeners[file.messageId] = listener
        retainedPlayers[file.messageId] = player
        return player
    }

    fun activateVideoPage(file: CloudFile) {
        audioPlaybackController.pause()
        val player = getOrCreatePlayer(file)

        // Pause any non-active retained players without releasing the active one on rotation
        retainedPlayers.forEach { (msgId, otherPlayer) ->
            if (msgId != file.messageId) {
                savePlaybackPosition(msgId, otherPlayer.currentPosition)
                otherPlayer.playWhenReady = false
                otherPlayer.pause()
            }
        }

        val localFile = file.localPath?.let { File(it) }?.takeIf { it.exists() }
        val isFullyLocal = localFile != null && file.state == FileTransferState.DOWNLOADED

        val prevStream = activeStreamSession
        if (prevStream != null && prevStream.second != file.fileId) {
            cleanupScope.launch {
                tdLibManager.endVideoStreaming(prevStream.first, prevStream.second)
            }
            activeStreamSession = null
        }

        if (!isFullyLocal && file.fileId > 0) {
            val targetStream = file.accountId to file.fileId
            if (activeStreamSession != targetStream) {
                activeStreamSession = targetStream
                viewModelScope.launch(Dispatchers.IO) {
                    tdLibManager.beginVideoStreaming(file.accountId, file.fileId)
                }
            }
        } else if (prevStream != null) {
            cleanupScope.launch {
                tdLibManager.endVideoStreaming(prevStream.first, prevStream.second)
            }
            activeStreamSession = null
        }

        if (preparedKeys.containsKey(file.messageId)) {
            player.playWhenReady = true
            return
        }

        prepareVideoSession(file = file, forceReset = false)
    }

    fun deactivateNonVideoPage(currentPageMessageId: Long?) {
        retainedPlayers.forEach { (msgId, p) ->
            if (msgId != currentPageMessageId) {
                savePlaybackPosition(msgId, p.currentPosition)
                p.playWhenReady = false
                p.pause()
            }
        }
        val prevStream = activeStreamSession
        if (prevStream != null) {
            activeStreamSession = null
            cleanupScope.launch {
                tdLibManager.endVideoStreaming(prevStream.first, prevStream.second)
            }
        }
    }

    fun retryVideo(file: CloudFile) {
        preparedKeys.remove(file.messageId)
        prepareVideoSession(file = file, forceReset = true)
    }

    private fun prepareVideoSession(file: CloudFile, forceReset: Boolean) {
        prepareJobs[file.messageId]?.cancel()
        val player = getOrCreatePlayer(file)
        val localFile = file.localPath?.let { File(it) }?.takeIf { it.exists() }
        val isFullyLocal = localFile != null && file.state == FileTransferState.DOWNLOADED
        val savedPosition = getPlaybackPosition(file.messageId)

        if (isFullyLocal && localFile != null) {
            val key = "local:${localFile.absolutePath}"
            if (!forceReset && preparedKeys[file.messageId] == key) {
                player.playWhenReady = true
                return
            }
            preparedKeys[file.messageId] = key
            updateVideoState(file.messageId) {
                VideoPlayerUiState(isPreparing = false, isBuffering = true, errorMessage = null)
            }
            player.setMediaItem(MediaItem.fromUri(Uri.fromFile(localFile)))
            if (savedPosition > 0L) player.seekTo(savedPosition)
            player.prepare()
            player.playWhenReady = true
            return
        }

        val streamKey = "stream:${file.accountId}:${file.fileId}"
        if (!forceReset && preparedKeys[file.messageId] == streamKey) {
            player.playWhenReady = true
            return
        }

        updateVideoState(file.messageId) {
            VideoPlayerUiState(isPreparing = true, isBuffering = true, errorMessage = null)
        }

        prepareJobs[file.messageId] = viewModelScope.launch(Dispatchers.IO) {
            try {
                tdLibManager.beginVideoStreaming(file.accountId, file.fileId)
                tdLibManager.prepareFastStartIfNeeded(
                    accountId = file.accountId,
                    chatId = file.chatId,
                    messageId = file.messageId,
                    fileId = file.fileId,
                    fileName = file.name,
                    mime = file.mime,
                    totalSize = file.size
                )

                val dataSourceFactory = TdFileDataSourceFactory(tdLibManager, file.accountId)
                val streamUri = TdFileDataSourceFactory.buildStreamUri(
                    accountId = file.accountId,
                    fileId = file.fileId,
                    totalSize = file.size
                )
                val mediaSource = ProgressiveMediaSource.Factory(dataSourceFactory)
                    .createMediaSource(MediaItem.fromUri(streamUri))

                withContext(Dispatchers.Main) {
                    preparedKeys[file.messageId] = streamKey
                    updateVideoState(file.messageId) {
                        it.copy(isPreparing = false, isBuffering = true, errorMessage = null)
                    }
                    player.setMediaSource(mediaSource)
                    if (savedPosition > 0L) {
                        player.seekTo(savedPosition)
                    }
                    player.prepare()
                    player.playWhenReady = true
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TdLibManager.TAG_STREAM, "Stream prep failed fileId=${file.fileId}: ${t.message}", t)
                updateVideoState(file.messageId) {
                    VideoPlayerUiState(
                        isPreparing = false,
                        isBuffering = false,
                        isPlaying = false,
                        errorMessage = t.message?.takeIf { msg -> msg.isNotBlank() }
                            ?: "Unable to prepare video stream for \"${file.name}\"."
                    )
                }
            }
        }
    }

    private fun updateVideoState(
        messageId: Long,
        transform: (VideoPlayerUiState) -> VideoPlayerUiState
    ) {
        _videoStates.update { current ->
            val existing = current[messageId] ?: VideoPlayerUiState()
            current + (messageId to transform(existing))
        }
    }

    fun savePlaybackPosition(messageId: Long, positionMs: Long) {
        if (positionMs >= 0L) {
            playbackPositions[messageId] = positionMs
        }
    }

    fun getPlaybackPosition(messageId: Long): Long = playbackPositions[messageId] ?: 0L

    fun toggleStar(file: CloudFile) {
        viewModelScope.launch {
            fileRepository.toggleStar(file)
        }
    }

    fun downloadIfPermitted(file: CloudFile, force: Boolean = false) {
        if (file.state == FileTransferState.DOWNLOADED && !file.localPath.isNullOrBlank()) return
        if (file.state == FileTransferState.DOWNLOADING) return
        viewModelScope.launch {
            val wifiOnly = prefs.preferences.first().wifiOnlyDownloads
            if (!force && wifiOnly && !networkMonitor.isOnWifiOrUnmetered()) {
                return@launch
            }
            transferRepository.enqueueDownload(file)
        }
    }

    fun shareMedia(file: CloudFile) {
        val path = file.localPath ?: return
        fileExportHelper.shareFile(path, file.mime, file.name)
            .onFailure { _statusMessage.value = "Share failed: ${it.message}" }
    }

    fun openExternalOrDownload(file: CloudFile) {
        val local = file.localPath?.takeIf { File(it).exists() }
        if (local != null) {
            fileExportHelper.openWithExternalApp(local, file.mime)
                .onFailure { _statusMessage.value = "No external app found to open ${file.name}" }
        } else {
            viewModelScope.launch {
                transferRepository.enqueueDownload(file)
                _statusMessage.value = "Downloading \"${file.name}\" to open with another app..."
            }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    override fun onCleared() {
        prepareJobs.values.forEach { it.cancel() }
        prepareJobs.clear()

        retainedPlayers.forEach { (msgId, player) ->
            savePlaybackPosition(msgId, player.currentPosition)
            playerListeners[msgId]?.let { player.removeListener(it) }
            player.release()
        }
        retainedPlayers.clear()
        playerListeners.clear()
        preparedKeys.clear()

        val stream = activeStreamSession
        activeStreamSession = null
        if (stream != null) {
            cleanupScope.launch {
                tdLibManager.endVideoStreaming(stream.first, stream.second)
            }
        }
        super.onCleared()
    }
}

@Composable
fun MediaViewerScreen(
    onBack: () -> Unit,
    viewModel: MediaViewerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val mediaItems by viewModel.mediaItems.collectAsStateWithLifecycle()
    val activeTransfers by viewModel.activeTransfers.collectAsStateWithLifecycle()
    val videoStates by viewModel.videoStates.collectAsStateWithLifecycle()
    val streamMetricsMap by viewModel.streamMetrics.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    var isLandscapeForced by remember { mutableStateOf(false) }

    DisposableEffect(activity) {
        onDispose {
            if (activity?.isChangingConfigurations != true) {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusMessage) {
        statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatusMessage()
        }
    }

    val startIndex = remember(mediaItems) {
        mediaItems.indexOfFirst { it.messageId == viewModel.initialMessageId }.coerceAtLeast(0)
    }

    val pagerState = rememberPagerState(
        initialPage = startIndex,
        pageCount = { mediaItems.size.coerceAtLeast(1) }
    )

    var initializedToTarget by remember { mutableStateOf(false) }
    LaunchedEffect(mediaItems) {
        if (!initializedToTarget && mediaItems.isNotEmpty()) {
            val idx = mediaItems.indexOfFirst { it.messageId == viewModel.initialMessageId }
            if (idx >= 0) {
                pagerState.scrollToPage(idx)
                initializedToTarget = true
            }
        }
    }

    val currentItem = mediaItems.getOrNull(pagerState.currentPage)
    LaunchedEffect(currentItem?.messageId) {
        if (currentItem == null) return@LaunchedEffect
        if (currentItem.category == FileCategory.VIDEOS) {
            viewModel.activateVideoPage(currentItem)
        } else {
            viewModel.deactivateNonVideoPage(currentItem.messageId)
            if (currentItem.category == FileCategory.IMAGES &&
                currentItem.state == FileTransferState.REMOTE &&
                currentItem.localPath.isNullOrBlank()
            ) {
                viewModel.downloadIfPermitted(currentItem, force = false)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("media_viewer_screen")
    ) {
        if (mediaItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = TeledruvwPalette.WaterBlue)
            }
        } else {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("media_horizontal_pager")
            ) { page ->
                val item = mediaItems[page]
                val isPageActive = pagerState.currentPage == page
                val localFile = item.localPath?.let { File(it) }?.takeIf { it.exists() }
                val transfer = activeTransfers[item.fileId] ?: activeTransfers[item.messageId.toInt()]

                if (item.category == FileCategory.VIDEOS) {
                    val videoState = videoStates[item.messageId] ?: VideoPlayerUiState()
                    val metrics = streamMetricsMap[item.fileId]
                    val exoPlayer = remember(item.messageId) { viewModel.getOrCreatePlayer(item) }
                    InlineVideoPage(
                        file = item,
                        localFile = localFile,
                        transfer = transfer,
                        streamMetrics = metrics,
                        exoPlayer = exoPlayer,
                        uiState = videoState,
                        tdLibManager = viewModel.tdLibManager,
                        isActivePage = isPageActive,
                        activity = activity,
                        onSavePosition = { posMs -> viewModel.savePlaybackPosition(item.messageId, posMs) },
                        onRetry = { viewModel.retryVideo(item) },
                        onOpenExternal = { viewModel.openExternalOrDownload(item) }
                    )
                } else if (localFile != null && item.state == FileTransferState.DOWNLOADED) {
                    ZoomableImagePage(file = item)
                } else {
                    RemoteMediaPlaceholderPage(
                        file = item,
                        transfer = transfer,
                        onDownloadNow = { viewModel.downloadIfPermitted(item, force = true) }
                    )
                }
            }
        }

        // Top overlay bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .background(Color.Black.copy(alpha = 0.52f))
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("media_viewer_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
            ) {
                Text(
                    text = currentItem?.name ?: "Media",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (mediaItems.isNotEmpty()) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${mediaItems.size} • Swipe to browse",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.75f)
                    )
                }
            }

            if (currentItem != null) {
                IconButton(
                    onClick = { viewModel.toggleStar(currentItem) },
                    modifier = Modifier.testTag("media_viewer_favorite_button")
                ) {
                    Icon(
                        imageVector = if (currentItem.isStarred) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        contentDescription = if (currentItem.isStarred) "Remove from Favorites" else "Add to Favorites",
                        tint = if (currentItem.isStarred) TeledruvwPalette.WarningAmber else Color.White
                    )
                }
            }

            if (currentItem?.category == FileCategory.VIDEOS && activity != null) {
                IconButton(
                    onClick = {
                        isLandscapeForced = !isLandscapeForced
                        activity.requestedOrientation = if (isLandscapeForced) {
                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        }
                    },
                    modifier = Modifier.testTag("media_viewer_rotate_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.ScreenRotation,
                        contentDescription = "Rotate screen",
                        tint = Color.White
                    )
                }
            }

            if (currentItem?.state == FileTransferState.DOWNLOADED && !currentItem.localPath.isNullOrBlank()) {
                IconButton(
                    onClick = { viewModel.shareMedia(currentItem) },
                    modifier = Modifier.testTag("media_viewer_share_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = "Share media",
                        tint = Color.White
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(16.dp)
        )
    }
}

@Composable
private fun ZoomableImagePage(file: CloudFile) {
    var scale by remember(file.id) { mutableFloatStateOf(1f) }
    var offset by remember(file.id) { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(file.id) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    }
                )
            }
            .pointerInput(file.id) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        val pointerCount = event.changes.count { it.pressed }
                        if (pointerCount > 1 || scale > 1.02f) {
                            val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
                            scale = nextScale
                            offset = if (nextScale > 1.02f) {
                                Offset(offset.x + panChange.x, offset.y + panChange.y)
                            } else {
                                Offset.Zero
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = file.localPath?.let { File(it) },
            contentDescription = file.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y
                )
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun InlineVideoPage(
    file: CloudFile,
    localFile: File?,
    transfer: TransferItem?,
    streamMetrics: StreamMetrics?,
    exoPlayer: ExoPlayer,
    uiState: VideoPlayerUiState,
    tdLibManager: TdLibManager,
    isActivePage: Boolean,
    activity: Activity?,
    onSavePosition: (Long) -> Unit,
    onRetry: () -> Unit,
    onOpenExternal: () -> Unit
) {
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val isFullyLocal = (localFile != null && file.state == FileTransferState.DOWNLOADED) ||
        (streamMetrics?.isComplete == true)

    var downloadedFraction by remember(file.messageId) {
        mutableFloatStateOf(if (isFullyLocal) 1f else (transfer?.progress ?: 0f))
    }
    var downloadSpeedBytesPerSec by remember(file.messageId) { mutableLongStateOf(0L) }

    LaunchedEffect(streamMetrics, transfer, isFullyLocal) {
        if (isFullyLocal) {
            downloadedFraction = 1f
            downloadSpeedBytesPerSec = 0L
        } else {
            val total = maxOf(streamMetrics?.totalBytes ?: 0L, file.size).coerceAtLeast(1L)
            val streamFrac = streamMetrics?.let {
                if (it.isComplete) 1f else (it.downloadedBytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            }
            val transferFrac = transfer?.progress
            downloadedFraction = maxOf(downloadedFraction, streamFrac ?: 0f, transferFrac ?: 0f)
            downloadSpeedBytesPerSec = maxOf(
                streamMetrics?.speedBytesPerSec ?: 0L,
                transfer?.speedBytesPerSec ?: 0L
            )
        }
    }

    LaunchedEffect(file.fileId, isActivePage, isFullyLocal) {
        if (isFullyLocal || !isActivePage || file.fileId <= 0) return@LaunchedEffect
        val total = file.size.coerceAtLeast(1L)
        val initialPrefix = tdLibManager.getDownloadedPrefixSize(file.accountId, file.fileId, 0L)
        if (initialPrefix > 0L) {
            downloadedFraction = maxOf(
                downloadedFraction,
                (initialPrefix.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            )
        }
    }

    LaunchedEffect(uiState.isPlaying, isActivePage) {
        view.keepScreenOn = uiState.isPlaying && isActivePage
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && activity?.isChangingConfigurations != true) {
                onSavePosition(exoPlayer.currentPosition)
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            view.keepScreenOn = false
            onSavePosition(exoPlayer.currentPosition)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val playedColorInt = TeledruvwPalette.WaterBlue.toArgb()
    val bufferedColorInt = Color.White.copy(alpha = 0.62f).toArgb()
    val unplayedColorInt = Color.White.copy(alpha = 0.22f).toArgb()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        val thumb = file.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
        if (thumb != null && (uiState.isPreparing || uiState.isBuffering || uiState.errorMessage != null)) {
            AsyncImage(
                model = thumb,
                contentDescription = file.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = if (uiState.errorMessage != null) 0.35f else 0.55f
                    }
            )
        }

        if (uiState.errorMessage == null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = true
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        findViewById<DefaultTimeBar>(androidx.media3.ui.R.id.exo_progress)?.apply {
                            setPlayedColor(playedColorInt)
                            setBufferedColor(bufferedColorInt)
                            setUnplayedColor(unplayedColorInt)
                            setScrubberColor(playedColorInt)
                        }
                    }
                },
                update = { pv ->
                    if (pv.player !== exoPlayer) pv.player = exoPlayer
                    pv.keepScreenOn = uiState.isPlaying && isActivePage
                    val durationMs = exoPlayer.duration
                    if (durationMs > 0L && downloadedFraction > 0f && !isFullyLocal) {
                        val downloadedPosMs = (durationMs.toDouble() * downloadedFraction.coerceIn(0f, 1f)).toLong()
                        pv.findViewById<DefaultTimeBar>(androidx.media3.ui.R.id.exo_progress)
                            ?.setBufferedPosition(maxOf(exoPlayer.bufferedPosition, downloadedPosMs))
                    }
                },
                onRelease = { pv ->
                    // Detach PlayerView surface only; keep retained ExoPlayer instance alive in ViewModel across rotation
                    pv.player = null
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        val bufferedPct = (downloadedFraction * 100f).toInt().coerceIn(0, 100)
        val speedText = Formatters.formatSpeedMbPerSec(downloadSpeedBytesPerSec)

        if (uiState.isPreparing && uiState.errorMessage == null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 22.dp, vertical = 16.dp)
                    .testTag("video_preparing_indicator")
            ) {
                CircularProgressIndicator(
                    color = TeledruvwPalette.WaterBlue,
                    modifier = Modifier.size(36.dp)
                )
                Text(
                    text = "Preparing video...",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White
                )
                if (!isFullyLocal) {
                    Text(
                        text = "Buffered $bufferedPct% • $speedText",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                }
            }
        } else if (uiState.isBuffering && uiState.errorMessage == null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .testTag("video_buffering_indicator")
            ) {
                CircularProgressIndicator(
                    color = TeledruvwPalette.WaterBlue,
                    modifier = Modifier.size(34.dp)
                )
                Text(
                    text = if (isFullyLocal) "Loading video..." else "Buffering Telegram stream...",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White
                )
                if (!isFullyLocal) {
                    Text(
                        text = "Buffered $bufferedPct% • $speedText",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                }
            }
        }

        if (uiState.errorMessage != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .padding(24.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.Black.copy(alpha = 0.84f))
                    .padding(24.dp)
                    .testTag("video_player_error_panel")
            ) {
                Icon(
                    imageVector = Icons.Filled.ErrorOutline,
                    contentDescription = "Playback error",
                    tint = TeledruvwPalette.ErrorCoral,
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = uiState.errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(containerColor = TeledruvwPalette.WaterBlue),
                        modifier = Modifier.testTag("video_retry_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry")
                    }
                    OutlinedButton(
                        onClick = onOpenExternal,
                        modifier = Modifier.testTag("video_open_external_button")
                    ) {
                        Icon(Icons.Filled.OpenInNew, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("External app", color = Color.White)
                    }
                }
            }
        }

        // Downloaded range progress bar & speed readout beneath ExoPlayer seek controls
        if (!isFullyLocal && uiState.errorMessage == null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("video_stream_progress_footer")
            ) {
                LinearProgressIndicator(
                    progress = { downloadedFraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = TeledruvwPalette.WaterBlue.copy(alpha = 0.9f),
                    trackColor = Color.White.copy(alpha = 0.22f)
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Buffered $bufferedPct%",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                    Text(
                        text = speedText,
                        style = MaterialTheme.typography.labelSmall,
                        color = TeledruvwPalette.WaterBlue
                    )
                }
            }
        }
    }
}

private fun buildPlayerErrorMessage(fileName: String, error: PlaybackException): String {
    val ext = fileName.substringAfterLast('.', "").uppercase()
    val unsupportedContainer = ext in setOf("AVI", "FLV", "WMV", "RMVB", "VOB")
    return when {
        unsupportedContainer ->
            "Format .$ext is not supported by the built-in player. Tap \"External app\" to play \"$fileName\" in VLC or your system player."
        error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
            error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
            error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
            "This video format or codec cannot be decoded natively. Open \"$fileName\" with an external player."
        else ->
            "Unable to play \"$fileName\" (${error.errorCodeName}). Tap Retry or open with an external app."
    }
}

@Composable
private fun RemoteMediaPlaceholderPage(
    file: CloudFile,
    transfer: TransferItem?,
    onDownloadNow: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val thumb = file.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
        if (thumb != null) {
            AsyncImage(
                model = thumb,
                contentDescription = file.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.55f }
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .padding(24.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color.Black.copy(alpha = 0.72f))
                .padding(PaddingValues(horizontal = 24.dp, vertical = 20.dp))
        ) {
            if (file.category == FileCategory.VIDEOS) {
                Icon(
                    imageVector = Icons.Filled.PlayCircle,
                    contentDescription = "Video",
                    tint = Color.White,
                    modifier = Modifier.size(44.dp)
                )
            }
            Text(
                text = file.name,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Text(
                text = Formatters.formatBytes(file.size),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.75f)
            )

            val isDownloading = transfer != null || file.state == FileTransferState.DOWNLOADING
            if (isDownloading) {
                val progress = transfer?.progress
                if (progress != null && progress > 0f) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .height(5.dp),
                        color = TeledruvwPalette.WaterBlue
                    )
                    Text(
                        text = if (transfer.state == TransferState.PAUSED) {
                            "Paused ${(progress * 100).toInt()}%"
                        } else {
                            "Downloading ${(progress * 100).toInt()}%"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                } else {
                    CircularProgressIndicator(
                        color = TeledruvwPalette.WaterBlue,
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = "Queued for download...",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(2.dp))
                Button(
                    onClick = onDownloadNow,
                    colors = ButtonDefaults.buttonColors(containerColor = TeledruvwPalette.WaterBlue)
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null)
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Download to View")
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
