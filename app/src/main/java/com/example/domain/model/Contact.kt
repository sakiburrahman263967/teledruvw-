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
        get() = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "#"
}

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
