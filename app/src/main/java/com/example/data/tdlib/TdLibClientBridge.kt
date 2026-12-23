package com.example.data.tdlib

import com.example.BuildConfig
import com.example.domain.model.FolderType
import kotlinx.coroutines.CompletableDeferred
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

class MissingTdLibException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
class TdApiException(val code: Int, override val message: String) : RuntimeException("TDLib error $code: $message")

class TdClientHandle internal constructor(
    internal val nativeClient: Client,
    internal val closed: AtomicBoolean = AtomicBoolean(false)
)

/**
 * Direct compile-time bridge over org.drinkless.tdlib.Client and TdApi (com.github.tdlibx:td:1.8.56).
 */
@Singleton
class TdLibClientBridge @Inject constructor() {

    private val nativeLoaded = AtomicBoolean(false)

    private fun ensureNativeLibraryLoaded() {
        if (nativeLoaded.get()) return
        synchronized(this) {
            if (nativeLoaded.get()) return
            try {
                System.loadLibrary("tdjni")
                nativeLoaded.set(true)
            } catch (t: UnsatisfiedLinkError) {
                throw MissingTdLibException(
                    "TDLib native library (libtdjni.so) could not be loaded for ABI ${android.os.Build.SUPPORTED_ABIS.joinToString()}: ${t.message}",
                    t
                )
            }
        }
    }

    fun createClient(
        onUpdate: (TdUpdate) -> Unit,
        onException: (Throwable) -> Unit
    ): TdClientHandle {
        ensureNativeLibraryLoaded()
        val updateHandler = Client.ResultHandler { obj ->
            if (obj != null) {
                parseUpdate(obj)?.let(onUpdate)
            }
        }
        val exceptionHandler = Client.ExceptionHandler { err ->
            if (err != null) onException(err)
        }
        val client = Client.create(updateHandler, exceptionHandler, exceptionHandler)
            ?: throw MissingTdLibException("Client.create returned null")
        return TdClientHandle(client)
    }

    suspend fun <R : TdApi.Object> send(handle: TdClientHandle, function: TdApi.Function<R>): R {
        if (handle.closed.get()) throw IllegalStateException("TDLib client already closed")
        val deferred = CompletableDeferred<R>()

        handle.nativeClient.send(
            function,
            Client.ResultHandler { result ->
                when (result) {
                    null -> deferred.completeExceptionally(TdApiException(-1, "Empty TDLib response"))
                    is TdApi.Error -> deferred.completeExceptionally(TdApiException(result.code, result.message ?: "TDLib error"))
                    else -> {
                        @Suppress("UNCHECKED_CAST")
                        deferred.complete(result as R)
                    }
                }
            },
            Client.ExceptionHandler { err ->
                if (!deferred.isCompleted && err != null) {
                    deferred.completeExceptionally(err)
                }
            }
        )
        return deferred.await()
    }

    fun executeLogVerbosity(level: Int = 1) {
        runCatching {
            ensureNativeLibraryLoaded()
            Client.execute(TdApi.SetLogVerbosityLevel(level))
        }
    }

    fun buildSetTdlibParameters(
        databaseDirectory: String,
        filesDirectory: String,
        databaseEncryptionKey: ByteArray,
        apiId: Int,
        apiHash: String
    ): TdApi.SetTdlibParameters = TdApi.SetTdlibParameters(
        false, // useTestDc
        databaseDirectory,
        filesDirectory,
        databaseEncryptionKey,
        true, // useFileDatabase
        true, // useChatInfoDatabase
        true, // useMessageDatabase
        false, // useSecretChats
        apiId,
        apiHash,
        "en",
        android.os.Build.MODEL ?: "Android",
        android.os.Build.VERSION.RELEASE ?: "14",
        BuildConfig.VERSION_NAME
    )

    fun buildSetPhoneNumber(phone: String): TdApi.SetAuthenticationPhoneNumber =
        TdApi.SetAuthenticationPhoneNumber(phone, TdApi.PhoneNumberAuthenticationSettings())

    fun buildCheckCode(code: String): TdApi.CheckAuthenticationCode =
        TdApi.CheckAuthenticationCode(code)

    fun buildCheckPassword(password: String): TdApi.CheckAuthenticationPassword =
        TdApi.CheckAuthenticationPassword(password)

    fun buildGetMe(): TdApi.GetMe = TdApi.GetMe()

    fun buildGetContacts(): TdApi.GetContacts = TdApi.GetContacts()

    fun buildGetUser(userId: Long): TdApi.GetUser = TdApi.GetUser(userId)

    fun buildSearchUserByPhoneNumber(phoneNumber: String): TdApi.SearchUserByPhoneNumber =
        TdApi.SearchUserByPhoneNumber(phoneNumber, true)

    fun buildSearchPublicChat(username: String): TdApi.SearchPublicChat =
        TdApi.SearchPublicChat(username)

    fun buildSendTextMessage(chatId: Long, text: String): TdApi.SendMessage =
        TdApi.SendMessage(
            chatId,
            null,
            null,
            null,
            null,
            TdApi.InputMessageText(TdApi.FormattedText(text, emptyArray()), null, false)
        )

    fun buildSendVoiceNoteMessage(chatId: Long, localPath: String, durationSec: Int): TdApi.SendMessage =
        TdApi.SendMessage(
            chatId,
            null,
            null,
            null,
            null,
            TdApi.InputMessageVoiceNote(
                TdApi.InputFileLocal(localPath),
                durationSec.coerceAtLeast(1),
                byteArrayOf(),
                TdApi.FormattedText("", emptyArray()),
                null
            )
        )

    fun buildLoadChats(limit: Int = 100): TdApi.LoadChats =
        TdApi.LoadChats(TdApi.ChatListMain(), limit)

    fun buildGetChats(limit: Int = 100): TdApi.GetChats =
        TdApi.GetChats(TdApi.ChatListMain(), limit)

    fun buildGetChat(chatId: Long): TdApi.GetChat = TdApi.GetChat(chatId)

    fun buildCreatePrivateChat(userId: Long): TdApi.CreatePrivateChat =
        TdApi.CreatePrivateChat(userId, false)

    fun buildOpenChat(chatId: Long): TdApi.OpenChat = TdApi.OpenChat(chatId)

    fun buildCloseChat(chatId: Long): TdApi.CloseChat = TdApi.CloseChat(chatId)

    fun buildGetChatHistory(
        chatId: Long,
        fromMessageId: Long,
        limit: Int,
        offset: Int = 0,
        onlyLocal: Boolean = false
    ): TdApi.GetChatHistory =
        TdApi.GetChatHistory(chatId, fromMessageId, offset, limit, onlyLocal)

    fun buildSearchChatMessages(
        chatId: Long,
        query: String,
        fromMessageId: Long,
        limit: Int,
        filter: TdApi.SearchMessagesFilter? = null
    ): TdApi.SearchChatMessages =
        TdApi.SearchChatMessages(chatId, null, query, null, fromMessageId, 0, limit, filter)

    fun buildCreateBasicGroup(title: String): TdApi.CreateNewBasicGroupChat =
        TdApi.CreateNewBasicGroupChat(longArrayOf(), title, 0)

    fun buildCreateChannel(
        title: String,
        description: String = "Teledruvw personal cloud folder"
    ): TdApi.CreateNewSupergroupChat =
        TdApi.CreateNewSupergroupChat(title, false, true, description, null, 0, false)

    fun buildSetChatTitle(chatId: Long, title: String): TdApi.SetChatTitle =
        TdApi.SetChatTitle(chatId, title)

    fun buildLeaveChat(chatId: Long): TdApi.LeaveChat = TdApi.LeaveChat(chatId)

    fun buildDeleteChatHistory(chatId: Long): TdApi.DeleteChatHistory =
        TdApi.DeleteChatHistory(chatId, true, false)

    fun buildDeleteMessages(chatId: Long, messageIds: LongArray): TdApi.DeleteMessages =
        TdApi.DeleteMessages(chatId, messageIds, true)

    fun buildDownloadFile(
        fileId: Int,
        priority: Int = 16,
        offset: Long = 0L,
        limit: Long = 0L
    ): TdApi.DownloadFile =
        TdApi.DownloadFile(fileId, priority, offset.coerceAtLeast(0L), limit.coerceAtLeast(0L), false)

    fun buildGetFile(fileId: Int): TdApi.GetFile = TdApi.GetFile(fileId)

    fun buildGetMessage(chatId: Long, messageId: Long): TdApi.GetMessage = TdApi.GetMessage(chatId, messageId)

    fun buildGetFileDownloadedPrefixSize(
        fileId: Int,
        offset: Long
    ): TdApi.GetFileDownloadedPrefixSize =
        TdApi.GetFileDownloadedPrefixSize(fileId, offset.coerceAtLeast(0L))

    fun buildCancelDownloadFile(fileId: Int): TdApi.CancelDownloadFile =
        TdApi.CancelDownloadFile(fileId, false)

    fun buildCancelUploadFile(fileId: Int): TdApi.CancelPreliminaryUploadFile =
        TdApi.CancelPreliminaryUploadFile(fileId)

    fun buildLogOut(): TdApi.LogOut = TdApi.LogOut()

    fun buildFinishFileGeneration(generationId: Long, errorMessage: String? = null): TdApi.FinishFileGeneration {
        val error = if (errorMessage != null) TdApi.Error(500, errorMessage) else null
        return TdApi.FinishFileGeneration(generationId, error)
    }

    fun buildSendFileMessage(chatId: Long, localPath: String, mime: String, caption: String = ""): TdApi.SendMessage {
        val inputFile = TdApi.InputFileLocal(localPath)
        val formattedText = TdApi.FormattedText(caption, emptyArray())
        val inputContent: TdApi.InputMessageContent = when {
            mime.startsWith("image/") && !mime.contains("gif") ->
                TdApi.InputMessagePhoto(inputFile, null, intArrayOf(), 0, 0, formattedText, false, null, false)
            mime.startsWith("video/") ->
                TdApi.InputMessageVideo(inputFile, null, null, 0, intArrayOf(), 0, 0, 0, true, formattedText, false, null, false)
            mime.startsWith("audio/") ->
                TdApi.InputMessageAudio(inputFile, null, 0, "", "", formattedText)
            else ->
                TdApi.InputMessageDocument(inputFile, null, false, formattedText)
        }
        return TdApi.SendMessage(chatId, null, null, null, null, inputContent)
    }

    fun buildClose(): TdApi.Close = TdApi.Close()

    fun parseUser(obj: TdApi.User): TdUser = TdUser(
        id = obj.id,
        firstName = obj.firstName.orEmpty(),
        lastName = obj.lastName.orEmpty(),
        username = obj.usernames?.activeUsernames?.firstOrNull()?.takeIf { it.isNotBlank() },
        phoneNumber = obj.phoneNumber.orEmpty()
    )

    fun parseChat(obj: TdApi.Chat): TdChat? {
        var folderType = FolderType.GROUP
        var groupId = 0L
        var isPrivateUser = false
        var privateUserId = 0L

        when (val chatType = obj.type) {
            is TdApi.ChatTypePrivate -> {
                isPrivateUser = true
                privateUserId = chatType.userId
                folderType = FolderType.SAVED_MESSAGES
            }
            is TdApi.ChatTypeBasicGroup -> {
                folderType = FolderType.GROUP
                groupId = chatType.basicGroupId
            }
            is TdApi.ChatTypeSupergroup -> {
                folderType = if (chatType.isChannel) FolderType.CHANNEL else FolderType.SUPERGROUP
                groupId = chatType.supergroupId
            }
            else -> return null
        }

        return TdChat(
            id = obj.id,
            title = obj.title.orEmpty(),
            type = folderType,
            underlyingGroupId = groupId,
            isPrivateUserChat = isPrivateUser,
            privateUserId = privateUserId,
            unreadCount = obj.unreadCount,
            lastMessage = obj.lastMessage?.let { parseMessage(it) }
        )
    }

    fun parseMessages(obj: TdApi.Messages): List<TdMessage> =
        obj.messages.orEmpty().mapNotNull { it?.let(::parseMessage) }

    fun parseFoundMessages(obj: TdApi.FoundChatMessages): List<TdMessage> =
        obj.messages.orEmpty().mapNotNull { it?.let(::parseMessage) }

    fun parseMessage(msg: TdApi.Message): TdMessage {
        val extracted = msg.content?.let { extractMessageFile(it, msg.id) }
        return TdMessage(
            id = msg.id,
            chatId = msg.chatId,
            dateMillis = msg.date * 1000L,
            file = extracted
        )
    }

    fun parseChatMessage(msg: TdApi.Message): com.example.domain.model.ContactChatMessage? {
        var text = ""
        var mediaLabel: String? = null
        var mediaKind: String? = null
        var mediaName: String? = null
        var mediaSize = 0L
        var durationSec = 0
        when (val content = msg.content) {
            is TdApi.MessageText -> text = content.text?.text.orEmpty().trim()
            is TdApi.MessagePhoto -> {
                mediaKind = "photo"
                mediaName = "Photo"
                mediaLabel = "Photo"
                mediaSize = content.photo?.sizes?.lastOrNull()?.photo?.size ?: 0L
                text = content.caption?.text.orEmpty().trim()
            }
            is TdApi.MessageVideo -> {
                mediaKind = "video"
                mediaName = content.video?.fileName?.ifBlank { "Video" } ?: "Video"
                mediaLabel = mediaName
                mediaSize = content.video?.video?.size ?: 0L
                durationSec = content.video?.duration ?: 0
                text = content.caption?.text.orEmpty().trim()
            }
            is TdApi.MessageAudio -> {
                mediaKind = "audio"
                val title = content.audio?.title?.takeIf { it.isNotBlank() }
                val performer = content.audio?.performer?.takeIf { it.isNotBlank() }
                mediaName = when {
                    title != null && performer != null -> "$performer — $title"
                    title != null -> title
                    else -> content.audio?.fileName?.ifBlank { "Audio" } ?: "Audio"
                }
                mediaLabel = mediaName
                mediaSize = content.audio?.audio?.size ?: 0L
                durationSec = content.audio?.duration ?: 0
                text = content.caption?.text.orEmpty().trim()
            }
            is TdApi.MessageVoiceNote -> {
                mediaKind = "voice"
                mediaName = "Voice message"
                mediaLabel = "Voice message"
                mediaSize = content.voiceNote?.voice?.size ?: 0L
                durationSec = content.voiceNote?.duration ?: 0
                text = content.caption?.text.orEmpty().trim()
            }
            is TdApi.MessageDocument -> {
                mediaKind = "document"
                mediaName = content.document?.fileName?.ifBlank { "File" } ?: "File"
                mediaLabel = mediaName
                mediaSize = content.document?.document?.size ?: 0L
                text = content.caption?.text.orEmpty().trim()
            }
            is TdApi.MessageContact -> {
                val name = listOf(content.contact?.firstName, content.contact?.lastName)
                    .filterNotNull().joinToString(" ").trim()
                mediaKind = "contact"
                mediaName = if (name.isNotBlank()) name else "Shared contact"
                mediaLabel = mediaName
            }
            is TdApi.MessageLocation -> {
                mediaKind = "location"
                mediaName = "Location"
                mediaLabel = "Location"
            }
            is TdApi.MessageSticker -> {
                mediaKind = "sticker"
                mediaName = content.sticker?.emoji?.let { "$it Sticker" } ?: "Sticker"
                mediaLabel = mediaName
            }
            else -> if (content != null) {
                mediaKind = "document"
                mediaName = "Attachment"
                mediaLabel = "Attachment"
            }
        }
        if (text.isEmpty() && mediaLabel == null) return null
        return com.example.domain.model.ContactChatMessage(
            id = msg.id,
            chatId = msg.chatId,
            text = text,
            dateMillis = msg.date * 1000L,
            isOutgoing = msg.isOutgoing,
            mediaLabel = mediaLabel,
            mediaKind = mediaKind,
            mediaName = mediaName,
            mediaSize = mediaSize,
            durationSec = durationSec
        )
    }

    fun parseFileInfo(file: TdApi.File): TdFileInfo {
        val local = file.local
        val remote = file.remote
        return TdFileInfo(
            id = file.id,
            size = file.size,
            expectedSize = file.expectedSize,
            localPath = local?.path?.takeIf { it.isNotBlank() },
            downloadedSize = local?.downloadedSize ?: 0L,
            downloadOffset = local?.downloadOffset ?: 0L,
            downloadedPrefixSize = local?.downloadedPrefixSize ?: 0L,
            isDownloadingActive = local?.isDownloadingActive ?: false,
            isDownloadingCompleted = local?.isDownloadingCompleted ?: false,
            uploadedSize = remote?.uploadedSize ?: 0L,
            isUploadingActive = remote?.isUploadingActive ?: false,
            isUploadingCompleted = remote?.isUploadingCompleted ?: false
        )
    }

    private fun parseUpdate(obj: TdApi.Object): TdUpdate? {
        return when (obj) {
            is TdApi.UpdateAuthorizationState -> parseAuthState(obj.authorizationState)?.let { TdUpdate.Authorization(it) }
            is TdApi.UpdateNewChat -> parseChat(obj.chat)?.let { TdUpdate.NewChat(it) }
            is TdApi.UpdateChatRemovedFromList -> if (obj.chatList is TdApi.ChatListMain) {
                TdUpdate.ChatRemoved(chatId = obj.chatId)
            } else {
                null
            }
            is TdApi.UpdateChatPosition -> if (obj.position.list is TdApi.ChatListMain && obj.position.order == 0L) {
                TdUpdate.ChatRemoved(chatId = obj.chatId)
            } else {
                null
            }
            is TdApi.UpdateChatTitle -> TdUpdate.ChatTitle(chatId = obj.chatId, title = obj.title.orEmpty())
            is TdApi.UpdateChatReadInbox -> TdUpdate.ChatUnreadCount(chatId = obj.chatId, unreadCount = obj.unreadCount)
            is TdApi.UpdateChatLastMessage -> TdUpdate.ChatLastMessage(
                chatId = obj.chatId,
                lastMessage = obj.lastMessage?.let(::parseMessage)
            )
            is TdApi.UpdateNewMessage -> TdUpdate.NewMessage(message = parseMessage(obj.message))
            is TdApi.UpdateDeleteMessages -> if (!obj.fromCache && obj.messageIds != null) {
                TdUpdate.MessagesDeleted(chatId = obj.chatId, messageIds = obj.messageIds)
            } else {
                null
            }
            is TdApi.UpdateMessageContent -> TdUpdate.MessageContentUpdated(
                chatId = obj.chatId,
                messageId = obj.messageId,
                file = obj.newContent?.let { extractMessageFile(it, obj.messageId) }
            )
            is TdApi.UpdateBasicGroup -> TdUpdate.GroupMemberCount(
                groupId = obj.basicGroup.id,
                isSupergroup = false,
                memberCount = obj.basicGroup.memberCount
            )
            is TdApi.UpdateSupergroup -> TdUpdate.GroupMemberCount(
                groupId = obj.supergroup.id,
                isSupergroup = true,
                memberCount = obj.supergroup.memberCount
            )
            is TdApi.UpdateFile -> TdUpdate.FileProgress(parseFileInfo(obj.file))
            is TdApi.UpdateFileGenerationStart -> TdUpdate.FileGenerationStart(
                generationId = obj.generationId,
                originalPath = obj.originalPath.orEmpty(),
                destinationPath = obj.destinationPath.orEmpty(),
                conversion = obj.conversion.orEmpty()
            )
            is TdApi.UpdateMessageSendSucceeded -> TdUpdate.MessageSendSucceeded(
                oldMessageId = obj.oldMessageId,
                message = parseMessage(obj.message)
            )
            is TdApi.UpdateMessageSendFailed -> TdUpdate.MessageSendFailed(
                oldMessageId = obj.oldMessageId,
                errorMessage = obj.error?.message ?: "Send failed"
            )
            else -> null
        }
    }

    private fun parseAuthState(state: TdApi.AuthorizationState): TdAuthState? {
        return when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> TdAuthState.WaitTdlibParameters
            is TdApi.AuthorizationStateWaitPhoneNumber -> TdAuthState.WaitPhoneNumber
            is TdApi.AuthorizationStateWaitCode -> {
                val info = state.codeInfo
                val codeLen = when (val t = info?.type) {
                    is TdApi.AuthenticationCodeTypeTelegramMessage -> t.length
                    is TdApi.AuthenticationCodeTypeSms -> t.length
                    is TdApi.AuthenticationCodeTypeFragment -> t.length
                    is TdApi.AuthenticationCodeTypeFirebaseAndroid -> t.length
                    else -> 5
                }.takeIf { it > 0 } ?: 5
                val next = info?.nextType?.javaClass?.simpleName ?: "Telegram"
                TdAuthState.WaitCode(codeLength = codeLen, nextType = next)
            }
            is TdApi.AuthorizationStateWaitPassword -> TdAuthState.WaitPassword(
                hint = state.passwordHint.orEmpty()
            )
            is TdApi.AuthorizationStateReady -> TdAuthState.Ready
            is TdApi.AuthorizationStateClosing -> TdAuthState.Closing
            is TdApi.AuthorizationStateClosed -> TdAuthState.Closed
            else -> null
        }
    }

    private fun extractMessageFile(content: TdApi.MessageContent, messageId: Long): TdMessageFile? {
        return when (content) {
            is TdApi.MessageDocument -> {
                val doc = content.document ?: return null
                val tdFile = doc.document ?: return null
                val file = parseFileInfo(tdFile)
                val thumb = doc.thumbnail?.file?.let(::parseFileInfo)
                val rawName = doc.fileName.orEmpty().ifBlank { "Document_$messageId" }
                val rawMime = doc.mimeType.orEmpty().ifBlank { inferMimeFromFileName(rawName) }
                TdMessageFile(
                    fileId = file.id,
                    name = rawName,
                    mime = rawMime,
                    size = file.effectiveSize,
                    localPath = file.localPath?.takeIf { file.isDownloadingCompleted },
                    isDownloaded = file.isDownloadingCompleted,
                    thumbnailFileId = thumb?.id,
                    thumbnailPath = thumb?.localPath?.takeIf { thumb.isDownloadingCompleted }
                )
            }
            is TdApi.MessagePhoto -> {
                val sizes = content.photo?.sizes ?: return null
                val best = sizes.lastOrNull() ?: return null
                val thumbObj = sizes.firstOrNull()
                val file = best.photo?.let(::parseFileInfo) ?: return null
                val thumbFile = thumbObj?.photo?.let(::parseFileInfo)
                TdMessageFile(
                    fileId = file.id,
                    name = "Photo_$messageId.jpg",
                    mime = "image/jpeg",
                    size = file.effectiveSize,
                    localPath = file.localPath?.takeIf { file.isDownloadingCompleted },
                    isDownloaded = file.isDownloadingCompleted,
                    thumbnailFileId = thumbFile?.id,
                    thumbnailPath = thumbFile?.localPath?.takeIf { thumbFile.isDownloadingCompleted }
                )
            }
            is TdApi.MessageVideo -> {
                val video = content.video ?: return null
                val tdFile = video.video ?: return null
                val file = parseFileInfo(tdFile)
                val thumb = video.thumbnail?.file?.let(::parseFileInfo)
                val rawName = video.fileName.orEmpty().ifBlank { "Video_$messageId.mp4" }
                TdMessageFile(
                    fileId = file.id,
                    name = rawName,
                    mime = video.mimeType.orEmpty().ifBlank { "video/mp4" },
                    size = file.effectiveSize,
                    localPath = file.localPath?.takeIf { file.isDownloadingCompleted },
                    isDownloaded = file.isDownloadingCompleted,
                    thumbnailFileId = thumb?.id,
                    thumbnailPath = thumb?.localPath?.takeIf { thumb.isDownloadingCompleted },
                    supportsStreaming = video.supportsStreaming
                )
            }
            is TdApi.MessageAudio -> {
                val audio = content.audio ?: return null
                val tdFile = audio.audio ?: return null
                val file = parseFileInfo(tdFile)
                val thumb = audio.albumCoverThumbnail?.file?.let(::parseFileInfo)
                val rawName = audio.fileName.orEmpty().ifBlank {
                    audio.title.orEmpty().ifBlank { "Audio_$messageId" } + ".mp3"
                }
                TdMessageFile(
                    fileId = file.id,
                    name = rawName,
                    mime = audio.mimeType.orEmpty().ifBlank { "audio/mpeg" },
                    size = file.effectiveSize,
                    localPath = file.localPath?.takeIf { file.isDownloadingCompleted },
                    isDownloaded = file.isDownloadingCompleted,
                    thumbnailFileId = thumb?.id,
                    thumbnailPath = thumb?.localPath?.takeIf { thumb.isDownloadingCompleted }
                )
            }
            is TdApi.MessageAnimation -> {
                val anim = content.animation ?: return null
                val tdFile = anim.animation ?: return null
                val file = parseFileInfo(tdFile)
                val thumb = anim.thumbnail?.file?.let(::parseFileInfo)
                TdMessageFile(
                    fileId = file.id,
                    name = anim.fileName.orEmpty().ifBlank { "Animation_$messageId.mp4" },
                    mime = anim.mimeType.orEmpty().ifBlank { "video/mp4" },
                    size = file.effectiveSize,
                    localPath = file.localPath?.takeIf { file.isDownloadingCompleted },
                    isDownloaded = file.isDownloadingCompleted,
                    thumbnailFileId = thumb?.id,
                    thumbnailPath = thumb?.localPath?.takeIf { thumb.isDownloadingCompleted },
                    supportsStreaming = true
                )
            }
            is TdApi.MessageVoiceNote -> {
                val voice = content.voiceNote ?: return null
                val tdFile = voice.voice ?: return null
                val file = parseFileInfo(tdFile)
                TdMessageFile(
                    fileId = file.id,
                    name = "Voice_$messageId.ogg",
                    mime = voice.mimeType.orEmpty().ifBlank { "audio/ogg" },
                    size = file.effectiveSize,
                    localPath = file.localPath?.takeIf { file.isDownloadingCompleted },
                    isDownloaded = file.isDownloadingCompleted,
                    thumbnailFileId = null,
                    thumbnailPath = null
                )
            }
            else -> null
        }
    }

    private fun inferMimeFromFileName(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".apk") -> "application/vnd.android.package-archive"
            lower.endsWith(".zip") -> "application/zip"
            lower.endsWith(".rar") -> "application/vnd.rar"
            lower.endsWith(".7z") -> "application/x-7z-compressed"
            lower.endsWith(".pdf") -> "application/pdf"
            lower.endsWith(".txt") -> "text/plain"
            else -> "application/octet-stream"
        }
    }
}
