package com.example.domain.repository

import android.net.Uri
import com.example.domain.model.Contact
import com.example.domain.model.ContactBackupResult
import com.example.domain.model.ContactImportResult
import com.example.domain.model.ContactRestoreResult
import kotlinx.coroutines.flow.Flow

interface ContactRepository {
    fun observeContacts(accountId: Long): Flow<List<Contact>>
    fun observeContactCount(accountId: Long): Flow<Int>
    suspend fun getAllContacts(accountId: Long): List<Contact>
    suspend fun findDuplicate(accountId: Long, phone: String, excludeId: Long? = null): Contact?
    suspend fun addContact(accountId: Long, contact: Contact): Long
    suspend fun updateContact(contact: Contact)
    suspend fun toggleFavorite(id: Long, isFavorite: Boolean)
    suspend fun deleteContact(id: Long)
    suspend fun importFromPhone(accountId: Long): Result<ContactImportResult>
    suspend fun importFromVcfUri(accountId: Long, uri: Uri): Result<ContactImportResult>
    suspend fun exportToVcfUri(accountId: Long, uri: Uri): Result<Int>
    suspend fun exportVcfToCache(accountId: Long): Result<String>
    suspend fun backupToSavedMessages(accountId: Long): Result<ContactBackupResult>
    suspend fun restoreFromSavedMessages(accountId: Long): Result<ContactImportResult>
    suspend fun syncFromSavedMessages(accountId: Long): Result<ContactRestoreResult>
    suspend fun syncFromTelegramContacts(accountId: Long): Result<ContactImportResult>
    suspend fun resolveContactChatId(accountId: Long, phone: String, note: String): Result<Long?>
    suspend fun loadContactChatMessages(accountId: Long, chatId: Long): Result<List<com.example.domain.model.ContactChatMessage>>
    suspend fun sendContactTextMessage(accountId: Long, chatId: Long, text: String): Result<com.example.domain.model.ContactChatMessage>
    suspend fun sendContactVoiceMessage(accountId: Long, chatId: Long, localPath: String, durationSec: Int): Result<com.example.domain.model.ContactChatMessage>
}
