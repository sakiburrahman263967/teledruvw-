package com.example.presentation.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.domain.model.Folder
import com.example.domain.model.FolderType
import com.example.domain.repository.AccountRepository
import com.example.domain.repository.FolderRepository
import com.example.domain.repository.TransferRepository
import com.example.presentation.ui.components.ActionRowCard
import com.example.presentation.ui.components.NeumorphicCard
import com.example.presentation.ui.components.NeumorphicChip
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.presentation.ui.theme.TeledruvwPalette
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

private enum class CaptureMode { PHOTO, VIDEO }

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CameraCaptureViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val folderRepository: FolderRepository,
    private val transferRepository: TransferRepository
) : ViewModel() {

    val currentAccount = accountRepository.observeCurrentAccount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val folders: StateFlow<List<Folder>> = currentAccount
        .flatMapLatest { acc ->
            if (acc == null) flowOf(emptyList())
            else folderRepository.observeFolders(acc.id, includeArchived = false)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun uploadCapturedCacheUri(targetChatId: Long, tempUri: Uri) {
        val accId = currentAccount.value?.id ?: return
        viewModelScope.launch {
            transferRepository.enqueueUpload(accId, targetChatId, listOf(tempUri))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraCaptureSheet(
    onDismiss: () -> Unit,
    onUploadQueued: (String) -> Unit,
    onError: (String) -> Unit,
    viewModel: CameraCaptureViewModel = hiltViewModel()
) {
    val neu = LocalNeumorphicColors.current
    val context = LocalContext.current
    val folders by viewModel.folders.collectAsStateWithLifecycle()

    val defaultFolderId = remember(folders) {
        folders.firstOrNull { it.type == FolderType.SAVED_MESSAGES }?.chatId
            ?: folders.firstOrNull()?.chatId
            ?: 0L
    }
    var selectedChatId by remember(defaultFolderId) { mutableStateOf(defaultFolderId) }
    LaunchedEffect(defaultFolderId) {
        if (selectedChatId == 0L && defaultFolderId != 0L) {
            selectedChatId = defaultFolderId
        }
    }

    var pendingFile by remember { mutableStateOf<File?>(null) }
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var pendingMode by remember { mutableStateOf<CaptureMode?>(null) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingFile
        val uri = pendingUri
        if (success && uri != null && file != null && file.exists() && file.length() > 0L) {
            val targetName = folders.firstOrNull { it.chatId == selectedChatId }?.name ?: "Telegram"
            viewModel.uploadCapturedCacheUri(selectedChatId, uri)
            onUploadQueued("Uploading photo directly to $targetName (auto-deletes cache after upload)")
            onDismiss()
        } else {
            file?.delete()
        }
        pendingFile = null
        pendingUri = null
    }

    val captureVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { success ->
        val file = pendingFile
        val uri = pendingUri
        if (success && uri != null && file != null && file.exists() && file.length() > 0L) {
            val targetName = folders.firstOrNull { it.chatId == selectedChatId }?.name ?: "Telegram"
            viewModel.uploadCapturedCacheUri(selectedChatId, uri)
            onUploadQueued("Uploading video directly to $targetName (auto-deletes cache after upload)")
            onDismiss()
        } else {
            file?.delete()
        }
        pendingFile = null
        pendingUri = null
    }

    val launchCameraForMode: (CaptureMode) -> Unit = { mode ->
        if (selectedChatId == 0L) {
            onError("Please select or create a Telegram folder first.")
        } else {
            runCatching {
                val (file, uri) = createTempCameraCaptureTarget(context, mode)
                pendingFile = file
                pendingUri = uri
                when (mode) {
                    CaptureMode.PHOTO -> takePictureLauncher.launch(uri)
                    CaptureMode.VIDEO -> captureVideoLauncher.launch(uri)
                }
            }.onFailure { err ->
                pendingFile?.delete()
                pendingFile = null
                pendingUri = null
                onError(err.message ?: "Unable to open device camera")
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val mode = pendingMode
        pendingMode = null
        if (granted && mode != null) {
            launchCameraForMode(mode)
        } else if (!granted) {
            onError("Camera permission is required to capture photos and videos.")
        }
    }

    val requestAndCapture: (CaptureMode) -> Unit = { mode ->
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            launchCameraForMode(mode)
        } else {
            pendingMode = mode
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = neu.base
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("camera_capture_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Camera to Telegram Cloud",
                style = MaterialTheme.typography.headlineSmall
            )

            if (folders.isNotEmpty()) {
                Text(
                    text = "Destination Folder",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(folders, key = { it.chatId }) { folder ->
                        NeumorphicChip(
                            label = folder.name,
                            selected = folder.chatId == selectedChatId,
                            onClick = { selectedChatId = folder.chatId }
                        )
                    }
                }
            } else {
                Text(
                    text = "No synced folders available yet. Sync folders first.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TeledruvwPalette.WarningAmber
                )
            }

            ActionRowCard(
                icon = Icons.Filled.PhotoCamera,
                label = "Take Photo (Telegram Only)",
                tint = neu.waterPrimary,
                onClick = { requestAndCapture(CaptureMode.PHOTO) }
            )

            ActionRowCard(
                icon = Icons.Filled.Videocam,
                label = "Record Video (Telegram Only)",
                tint = neu.waterPrimary,
                onClick = { requestAndCapture(CaptureMode.VIDEO) }
            )

            NeumorphicCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 14.dp,
                contentPadding = PaddingValues(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = TeledruvwPalette.SuccessTeal,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Saved to private app temp cache only during upload, then deleted immediately. Nothing is saved to your device gallery.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

private fun createTempCameraCaptureTarget(context: Context, mode: CaptureMode): Pair<File, Uri> {
    val cameraCacheDir = File(context.cacheDir, "camera_temp").apply { mkdirs() }
    val stamp = System.currentTimeMillis()
    val file = when (mode) {
        CaptureMode.PHOTO -> File(cameraCacheDir, "CAM_$stamp.jpg")
        CaptureMode.VIDEO -> File(cameraCacheDir, "VID_$stamp.mp4")
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    return file to uri
}
