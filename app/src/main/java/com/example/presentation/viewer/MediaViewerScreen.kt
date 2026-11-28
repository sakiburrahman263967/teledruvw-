package com.example.presentation.viewer

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import androidx.navigation.toRoute
import coil.compose.AsyncImage
import com.example.data.media.TdFileDataSourceFactory
import com.example.data.prefs.UserPreferencesDataStore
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

@HiltViewModel
class MediaViewerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val fileRepository: FileRepository,
    private val transferRepository: TransferRepository,
    val tdLibManager: TdLibManager,
    private val fileExportHelper: FileExportHelper,
    private val prefs: UserPreferencesDataStore,
    private val networkMonitor: NetworkMonitor
) : ViewModel() {
    private val route = savedStateHandle.toRoute<MediaViewerRoute>()
    val initialMessageId: Long = route.messageId

    private val filterCategory: FileCategory =
        runCatching { FileCategory.valueOf(route.filterCategory) }.getOrDefault(FileCategory.ALL)
    private val sortOption: FileSortOption =
        runCatching { FileSortOption.valueOf(route.sortOption) }.getOrDefault(FileSortOption.DATE_DESC)
    private val searchQuery: String = route.searchQuery

    private val playbackPositions = ConcurrentHashMap<Long, Long>()
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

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

    fun cancelTemporaryStreamIfUnqueued(accountId: Long, fileId: Int) {
        if (fileId <= 0) return
        cleanupScope.launch {
            val isQueued = transferRepository.isDownloadActiveOrQueued(accountId, fileId)
            if (!isQueued) {
                val info = tdLibManager.getFileInfo(accountId, fileId)
                if (info != null && !info.isDownloadingCompleted && info.isDownloadingActive) {
                    tdLibManager.cancelDownloadFile(accountId, fileId)
                }
            }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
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
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    var isLandscapeForced by remember { mutableStateOf(false) }

    DisposableEffect(activity) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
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

    // For images, fetch full image automatically when permitted by Wi-Fi setting.
    // For videos, InlineVideoPage streams directly via ProgressiveMediaSource + TdFileDataSource.
    val currentItem = mediaItems.getOrNull(pagerState.currentPage)
    LaunchedEffect(currentItem?.messageId) {
        if (currentItem != null &&
            currentItem.category == FileCategory.IMAGES &&
            currentItem.state == FileTransferState.REMOTE &&
            currentItem.localPath.isNullOrBlank()
        ) {
            viewModel.downloadIfPermitted(currentItem, force = false)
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
                    InlineVideoPage(
                        file = item,
                        localFile = localFile,
                        transfer = transfer,
                        tdLibManager = viewModel.tdLibManager,
                        isActivePage = isPageActive,
                        initialPositionMs = viewModel.getPlaybackPosition(item.messageId),
                        onSavePosition = { posMs -> viewModel.savePlaybackPosition(item.messageId, posMs) },
                        onOpenExternal = { viewModel.openExternalOrDownload(item) },
                        onStreamDisposed = {
                            viewModel.cancelTemporaryStreamIfUnqueued(item.accountId, item.fileId)
                        }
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
    tdLibManager: TdLibManager,
    isActivePage: Boolean,
    initialPositionMs: Long,
    onSavePosition: (Long) -> Unit,
    onOpenExternal: () -> Unit,
    onStreamDisposed: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val isFullyLocal = localFile != null && file.state == FileTransferState.DOWNLOADED
    var retryCounter by remember(file.messageId) { mutableIntStateOf(0) }
    var isBuffering by remember(file.messageId, isFullyLocal, retryCounter) { mutableStateOf(true) }
    var isPlaying by remember(file.messageId, isFullyLocal, retryCounter) { mutableStateOf(false) }
    var playbackError by remember(file.messageId, isFullyLocal, retryCounter) { mutableStateOf<String?>(null) }
    var downloadedFraction by remember(file.messageId) {
        mutableFloatStateOf(if (isFullyLocal) 1f else (transfer?.progress ?: 0f))
    }

    LaunchedEffect(transfer?.progress, isFullyLocal) {
        if (isFullyLocal) {
            downloadedFraction = 1f
        } else if (transfer != null && transfer.progress > downloadedFraction) {
            downloadedFraction = transfer.progress
        }
    }

    LaunchedEffect(file.fileId, isActivePage, isFullyLocal) {
        if (isFullyLocal || !isActivePage || file.fileId <= 0) return@LaunchedEffect
        val total = file.size.coerceAtLeast(1L)
        val initialPrefix = tdLibManager.getDownloadedPrefixSize(file.accountId, file.fileId, 0L)
        if (initialPrefix > 0L) {
            downloadedFraction = (initialPrefix.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }
        tdLibManager.fileUpdates.collect { update ->
            if (update.id == file.fileId) {
                val effTotal = update.effectiveSize.coerceAtLeast(total)
                val done = maxOf(update.downloadedSize, update.downloadedPrefixSize)
                downloadedFraction = if (update.isDownloadingCompleted) {
                    1f
                } else {
                    (done.toFloat() / effTotal.toFloat()).coerceIn(0f, 1f)
                }
            }
        }
    }

    val exoPlayer = remember(file.messageId, isFullyLocal, retryCounter) {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 60_000, 2_500, 5_000)
            .build()

        ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            .build()
            .apply {
                if (isFullyLocal && localFile != null) {
                    setMediaItem(MediaItem.fromUri(Uri.fromFile(localFile)))
                } else {
                    val dataSourceFactory = TdFileDataSourceFactory(tdLibManager, file.accountId)
                    val streamUri = TdFileDataSourceFactory.buildStreamUri(
                        accountId = file.accountId,
                        fileId = file.fileId,
                        totalSize = file.size
                    )
                    val mediaSource = ProgressiveMediaSource.Factory(dataSourceFactory)
                        .createMediaSource(MediaItem.fromUri(streamUri))
                    setMediaSource(mediaSource)
                }
                if (initialPositionMs > 0L) {
                    seekTo(initialPositionMs)
                }
                prepare()
                playWhenReady = isActivePage
            }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    playbackError = null
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                view.keepScreenOn = playing
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                isPlaying = false
                view.keepScreenOn = false
                playbackError = buildPlayerErrorMessage(file.name, error)
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            view.keepScreenOn = false
            onSavePosition(exoPlayer.currentPosition)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
            onStreamDisposed()
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                onSavePosition(exoPlayer.currentPosition)
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(isActivePage, exoPlayer) {
        exoPlayer.playWhenReady = isActivePage
        if (!isActivePage) {
            onSavePosition(exoPlayer.currentPosition)
            exoPlayer.pause()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        val thumb = file.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
        if (thumb != null && (isBuffering || playbackError != null)) {
            AsyncImage(
                model = thumb,
                contentDescription = file.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (playbackError != null) 0.35f else 0.55f }
            )
        }

        if (playbackError == null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = true
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    }
                },
                update = { pv ->
                    if (pv.player !== exoPlayer) pv.player = exoPlayer
                    pv.keepScreenOn = isPlaying
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (isBuffering && playbackError == null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(horizontal = 20.dp, vertical = 14.dp)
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
            }
        }

        if (playbackError != null) {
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
                    text = playbackError.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onOpenExternal,
                        colors = ButtonDefaults.buttonColors(containerColor = TeledruvwPalette.WaterBlue),
                        modifier = Modifier.testTag("video_open_external_button")
                    ) {
                        Icon(Icons.Filled.OpenInNew, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open with another app")
                    }
                    OutlinedButton(onClick = { retryCounter++ }) {
                        Text("Retry", color = Color.White)
                    }
                }
            }
        }

        // Download / buffer progress line beneath the seek bar when streaming
        if (!isFullyLocal && downloadedFraction in 0f..0.999f && playbackError == null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                LinearProgressIndicator(
                    progress = { downloadedFraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = TeledruvwPalette.WaterBlue.copy(alpha = 0.85f),
                    trackColor = Color.White.copy(alpha = 0.22f)
                )
                Text(
                    text = "Streaming • ${(downloadedFraction * 100).toInt()}% cached",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f)
                )
            }
        }
    }
}

private fun buildPlayerErrorMessage(fileName: String, error: PlaybackException): String {
    val ext = fileName.substringAfterLast('.', "").uppercase()
    val unsupportedContainer = ext in setOf("AVI", "FLV", "WMV", "RMVB", "VOB")
    return when {
        unsupportedContainer ->
            "Format .$ext is not supported by the built-in player. Tap \"Open with another app\" to play \"$fileName\" in VLC or your system player."
        error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
            error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
            error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
            "This video format or codec cannot be decoded natively. Open \"$fileName\" with an external player."
        else ->
            "Unable to play \"$fileName\" (${error.errorCodeName}). You can retry or open with another app."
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
