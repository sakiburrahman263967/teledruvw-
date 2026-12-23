package com.example.presentation.contacts

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.domain.model.Contact
import com.example.domain.repository.AccountRepository
import com.example.domain.repository.ContactRepository
import com.example.util.VCardHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ContactFormState(
    val editingContact: Contact? = null,
    val name: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val note: String = "",
    val isFavorite: Boolean = false,
    val nameError: String? = null,
    val phoneError: String? = null,
    val duplicateMatch: Contact? = null
)

data class ContactChatState(
    val contact: Contact,
    val chatId: Long? = null,
    val messages: List<com.example.domain.model.ContactChatMessage> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isSending: Boolean = false,
    val notFoundOnTelegram: Boolean = false,
    val errorMessage: String? = null
)

data class ContactsUiState(
    val accountId: Long = 0L,
    val allContacts: List<Contact> = emptyList(),
    val favoriteContacts: List<Contact> = emptyList(),
    val regularContacts: List<Contact> = emptyList(),
    val searchQuery: String = "",
    val selectedContact: Contact? = null,
    val chatState: ContactChatState? = null,
    val formState: ContactFormState? = null,
    val pendingDeleteContact: Contact? = null,
    val isBusy: Boolean = false,
    val busyMessage: String? = null,
    val isInitialLoading: Boolean = true,
    val isSyncing: Boolean = false,
    val loadError: String? = null,
    val syncedFromTelegram: Boolean = false,
    val lastSyncedAdded: Int = 0,
    val lastSyncedFileName: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ContactsViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val contactRepository: ContactRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ContactsUiState())
    val uiState: StateFlow<ContactsUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var rawContacts: List<Contact> = emptyList()
    private var lastSyncedAccountId: Long = -1L

    init {
        viewModelScope.launch {
            accountRepository.observeCurrentAccount()
                .flatMapLatest { account ->
                    val accId = account?.id ?: 0L
                    _uiState.update { it.copy(accountId = accId) }
                    if (accId > 0L) contactRepository.observeContacts(accId) else flowOf(emptyList())
                }
                .collect { contacts ->
                    rawContacts = contacts
                    applyFilter(_uiState.value.searchQuery, contacts)
                    if (contacts.isNotEmpty() && _uiState.value.isInitialLoading) {
                        _uiState.update { it.copy(isInitialLoading = false) }
                    }
                }
        }
    }

    fun onScreenOpened(hasReadContactsPermission: Boolean) {
        val currentAcc = _uiState.value.accountId
        if (currentAcc > 0L && currentAcc == lastSyncedAccountId) return
        syncAllSources(hasReadContactsPermission = hasReadContactsPermission, isManualRetry = false)
    }

    fun retryLoadAndSync(hasReadContactsPermission: Boolean) {
        syncAllSources(hasReadContactsPermission = hasReadContactsPermission, isManualRetry = true)
    }

    private fun syncAllSources(hasReadContactsPermission: Boolean, isManualRetry: Boolean) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isInitialLoading = it.allContacts.isEmpty(),
                    isSyncing = true,
                    loadError = null
                )
            }

            val accountId = _uiState.value.accountId.takeIf { it > 0L }
                ?: runCatching { accountRepository.observeCurrentAccount().firstOrNullId() }.getOrDefault(0L)

            if (accountId <= 0L) {
                _uiState.update {
                    it.copy(
                        isInitialLoading = false,
                        isSyncing = false,
                        loadError = "No active Telegram account. Please sign in to load contacts."
                    )
                }
                return@launch
            }

            lastSyncedAccountId = accountId
            var syncError: String? = null

            // 1. Ensure local contacts are loaded immediately from Room
            runCatching { contactRepository.getAllContacts(accountId) }
                .onSuccess { localList ->
                    rawContacts = localList
                    applyFilter(_uiState.value.searchQuery, localList)
                }
                .onFailure { err ->
                    syncError = err.message ?: "Failed to read local contacts."
                }

            // 2. Automatically check & restore from Telegram Saved Messages backup
            var totalAddedFromTelegram = 0
            var foundTelegramSource = false
            var telegramBackupErr: String? = null
            if (syncError == null) {
                contactRepository.syncFromSavedMessages(accountId)
                    .onSuccess { res ->
                        if (res.foundBackup) {
                            foundTelegramSource = true
                            totalAddedFromTelegram += res.added
                            _uiState.update {
                                it.copy(
                                    syncedFromTelegram = true,
                                    lastSyncedAdded = totalAddedFromTelegram,
                                    lastSyncedFileName = res.fileName
                                )
                            }
                        }
                    }
                    .onFailure { err ->
                        telegramBackupErr = err.message ?: "Saved Messages backup check failed"
                    }

                // 3. Automatically sync real Telegram account contacts (TdApi.GetContacts)
                var telegramContactsErr: String? = null
                contactRepository.syncFromTelegramContacts(accountId)
                    .onSuccess { res ->
                        if (res.added > 0 || res.skippedDuplicates > 0) {
                            foundTelegramSource = true
                            totalAddedFromTelegram += res.added
                            _uiState.update {
                                it.copy(
                                    syncedFromTelegram = true,
                                    lastSyncedAdded = totalAddedFromTelegram,
                                    lastSyncedFileName = it.lastSyncedFileName ?: "Telegram Contacts"
                                )
                            }
                        }
                    }
                    .onFailure { err ->
                        telegramContactsErr = err.message ?: "Telegram contacts sync failed"
                    }

                if (totalAddedFromTelegram > 0) {
                    runCatching { contactRepository.getAllContacts(accountId) }.getOrNull()?.let { refreshed ->
                        rawContacts = refreshed
                        applyFilter(_uiState.value.searchQuery, refreshed)
                    }
                    emitMessage(
                        "Synced $totalAddedFromTelegram ${if (totalAddedFromTelegram == 1) "contact" else "contacts"} from Telegram"
                    )
                } else if (isManualRetry && telegramBackupErr == null && telegramContactsErr == null) {
                    emitMessage(
                        if (foundTelegramSource) {
                            "Contacts are already up to date with Telegram"
                        } else {
                            "No Telegram contacts or Saved Messages backup found"
                        }
                    )
                }

                if (telegramBackupErr != null && telegramContactsErr != null) {
                    syncError = "Could not sync from Telegram: $telegramContactsErr"
                    if (isManualRetry) emitMessage(syncError.orEmpty())
                }
            }

            // 4. Automatically import phone contacts if READ_CONTACTS permission is already granted
            if (hasReadContactsPermission) {
                contactRepository.importFromPhone(accountId)
                    .onSuccess { res ->
                        if (res.added > 0) {
                            runCatching { contactRepository.getAllContacts(accountId) }.getOrNull()?.let { refreshed ->
                                rawContacts = refreshed
                                applyFilter(_uiState.value.searchQuery, refreshed)
                            }
                            emitMessage("Imported ${res.added} phone ${if (res.added == 1) "contact" else "contacts"}")
                        }
                    }
                    .onFailure { err ->
                        if (syncError == null && isManualRetry) {
                            syncError = err.message ?: "Failed to read device contacts"
                        }
                    }
            }

            _uiState.update {
                it.copy(
                    isInitialLoading = false,
                    isSyncing = false,
                    loadError = syncError
                )
            }
        }
    }

    private suspend fun kotlinx.coroutines.flow.Flow<com.example.domain.model.Account?>.firstOrNullId(): Long {
        var found = 0L
        runCatching {
            kotlinx.coroutines.withTimeoutOrNull(2500L) {
                collect { acc ->
                    if (acc != null && acc.id > 0L) {
                        found = acc.id
                        throw kotlinx.coroutines.CancellationException("Account resolved")
                    }
                }
            }
        }
        return found
    }

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        applyFilter(query, rawContacts)
    }

    private fun applyFilter(query: String, contacts: List<Contact>) {
        val trimmed = query.trim().lowercase()
        val queryDigits = VCardHelper.normalizePhone(query)
        val filtered = if (trimmed.isEmpty()) {
            contacts
        } else {
            contacts.filter { contact ->
                contact.name.lowercase().contains(trimmed) ||
                    contact.phone.lowercase().contains(trimmed) ||
                    (queryDigits.isNotEmpty() && contact.normalizedPhone.contains(queryDigits)) ||
                    contact.email.lowercase().contains(trimmed)
            }
        }
        val sorted = filtered.sortedBy { it.name.lowercase() }
        val currentSelectedId = _uiState.value.selectedContact?.id
        val refreshedSelected = currentSelectedId?.let { id -> contacts.firstOrNull { it.id == id } }
        _uiState.update {
            it.copy(
                allContacts = contacts,
                favoriteContacts = sorted.filter { c -> c.isFavorite },
                regularContacts = sorted.filterNot { c -> c.isFavorite },
                selectedContact = refreshedSelected
            )
        }
    }

    fun openContactDetail(contact: Contact) {
        _uiState.update { it.copy(selectedContact = contact) }
    }

    fun closeContactDetail() {
        _uiState.update { it.copy(selectedContact = null) }
    }

    fun openContactChat(contact: Contact) {
        val accountId = _uiState.value.accountId
        if (accountId <= 0L) {
            emitMessage("Please sign in to a Telegram account first.")
            return
        }
        _uiState.update {
            it.copy(
                selectedContact = null,
                chatState = ContactChatState(contact = contact, isLoading = true)
            )
        }
        viewModelScope.launch {
            contactRepository.resolveContactChatId(accountId, contact.phone, contact.note)
                .onSuccess { chatId ->
                    if (chatId == null) {
                        _uiState.update { st ->
                            val cur = st.chatState ?: return@update st
                            if (cur.contact.id != contact.id) return@update st
                            st.copy(chatState = cur.copy(isLoading = false, notFoundOnTelegram = true))
                        }
                        return@onSuccess
                    }
                    contactRepository.loadContactChatMessages(accountId, chatId)
                        .onSuccess { msgs ->
                            _uiState.update { st ->
                                val cur = st.chatState ?: return@update st
                                if (cur.contact.id != contact.id) return@update st
                                st.copy(
                                    chatState = cur.copy(
                                        chatId = chatId,
                                        messages = msgs,
                                        isLoading = false,
                                        errorMessage = null
                                    )
                                )
                            }
                        }
                        .onFailure { err ->
                            _uiState.update { st ->
                                val cur = st.chatState ?: return@update st
                                if (cur.contact.id != contact.id) return@update st
                                st.copy(
                                    chatState = cur.copy(
                                        chatId = chatId,
                                        isLoading = false,
                                        errorMessage = err.message ?: "Could not load chat history"
                                    )
                                )
                            }
                        }
                }
                .onFailure { err ->
                    _uiState.update { st ->
                        val cur = st.chatState ?: return@update st
                        if (cur.contact.id != contact.id) return@update st
                        st.copy(
                            chatState = cur.copy(
                                isLoading = false,
                                errorMessage = err.message ?: "Could not open Telegram chat"
                            )
                        )
                    }
                }
        }
    }

    fun closeContactChat() {
        _uiState.update { it.copy(chatState = null) }
    }

    fun refreshContactChat() {
        val current = _uiState.value.chatState ?: return
        val accountId = _uiState.value.accountId
        val chatId = current.chatId
        if (chatId == null) {
            openContactChat(current.contact)
            return
        }
        viewModelScope.launch {
            _uiState.update { st ->
                val cur = st.chatState ?: return@update st
                st.copy(chatState = cur.copy(isRefreshing = true))
            }
            contactRepository.loadContactChatMessages(accountId, chatId)
                .onSuccess { msgs ->
                    _uiState.update { st ->
                        val cur = st.chatState ?: return@update st
                        if (cur.chatId != chatId) return@update st
                        st.copy(chatState = cur.copy(messages = msgs, isRefreshing = false, errorMessage = null))
                    }
                }
                .onFailure { err ->
                    _uiState.update { st ->
                        val cur = st.chatState ?: return@update st
                        if (cur.chatId != chatId) return@update st
                        st.copy(chatState = cur.copy(isRefreshing = false, errorMessage = err.message))
                    }
                }
        }
    }

    fun sendContactChatMessage(text: String, onSent: () -> Unit) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val current = _uiState.value.chatState ?: return
        val chatId = current.chatId ?: return
        val accountId = _uiState.value.accountId
        if (current.isSending) return
        viewModelScope.launch {
            _uiState.update { st ->
                val cur = st.chatState ?: return@update st
                st.copy(chatState = cur.copy(isSending = true))
            }
            contactRepository.sendContactTextMessage(accountId, chatId, trimmed)
                .onSuccess { sent ->
                    onSent()
                    _uiState.update { st ->
                        val cur = st.chatState ?: return@update st
                        if (cur.chatId != chatId) return@update st
                        val updated = if (cur.messages.any { it.id == sent.id }) cur.messages else cur.messages + sent
                        st.copy(chatState = cur.copy(messages = updated, isSending = false))
                    }
                }
                .onFailure { err ->
                    _uiState.update { st ->
                        val cur = st.chatState ?: return@update st
                        st.copy(chatState = cur.copy(isSending = false))
                    }
                    emitMessage("Failed to send: ${err.message ?: "Telegram error"}")
                }
        }
    }

    fun sendContactVoiceMessage(localPath: String, durationSec: Int, onDone: () -> Unit) {
        val current = _uiState.value.chatState ?: run {
            runCatching { java.io.File(localPath).delete() }
            onDone()
            return
        }
        val chatId = current.chatId ?: run {
            runCatching { java.io.File(localPath).delete() }
            onDone()
            return
        }
        val accountId = _uiState.value.accountId
        if (current.isSending) {
            runCatching { java.io.File(localPath).delete() }
            onDone()
            return
        }
        viewModelScope.launch {
            _uiState.update { st ->
                val cur = st.chatState ?: return@update st
                st.copy(chatState = cur.copy(isSending = true))
            }
            try {
                contactRepository.sendContactVoiceMessage(accountId, chatId, localPath, durationSec)
                    .onSuccess { sent ->
                        _uiState.update { st ->
                            val cur = st.chatState ?: return@update st
                            if (cur.chatId != chatId) return@update st
                            val updated = if (cur.messages.any { it.id == sent.id }) cur.messages else cur.messages + sent
                            st.copy(chatState = cur.copy(messages = updated, isSending = false))
                        }
                        emitMessage("Voice message sent")
                    }
                    .onFailure { err ->
                        _uiState.update { st ->
                            val cur = st.chatState ?: return@update st
                            st.copy(chatState = cur.copy(isSending = false))
                        }
                        emitMessage("Failed to send voice: ${err.message ?: "Telegram error"}")
                    }
            } finally {
                runCatching { java.io.File(localPath).delete() }
                onDone()
            }
        }
    }

    fun openAddForm() {
        _uiState.update { it.copy(formState = ContactFormState()) }
    }

    fun openEditForm(contact: Contact) {
        _uiState.update {
            it.copy(
                selectedContact = null,
                formState = ContactFormState(
                    editingContact = contact,
                    name = contact.name,
                    phone = contact.phone,
                    email = contact.email,
                    address = contact.address,
                    note = contact.note,
                    isFavorite = contact.isFavorite
                )
            )
        }
    }

    fun dismissForm() {
        _uiState.update { it.copy(formState = null) }
    }

    fun updateForm(transform: (ContactFormState) -> ContactFormState) {
        _uiState.update { state ->
            val current = state.formState ?: return@update state
            state.copy(formState = transform(current).copy(duplicateMatch = null))
        }
    }

    fun saveForm(forceSaveDuplicate: Boolean = false) {
        val state = _uiState.value
        val form = state.formState ?: return
        val accountId = state.accountId
        if (accountId <= 0L) {
            emitMessage("Please sign in to a Telegram account first.")
            return
        }

        val nameTrim = form.name.trim()
        val phoneTrim = form.phone.trim()
        var nameErr: String? = null
        var phoneErr: String? = null

        if (nameTrim.isEmpty()) {
            nameErr = "Please enter a contact name."
        }
        if (!VCardHelper.isValidPhone(phoneTrim)) {
            phoneErr = "Enter a valid phone number (6–18 digits)."
        }
        if (nameErr != null || phoneErr != null) {
            _uiState.update {
                it.copy(formState = form.copy(nameError = nameErr, phoneError = phoneErr))
            }
            return
        }

        viewModelScope.launch {
            if (!forceSaveDuplicate) {
                val duplicate = contactRepository.findDuplicate(
                    accountId = accountId,
                    phone = phoneTrim,
                    excludeId = form.editingContact?.id
                )
                if (duplicate != null) {
                    _uiState.update {
                        it.copy(formState = form.copy(duplicateMatch = duplicate))
                    }
                    return@launch
                }
            }

            runCatching {
                val editing = form.editingContact
                if (editing == null) {
                    contactRepository.addContact(
                        accountId = accountId,
                        contact = Contact(
                            accountId = accountId,
                            name = nameTrim,
                            phone = phoneTrim,
                            normalizedPhone = VCardHelper.normalizePhone(phoneTrim),
                            email = form.email.trim(),
                            address = form.address.trim(),
                            note = form.note.trim(),
                            isFavorite = form.isFavorite
                        )
                    )
                } else {
                    contactRepository.updateContact(
                        editing.copy(
                            name = nameTrim,
                            phone = phoneTrim,
                            normalizedPhone = VCardHelper.normalizePhone(phoneTrim),
                            email = form.email.trim(),
                            address = form.address.trim(),
                            note = form.note.trim(),
                            isFavorite = form.isFavorite
                        )
                    )
                }
            }.onSuccess {
                _uiState.update { it.copy(formState = null) }
                emitMessage(if (form.editingContact == null) "Contact added" else "Contact updated")
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not save contact")
            }
        }
    }

    fun toggleFavorite(contact: Contact) {
        viewModelScope.launch {
            runCatching {
                contactRepository.toggleFavorite(contact.id, !contact.isFavorite)
            }.onFailure {
                emitMessage("Could not update favorite status")
            }
        }
    }

    fun requestDelete(contact: Contact) {
        _uiState.update { it.copy(pendingDeleteContact = contact) }
    }

    fun cancelDelete() {
        _uiState.update { it.copy(pendingDeleteContact = null) }
    }

    fun confirmDelete() {
        val target = _uiState.value.pendingDeleteContact ?: return
        viewModelScope.launch {
            runCatching {
                contactRepository.deleteContact(target.id)
            }.onSuccess {
                _uiState.update {
                    it.copy(
                        pendingDeleteContact = null,
                        selectedContact = if (it.selectedContact?.id == target.id) null else it.selectedContact
                    )
                }
                emitMessage("Deleted ${target.name}")
            }.onFailure {
                emitMessage("Failed to delete contact")
            }
        }
    }

    fun importFromPhone() {
        val accountId = _uiState.value.accountId
        if (accountId <= 0L) return
        runBusy("Importing phone contacts…") {
            contactRepository.importFromPhone(accountId)
                .onSuccess { res ->
                    emitMessage(formatImportSummary("Phone import", res.added, res.skippedDuplicates, res.invalidSkipped))
                }
                .onFailure { err ->
                    emitMessage(err.message ?: "Failed to import phone contacts")
                }
        }
    }

    fun importFromVcf(uri: Uri) {
        val accountId = _uiState.value.accountId
        if (accountId <= 0L) return
        runBusy("Importing .vcf contacts…") {
            contactRepository.importFromVcfUri(accountId, uri)
                .onSuccess { res ->
                    emitMessage(formatImportSummary("vCard import", res.added, res.skippedDuplicates, res.invalidSkipped))
                }
                .onFailure { err ->
                    emitMessage(err.message ?: "Failed to import .vcf file")
                }
        }
    }

    fun exportToVcf(uri: Uri) {
        val accountId = _uiState.value.accountId
        if (accountId <= 0L) return
        runBusy("Exporting .vcf file…") {
            contactRepository.exportToVcfUri(accountId, uri)
                .onSuccess { count ->
                    emitMessage("Exported $count contacts to .vcf")
                }
                .onFailure { err ->
                    emitMessage(err.message ?: "Failed to export .vcf file")
                }
        }
    }

    fun backupToTelegram() {
        val accountId = _uiState.value.accountId
        if (accountId <= 0L) return
        runBusy("Backing up to Saved Messages…") {
            contactRepository.backupToSavedMessages(accountId)
                .onSuccess { res ->
                    emitMessage("Backed up ${res.contactCount} contacts to Saved Messages")
                }
                .onFailure { err ->
                    emitMessage(err.message ?: "Telegram backup failed")
                }
        }
    }

    fun restoreFromTelegram() {
        val accountId = _uiState.value.accountId
        if (accountId <= 0L) return
        runBusy("Restoring from Saved Messages…") {
            contactRepository.syncFromSavedMessages(accountId)
                .onSuccess { res ->
                    if (!res.foundBackup) {
                        emitMessage("No Teledruvw contacts backup (.vcf) found in Saved Messages")
                        return@onSuccess
                    }
                    _uiState.update {
                        it.copy(
                            syncedFromTelegram = true,
                            lastSyncedAdded = res.added,
                            lastSyncedFileName = res.fileName,
                            loadError = null
                        )
                    }
                    runCatching { contactRepository.getAllContacts(accountId) }.getOrNull()?.let { refreshed ->
                        rawContacts = refreshed
                        applyFilter(_uiState.value.searchQuery, refreshed)
                    }
                    emitMessage(formatImportSummary("Restore", res.added, res.skippedDuplicates, res.invalidSkipped))
                }
                .onFailure { err ->
                    val msg = err.message ?: "Telegram restore failed"
                    _uiState.update { it.copy(loadError = msg) }
                    emitMessage(msg)
                }
        }
    }

    fun showMessage(message: String) {
        emitMessage(message)
    }

    private fun runBusy(label: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyMessage = label) }
            try {
                block()
            } finally {
                _uiState.update { it.copy(isBusy = false, busyMessage = null) }
            }
        }
    }

    private fun formatImportSummary(prefix: String, added: Int, dup: Int, invalid: Int): String {
        val parts = mutableListOf("$added added")
        if (dup > 0) parts.add("$dup duplicates skipped")
        if (invalid > 0) parts.add("$invalid invalid skipped")
        return "$prefix: ${parts.joinToString(", ")}"
    }

    private fun emitMessage(text: String) {
        _messages.tryEmit(text)
    }
}
