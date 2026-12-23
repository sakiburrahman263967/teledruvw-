package com.example.domain.model

data class Contact(
    val id: Long = 0L,
    val accountId: Long = 0L,
    val name: String,
    val phone: String,
    val normalizedPhone: String,
    val email: String = "",
    val address: String = "",
    val note: String = "",
    val isFavorite: Boolean = false,
    val photoUri: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val initial: String
        get() {
            val words = name.trim()
                .split(Regex("\\s+"))
                .map { it.trim { ch -> !ch.isLetterOrDigit() } }
                .filter { it.isNotEmpty() }
            return when {
                words.isEmpty() -> name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "#"
                words.size == 1 -> words[0].take(2).uppercase()
                else -> "${words[0].first()}${words[1].first()}".uppercase()
            }
        }
}

data class ContactChatMessage(
    val id: Long,
    val chatId: Long,
    val text: String,
    val dateMillis: Long,
    val isOutgoing: Boolean,
    val mediaLabel: String? = null,
    val mediaKind: String? = null,
    val mediaName: String? = null,
    val mediaSize: Long = 0L,
    val durationSec: Int = 0
)

data class ParsedContact(
    val name: String,
    val phone: String,
    val email: String = "",
    val address: String = "",
    val note: String = "",
    val isFavorite: Boolean = false
)

data class ContactImportResult(
    val added: Int,
    val skippedDuplicates: Int,
    val invalidSkipped: Int
)

data class ContactRestoreResult(
    val foundBackup: Boolean,
    val fileName: String? = null,
    val added: Int = 0,
    val skippedDuplicates: Int = 0,
    val invalidSkipped: Int = 0
)

data class ContactBackupResult(
    val fileName: String,
    val contactCount: Int,
    val messageId: Long
)
