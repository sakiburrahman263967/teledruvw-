package com.example.presentation.viewer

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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.navigation.toRoute
import coil.compose.AsyncImage
import com.example.data.prefs.UserPreferencesDataStore
import com.example.domain.model.CloudFile
import com.example.domain.model.FileCategory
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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class MediaViewerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    fileRepository: FileRepository,
    private val transferRepository: TransferRepository,
    private val fileExportHelper: FileExportHelper,
    private val prefs: UserPreferencesDataStore,
    private val networkMonitor: NetworkMonitor
) : ViewModel() {
    private val route = savedStateHandle.toRoute<MediaViewerRoute>()
    val initialMessageId: Long = route.messageId

    val mediaItems: StateFlow<List<CloudFile>> = fileRepository
        .observeFilesInFolder(route.accountId, route.chatId)
        .map { list ->
            list.filter { it.category == FileCategory.IMAGES || it.category == FileCategory.VIDEOS }
                .sortedByDescending { it.date }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeTransfers: StateFlow<Map<Int, TransferItem>> = transferRepository
        .observeTransfers()
        .map { transfers ->
            transfers.filter {
                it.accountId == route.accountId &&
                    it.chatId == route.chatId &&
                    (it.state == TransferState.RUNNING || it.state == TransferState.QUEUED)
            }.associateBy { if (it.fileId != 0) it.fileId else it.messageId.toInt() }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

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
    }
}

@Composable
fun MediaViewerScreen(
    onBack: () -> Unit,
    viewModel: MediaViewerViewModel = hiltViewModel()
) {
    val mediaItems by viewModel.mediaItems.collectAsStateWithLifecycle()
    val activeTransfers by viewModel.activeTransfers.collectAsStateWithLifecycle()

    val startIndex = remember(mediaItems) {
        mediaItems.indexOfFirst { it.messageId == viewModel.initialMessageId }.coerceAtLeast(0)
    }

    val pagerState = rememberPagerState(
        initialPage = startIndex,
        pageCount = { mediaItems.size.coerceAtLeast(1) }
    )

    // Keep pager aligned if items arrive asynchronously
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
        if (currentItem != null &&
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

                if (localFile != null && item.state == FileTransferState.DOWNLOADED) {
                    if (item.category == FileCategory.VIDEOS) {
                        InlineVideoPage(
                            localPath = localFile.absolutePath,
                            isActivePage = isPageActive
                        )
                    } else {
                        ZoomableImagePage(file = item)
                    }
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
                .background(Color.Black.copy(alpha = 0.50f))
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
                // Only consume single-finger pan when zoomed in so HorizontalPager swipes smoothly at 1x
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
    localPath: String,
    isActivePage: Boolean
) {
    val context = LocalContext.current
    val exoPlayer = remember(localPath) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(File(localPath))))
            prepare()
            playWhenReady = isActivePage
        }
    }

    LaunchedEffect(isActivePage) {
        exoPlayer.playWhenReady = isActivePage
        if (!isActivePage) {
            exoPlayer.pause()
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer.release()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = true
                }
            },
            modifier = Modifier.fillMaxSize()
        )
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
                        text = "Downloading ${(progress * 100).toInt()}%",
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
