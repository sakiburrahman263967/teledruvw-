package com.example.data.repo

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import com.example.BuildConfig
import com.example.data.db.dao.ContactDao
import com.example.data.db.entity.ContactEntity
import com.example.data.tdlib.TdLibManager
import com.example.domain.model.Contact
import com.example.domain.model.ContactBackupResult
import com.example.domain.model.ContactImportResult
import com.example.domain.model.ContactRestoreResult
import com.example.domain.model.ParsedContact
import com.example.domain.repository.ContactRepository
import com.example.util.VCardHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ContactRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val contactDao: ContactDao,
    private val tdLibManager: TdLibManager
) : ContactRepository {

    override fun observeContacts(accountId: Long): Flow<List<Contact>> {
        return contactDao.observeByAccount(accountId).map { list ->
            list.map { it.toDomain() }
        }
    }

    override fun observeContactCount(accountId: Long): Flow<Int> =
        contactDao.observeCountByAccount(accountId)

    override suspend fun getAllContacts(accountId: Long): List<Contact> =
        contactDao.getAllByAccount(accountId).map { it.toDomain() }

    override suspend fun findDuplicate(
        accountId: Long,
        phone: String,
        excludeId: Long?
    ): Contact? = withContext(Dispatchers.IO) {
        val targetNorm = VCardHelper.normalizePhone(phone)
        if (targetNorm.isEmpty()) return@withContext null
        contactDao.getAllByAccount(accountId)
            .firstOrNull { entity ->
                (excludeId == null || entity.id != excludeId) &&
                    VCardHelper.isSamePhone(entity.normalizedPhone, targetNorm)
            }
            ?.toDomain()
    }

    override suspend fun addContact(accountId: Long, contact: Contact): Long =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val normalized = VCardHelper.normalizePhone(contact.phone)
            contactDao.insert(
                ContactEntity(
                    accountId = accountId,
                    name = contact.name.trim(),
                    phone = contact.phone.trim(),
                    normalizedPhone = normalized,
                    email = contact.email.trim(),
                    address = contact.address.trim(),
                    note = contact.note.trim(),
                    isFavorite = contact.isFavorite,
                    photoUri = contact.photoUri,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }

    override suspend fun updateContact(contact: Contact) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val normalized = VCardHelper.normalizePhone(contact.phone)
        contactDao.update(
            ContactEntity(
                id = contact.id,
                accountId = contact.accountId,
                name = contact.name.trim(),
                phone = contact.phone.trim(),
                normalizedPhone = normalized,
                email = contact.email.trim(),
                address = contact.address.trim(),
                note = contact.note.trim(),
                isFavorite = contact.isFavorite,
                photoUri = contact.photoUri,
                createdAt = contact.createdAt,
                updatedAt = now
            )
        )
    }

    override suspend fun toggleFavorite(id: Long, isFavorite: Boolean) = withContext(Dispatchers.IO) {
        contactDao.setFavorite(id, isFavorite, System.currentTimeMillis())
    }

    override suspend fun deleteContact(id: Long) = withContext(Dispatchers.IO) {
        contactDao.deleteById(id)
    }

    override suspend fun importFromPhone(accountId: Long): Result<ContactImportResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val parsed = mutableListOf<ParsedContact>()
                val projection = arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                )
                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    projection,
                    null,
                    null,
                    "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
                )?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val phoneIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    while (cursor.moveToNext()) {
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
                        val phone = if (phoneIdx >= 0) cursor.getString(phoneIdx).orEmpty().trim() else ""
                        if (phone.isNotBlank()) {
                            parsed.add(ParsedContact(name = name.ifBlank { phone }, phone = phone))
                        }
                    }
                } ?: error("Unable to read device contacts")
                importParsedList(accountId, parsed)
            }
        }

    override suspend fun importFromVcfUri(accountId: Long, uri: Uri): Result<ContactImportResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val content = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    ?: error("Could not read selected .vcf file")
                val parsed = VCardHelper.parseVCard(content)
                if (parsed.isEmpty()) {
                    error("No valid contacts found in this .vcf file")
                }
                importParsedList(accountId, parsed)
            }
        }

    override suspend fun exportToVcfUri(accountId: Long, uri: Uri): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val contacts = getAllContacts(accountId)
                require(contacts.isNotEmpty()) { "No contacts to export" }
                val vcf = VCardHelper.exportToVCard(contacts)
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(vcf.toByteArray(Charsets.UTF_8))
                } ?: error("Could not write .vcf file")
                contacts.size
            }
        }

    override suspend fun exportVcfToCache(accountId: Long): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val contacts = getAllContacts(accountId)
                require(contacts.isNotEmpty()) { "No contacts to export" }
                val vcf = VCardHelper.exportToVCard(contacts)
                val outDir = File(context.cacheDir, "contacts_export").apply { mkdirs() }
                val outFile = File(outDir, VCardHelper.BACKUP_FILE_NAME)
                outFile.writeText(vcf, Charsets.UTF_8)
                outFile.absolutePath
            }
        }

    override suspend fun backupToSavedMessages(accountId: Long): Result<ContactBackupResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val contacts = getAllContacts(accountId)
                require(contacts.isNotEmpty()) { "Add at least one contact before backing up" }
                val savedChatId = tdLibManager.getSavedMessagesChatId(accountId)
                val vcf = VCardHelper.exportToVCard(contacts)
                val backupDir = File(context.cacheDir, "contacts_backup").apply { mkdirs() }
                val backupFile = File(backupDir, VCardHelper.BACKUP_FILE_NAME)
                backupFile.writeText(vcf, Charsets.UTF_8)

                val caption = "Teledruvw Contacts Backup v${BuildConfig.VERSION_NAME} (${contacts.size} contacts)"
                val msg = tdLibManager.sendFileMessage(
                    accountId = accountId,
                    chatId = savedChatId,
                    localPath = backupFile.absolutePath,
                    mime = VCardHelper.VCARD_MIME,
                    caption = caption
                )
                ContactBackupResult(
                    fileName = backupFile.name,
                    contactCount = contacts.size,
                    messageId = msg.id
                )
            }
        }

    override suspend fun restoreFromSavedMessages(accountId: Long): Result<ContactImportResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val res = syncFromSavedMessages(accountId).getOrThrow()
                if (!res.foundBackup) {
                    error("No Teledruvw contacts backup (.vcf) found in Saved Messages")
                }
                if (res.added == 0 && res.skippedDuplicates == 0 && res.invalidSkipped == 0) {
                    error("The backup file in Saved Messages contains no valid contacts")
                }
                ContactImportResult(
                    added = res.added,
                    skippedDuplicates = res.skippedDuplicates,
                    invalidSkipped = res.invalidSkipped
                )
            }
        }

    override suspend fun syncFromSavedMessages(accountId: Long): Result<ContactRestoreResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val backupMsg = tdLibManager.findLatestContactsBackup(accountId)
                    ?: return@runCatching ContactRestoreResult(foundBackup = false)
                val file = backupMsg.file
                    ?: return@runCatching ContactRestoreResult(foundBackup = false)
                val localPath = if (file.isDownloaded && !file.localPath.isNullOrBlank() && File(file.localPath).exists()) {
                    file.localPath
                } else {
                    tdLibManager.downloadFileToLocalPath(accountId, file.fileId)
                }
                val content = File(localPath).readText(Charsets.UTF_8)
                val parsed = VCardHelper.parseVCard(content)
                if (parsed.isEmpty()) {
                    return@runCatching ContactRestoreResult(
                        foundBackup = true,
                        fileName = file.name.ifBlank { VCardHelper.BACKUP_FILE_NAME }
                    )
                }
                val imported = importParsedList(accountId, parsed)
                ContactRestoreResult(
                    foundBackup = true,
                    fileName = file.name.ifBlank { VCardHelper.BACKUP_FILE_NAME },
                    added = imported.added,
                    skippedDuplicates = imported.skippedDuplicates,
                    invalidSkipped = imported.invalidSkipped
                )
            }
        }

    override suspend fun syncFromTelegramContacts(accountId: Long): Result<ContactImportResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val parsed = tdLibManager.getTelegramContacts(accountId)
                if (parsed.isEmpty()) {
                    ContactImportResult(added = 0, skippedDuplicates = 0, invalidSkipped = 0)
                } else {
                    importParsedList(accountId, parsed)
                }
            }
        }

    override suspend fun resolveContactChatId(accountId: Long, phone: String, note: String): Result<Long?> =
        withContext(Dispatchers.IO) {
            runCatching { tdLibManager.resolveContactChatId(accountId, phone, note) }
        }

    override suspend fun loadContactChatMessages(
        accountId: Long,
        chatId: Long
    ): Result<List<com.example.domain.model.ContactChatMessage>> =
        withContext(Dispatchers.IO) {
            runCatching { tdLibManager.loadContactChatMessages(accountId, chatId) }
        }

    override suspend fun sendContactTextMessage(
        accountId: Long,
        chatId: Long,
        text: String
    ): Result<com.example.domain.model.ContactChatMessage> =
        withContext(Dispatchers.IO) {
            runCatching { tdLibManager.sendContactTextMessage(accountId, chatId, text) }
        }

    override suspend fun sendContactVoiceMessage(
        accountId: Long,
        chatId: Long,
        localPath: String,
        durationSec: Int
    ): Result<com.example.domain.model.ContactChatMessage> =
        withContext(Dispatchers.IO) {
            runCatching { tdLibManager.sendContactVoiceMessage(accountId, chatId, localPath, durationSec) }
        }

    private suspend fun importParsedList(
        accountId: Long,
        parsed: List<ParsedContact>
    ): ContactImportResult {
        val existingNorms = contactDao.getAllByAccount(accountId)
            .map { it.normalizedPhone }
            .toMutableList()
        val toInsert = mutableListOf<ContactEntity>()
        var skippedDuplicates = 0
        var invalidSkipped = 0
        val now = System.currentTimeMillis()

        for (item in parsed) {
            val norm = VCardHelper.normalizePhone(item.phone)
            if (norm.length < 6) {
                invalidSkipped++
                continue
            }
            val isDup = existingNorms.any { VCardHelper.isSamePhone(it, norm) }
            if (isDup) {
                skippedDuplicates++
                continue
            }
            existingNorms.add(norm)
            toInsert.add(
                ContactEntity(
                    accountId = accountId,
                    name = item.name.trim().ifBlank { item.phone.trim() },
                    phone = item.phone.trim(),
                    normalizedPhone = norm,
                    email = item.email.trim(),
                    address = item.address.trim(),
                    note = item.note.trim(),
                    isFavorite = item.isFavorite,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }
        if (toInsert.isNotEmpty()) {
            contactDao.insertAll(toInsert)
        }
        return ContactImportResult(
            added = toInsert.size,
            skippedDuplicates = skippedDuplicates,
            invalidSkipped = invalidSkipped
        )
    }

    private fun ContactEntity.toDomain() = Contact(
        id = id,
        accountId = accountId,
        name = name,
        phone = phone,
        normalizedPhone = normalizedPhone,
        email = email,
        address = address,
        note = note,
        isFavorite = isFavorite,
        photoUri = photoUri,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}
