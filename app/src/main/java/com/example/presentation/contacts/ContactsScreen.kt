package com.example.presentation.contacts

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.Contact
import com.example.presentation.ui.components.NeumorphicButton
import com.example.presentation.ui.components.NeumorphicCard
import com.example.presentation.ui.components.NeumorphicIconButton
import com.example.presentation.ui.components.NeumorphicTextField
import com.example.presentation.ui.components.WaterBackground
import com.example.presentation.ui.theme.LocalNeumorphicColors
import com.example.util.VCardHelper

@Composable
fun ContactsScreen(
    viewModel: ContactsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val neu = LocalNeumorphicColors.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var menuExpanded by remember { mutableStateOf(false) }

    val deniedMsg = stringResource(R.string.contacts_permission_denied)

    val contactsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.importFromPhone()
        } else {
            viewModel.showMessage(deniedMsg)
        }
    }

    val importVcfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importFromVcf(uri)
        }
    }

    val exportVcfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(VCardHelper.VCARD_MIME)
    ) { uri ->
        if (uri != null) {
            viewModel.exportToVcf(uri)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val hasReadContactsPermission = remember(context) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(state.accountId) {
        val grantedNow = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.onScreenOpened(hasReadContactsPermission = grantedNow || hasReadContactsPermission)
    }

    val triggerPhoneImport: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.importFromPhone()
        } else {
            contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS)
        }
    }

    val triggerSyncRetry: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.retryLoadAndSync(hasReadContactsPermission = granted)
    }

    WaterBackground {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp)
            ) {
                Spacer(modifier = Modifier.height(12.dp))

                // Top header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.contacts_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${state.allContacts.size} saved · ${state.favoriteContacts.size} favorites",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (state.syncedFromTelegram) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(neu.waterPrimary.copy(alpha = 0.14f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                    .testTag("contacts_synced_badge"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = neu.waterPrimary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = buildString {
                                        append(stringResource(R.string.contacts_synced_from_telegram))
                                        if (state.lastSyncedAdded > 0) {
                                            append(" (+${state.lastSyncedAdded})")
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = neu.waterPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NeumorphicIconButton(
                            icon = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.contacts_cd_sync),
                            onClick = triggerSyncRetry,
                            modifier = Modifier.testTag("contacts_sync_button")
                        )
                        NeumorphicIconButton(
                            icon = Icons.Filled.PersonAdd,
                            contentDescription = stringResource(R.string.contacts_cd_add),
                            onClick = viewModel::openAddForm,
                            modifier = Modifier.testTag("contacts_add_header_button")
                        )
                        Box {
                            NeumorphicIconButton(
                                icon = Icons.Filled.MoreVert,
                                contentDescription = stringResource(R.string.contacts_cd_more),
                                onClick = { menuExpanded = true },
                                modifier = Modifier.testTag("contacts_menu_button")
                            )
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.contacts_import_phone)) },
                                    leadingIcon = { Icon(Icons.Filled.Contacts, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        triggerPhoneImport()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.contacts_import_vcf)) },
                                    leadingIcon = { Icon(Icons.Filled.UploadFile, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        importVcfLauncher.launch(arrayOf("text/vcard", "text/x-vcard", "*/*"))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.contacts_export_vcf)) },
                                    leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                                    enabled = state.allContacts.isNotEmpty(),
                                    onClick = {
                                        menuExpanded = false
                                        exportVcfLauncher.launch(VCardHelper.BACKUP_FILE_NAME)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.contacts_backup_telegram)) },
                                    leadingIcon = { Icon(Icons.Filled.CloudUpload, contentDescription = null) },
                                    enabled = state.allContacts.isNotEmpty(),
                                    onClick = {
                                        menuExpanded = false
                                        viewModel.backupToTelegram()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.contacts_restore_telegram)) },
                                    leadingIcon = { Icon(Icons.Filled.CloudDownload, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        viewModel.restoreFromTelegram()
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                NeumorphicTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::onSearchQueryChange,
                    placeholder = stringResource(R.string.contacts_search_placeholder),
                    leadingIcon = Icons.Filled.Search,
                    modifier = Modifier.testTag("contacts_search_input")
                )

                val hasAnyResult = state.favoriteContacts.isNotEmpty() || state.regularContacts.isNotEmpty()

                if ((state.isBusy && state.busyMessage != null) || (state.isSyncing && hasAnyResult)) {
                    Spacer(modifier = Modifier.height(10.dp))
                    NeumorphicCard(
                        cornerRadius = 14.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = neu.waterPrimary
                            )
                            Text(
                                text = state.busyMessage ?: "Syncing contacts from Telegram backup…",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                if (state.loadError != null && hasAnyResult) {
                    Spacer(modifier = Modifier.height(10.dp))
                    NeumorphicCard(
                        cornerRadius = 14.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier.testTag("contacts_error_banner")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = state.loadError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            NeumorphicButton(
                                onClick = triggerSyncRetry,
                                accent = false,
                                modifier = Modifier.testTag("contacts_banner_retry_button")
                            ) {
                                Text(stringResource(R.string.common_retry))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                when {
                    (state.isInitialLoading || state.isSyncing) && !hasAnyResult -> {
                        ContactsLoadingState()
                    }
                    state.loadError != null && !hasAnyResult -> {
                        ContactsErrorState(
                            message = state.loadError.orEmpty(),
                            onRetry = triggerSyncRetry
                        )
                    }
                    !hasAnyResult -> {
                        EmptyContactsState(
                            isSearching = state.searchQuery.isNotBlank(),
                            onAddFirst = viewModel::openAddForm,
                            onImportPhone = triggerPhoneImport,
                            onRestoreTelegram = viewModel::restoreFromTelegram
                        )
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("contacts_list"),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 96.dp)
                    ) {
                        if (state.favoriteContacts.isNotEmpty()) {
                            item(key = "header_favorites") {
                                SectionHeader(
                                    title = stringResource(R.string.contacts_favorites_header),
                                    count = state.favoriteContacts.size,
                                    accent = Color(0xFFFFB300)
                                )
                            }
                            items(state.favoriteContacts, key = { "fav_${it.id}" }) { contact ->
                                ContactRowCard(
                                    contact = contact,
                                    onClick = { viewModel.openContactDetail(contact) },
                                    onToggleFavorite = { viewModel.toggleFavorite(contact) }
                                )
                            }
                        }

                        if (state.regularContacts.isNotEmpty()) {
                            item(key = "header_all") {
                                Spacer(modifier = Modifier.height(4.dp))
                                SectionHeader(
                                    title = stringResource(R.string.contacts_all_header),
                                    count = state.regularContacts.size,
                                    accent = neu.waterPrimary
                                )
                            }
                            items(state.regularContacts, key = { "c_${it.id}" }) { contact ->
                                ContactRowCard(
                                    contact = contact,
                                    onClick = { viewModel.openContactDetail(contact) },
                                    onToggleFavorite = { viewModel.toggleFavorite(contact) }
                                )
                            }
                        }
                    }
                    }
                }
            }

            FloatingActionButton(
                onClick = viewModel::openAddForm,
                containerColor = neu.waterPrimary,
                contentColor = Color.White,
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 20.dp)
                    .testTag("contacts_fab_add")
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.contacts_cd_add)
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 84.dp, start = 16.dp, end = 16.dp)
            )
        }
    }

    state.selectedContact?.let { selected ->
        ContactDetailDialog(
            contact = selected,
            onDismiss = viewModel::closeContactDetail,
            onToggleFavorite = viewModel::toggleFavorite,
            onOpenChat = viewModel::openContactChat,
            onEdit = viewModel::openEditForm,
            onDelete = viewModel::requestDelete,
            onActionError = viewModel::showMessage
        )
    }

    state.chatState?.let { chatState ->
        ContactChatDialog(
            chatState = chatState,
            onDismiss = viewModel::closeContactChat,
            onRefresh = viewModel::refreshContactChat,
            onSendMessage = viewModel::sendContactChatMessage,
            onSendVoice = viewModel::sendContactVoiceMessage,
            onActionError = viewModel::showMessage
        )
    }

    state.formState?.let { form ->
        ContactFormDialog(
            form = form,
            onUpdate = viewModel::updateForm,
            onSave = viewModel::saveForm,
            onDismiss = viewModel::dismissForm
        )
    }

    state.pendingDeleteContact?.let { pending ->
        DeleteContactConfirmDialog(
            contact = pending,
            onConfirm = viewModel::confirmDelete,
            onDismiss = viewModel::cancelDelete
        )
    }
}

@Composable
private fun SectionHeader(
    title: String,
    count: Int,
    accent: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "($count)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ContactRowCard(
    contact: Contact,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val neu = LocalNeumorphicColors.current
    NeumorphicCard(
        cornerRadius = 18.dp,
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("contact_item_${contact.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            if (contact.isFavorite) {
                                listOf(Color(0xFFFFB300), neu.waterPrimary)
                            } else {
                                listOf(neu.waterPrimary, neu.waterAccent)
                            }
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = contact.initial,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = contact.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = contact.phone,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.testTag("contact_star_${contact.id}")
            ) {
                Icon(
                    imageVector = if (contact.isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = stringResource(R.string.contacts_cd_star),
                    tint = if (contact.isFavorite) Color(0xFFFFB300) else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun EmptyContactsState(
    isSearching: Boolean,
    onAddFirst: () -> Unit,
    onImportPhone: () -> Unit,
    onRestoreTelegram: () -> Unit
) {
    val neu = LocalNeumorphicColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 48.dp, bottom = 96.dp),
        contentAlignment = Alignment.Center
    ) {
        NeumorphicCard(
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(26.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(neu.waterPrimary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Contacts,
                        contentDescription = null,
                        tint = neu.waterPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Text(
                    text = if (isSearching) "No matching contacts" else stringResource(R.string.contacts_empty_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = if (isSearching) {
                        "Try searching by a different name or phone number."
                    } else {
                        stringResource(R.string.contacts_empty_subtitle)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                if (!isSearching) {
                    Spacer(modifier = Modifier.height(4.dp))
                    NeumorphicButton(
                        onClick = onAddFirst,
                        accent = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("contacts_add_first_button")
                    ) {
                        Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.contacts_add_first), color = Color.White)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        NeumorphicButton(
                            onClick = onImportPhone,
                            accent = false,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Import Phone", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        NeumorphicButton(
                            onClick = onRestoreTelegram,
                            accent = false,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Restore Backup", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactsLoadingState() {
    val neu = LocalNeumorphicColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 48.dp, bottom = 96.dp)
            .testTag("contacts_loading_state"),
        contentAlignment = Alignment.Center
    ) {
        NeumorphicCard(
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(28.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(36.dp),
                    strokeWidth = 3.dp,
                    color = neu.waterPrimary
                )
                Text(
                    text = stringResource(R.string.contacts_loading_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.contacts_loading_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun ContactsErrorState(
    message: String,
    onRetry: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 48.dp, bottom = 96.dp)
            .testTag("contacts_error_state"),
        contentAlignment = Alignment.Center
    ) {
        NeumorphicCard(
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(28.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.contacts_sync_error_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                NeumorphicButton(
                    onClick = onRetry,
                    accent = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contacts_retry_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.common_retry), color = Color.White)
                }
            }
        }
    }
}
