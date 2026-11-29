package com.example.data.tdlib

import com.example.domain.model.FolderType

sealed interface TdUpdate {
    data class Authorization(val state: TdAuthState) : TdUpdate
    data class NewChat(val chat: TdChat) : TdUpdate
    data class ChatRemoved(val chatId: Long) : TdUpdate
    data class ChatTitle(val chatId: Long, val title: String) : TdUpdate
    data class ChatUnreadCount(val chatId: Long, val unreadCount: Int) : TdUpdate
    data class ChatLastMessage(val chatId: Long, val lastMessage: TdMessage?) : TdUpdate
    data class NewMessage(val message: TdMessage) : TdUpdate
    data class MessagesDeleted(val chatId: Long, val messageIds: LongArray) : TdUpdate
    data class MessageContentUpdated(val chatId: Long, val messageId: Long, val file: TdMessageFile?) : TdUpdate
    data class GroupMemberCount(val groupId: Long, val isSupergroup: Boolean, val memberCount: Int) : TdUpdate
    data class FileProgress(val file: TdFileInfo) : TdUpdate
    data class FileGenerationStart(
        val generationId: Long,
        val originalPath: String,
        val destinationPath: String,
        val conversion: String
    ) : TdUpdate
    data class MessageSendSucceeded(val oldMessageId: Long, val message: TdMessage) : TdUpdate
    data class MessageSendFailed(val oldMessageId: Long, val errorMessage: String) : TdUpdate
}

sealed interface TdAuthState {
    data object WaitTdlibParameters : TdAuthState
    data object WaitEncryptionKey : TdAuthState
    data object WaitPhoneNumber : TdAuthState
    data class WaitCode(val codeLength: Int, val nextType: String) : TdAuthState
    data class WaitPassword(val hint: String) : TdAuthState
    data object Ready : TdAuthState
    data object Closing : TdAuthState
    data object Closed : TdAuthState
}

data class TdUser(
    val id: Long,
    val firstName: String,
    val lastName: String,
    val username: String?,
    val phoneNumber: String
) {
    val fullName: String
        get() = listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Telegram User" }
}

data class TdChat(
    val id: Long,
    val title: String,
    val type: FolderType,
    val underlyingGroupId: Long = 0L,
    val isPrivateUserChat: Boolean = false,
    val privateUserId: Long = 0L,
    val unreadCount: Int = 0,
    val lastMessage: TdMessage? = null
)

data class TdFileInfo(
    val id: Int,
    val size: Long,
    val expectedSize: Long,
    val localPath: String?,
    val downloadedSize: Long,
    val downloadOffset: Long = 0L,
    val downloadedPrefixSize: Long = 0L,
    val isDownloadingActive: Boolean,
    val isDownloadingCompleted: Boolean,
    val uploadedSize: Long,
    val isUploadingActive: Boolean,
    val isUploadingCompleted: Boolean
) {
    val effectiveSize: Long get() = if (size > 0L) size else expectedSize
}

data class TdMessage(
    val id: Long,
    val chatId: Long,
    val dateMillis: Long,
    val file: TdMessageFile? = null
)

data class TdMessageFile(
    val fileId: Int,
    val name: String,
    val mime: String,
    val size: Long,
    val localPath: String?,
    val isDownloaded: Boolean,
    val thumbnailFileId: Int?,
    val thumbnailPath: String?,
    val supportsStreaming: Boolean? = null
)

data class StreamMetrics(
    val fileId: Int,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val isComplete: Boolean = false
)
