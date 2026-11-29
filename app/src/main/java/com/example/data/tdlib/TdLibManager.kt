package com.example.data.tdlib

import android.content.Context
import android.util.Log
import com.example.data.db.DatabaseKeyManager
import com.example.data.db.dao.AccountDao
import com.example.data.db.dao.DownloadTaskDao
import com.example.data.db.dao.FavoriteDao
import com.example.data.db.dao.FileDao
import com.example.data.db.dao.FolderDao
import com.example.data.db.dao.MyFolderDao
import com.example.data.db.entity.DownloadTaskState
import com.example.data.db.entity.FileEntity
import com.example.data.db.entity.FolderEntity
import com.example.data.db.entity.MyFolderEntity
import com.example.data.prefs.UserPreferencesDataStore
import com.example.domain.model.AuthState
import com.example.domain.model.CloudFile
import com.example.domain.model.FileCategory
import com.example.domain.model.FileTransferState
import com.example.domain.model.FolderType
import com.example.util.NetworkMonitor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Singleton manager owning the active TDLib client for the current Telegram account.
 * Closes the active client cleanly before switching accounts or logging out, and maps
 * real-time TDLib updates into Room DAOs and reactive Flows.
 */
@Singleton
class TdLibManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bridge: TdLibClientBridge,
    private val databaseKeyManager: DatabaseKeyManager,
    private val accountDao: AccountDao,
    private val folderDao: FolderDao,
    private val myFolderDao: MyFolderDao,
    private val fileDao: FileDao,
    private val favoriteDao: FavoriteDao,
    private val downloadTaskDao: DownloadTaskDao,
    private val prefs: UserPreferencesDataStore,
    private val networkMonitor: NetworkMonitor
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sessionMutex = Mutex()
    private val clientGeneration = AtomicLong(0L)

    @Volatile private var activeAccountId: Long = -1L
    @Volatile private var activeClient: TdClientHandle? = null
    @Volatile private var activeClientGen: Long = 0L
    private var currentPhoneNumber: String = ""
    private var currentUserId: Long = 0L

    private val _authState = MutableStateFlow<AuthState>(AuthState.Initializing)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _fileUpdates = MutableSharedFlow<TdFileInfo>(extraBufferCapacity = 64)
    val fileUpdates: SharedFlow<TdFileInfo> = _fileUpdates.asSharedFlow()

    private val speedTrackers = ConcurrentHashMap<Int, Pair<Long, Long>>() // fileId -> (lastBytes, lastTimeMs)
    private val historyCursors = ConcurrentHashMap<Pair<Long, Long>, Long>() // (accountId, chatId) -> oldest messageId scanned
    private val thumbnailFileToMessage = ConcurrentHashMap<Int, Pair<Long, Long>>() // thumbnailFileId -> (chatId, messageId)

    fun getHistoryCursor(accountId: Long, chatId: Long): Long? = historyCursors[accountId to chatId]

    suspend fun startSessionForAccount(accountId: Long) = sessionMutex.withLock {
        if (activeAccountId == accountId && activeClient != null && activeClient?.closed?.get() == false) {
            return@withLock
        }

        closeCurrentClientInternal()

        activeAccountId = accountId
        val account = accountDao.getById(accountId)
        currentPhoneNumber = account?.phone.orEmpty()
        currentUserId = account?.tdlibUserId ?: 0L

        val currentPrefs = prefs.preferences.first()
        if (!currentPrefs.hasValidTelegramCredentials) {
            Log.d(TAG_AUTH, "MissingApiCredentials for account=$accountId")
            _authState.value = AuthState.MissingApiCredentials
            return@withLock
        }

        Log.d(TAG_AUTH, "Initializing TDLib client for account=$accountId")
        _authState.value = AuthState.Initializing
        bridge.executeLogVerbosity(1)

        val gen = clientGeneration.incrementAndGet()
        activeClientGen = gen

        runCatching {
            val handle = bridge.createClient(
                onUpdate = { update ->
                    if (activeClientGen == gen) {
                        handleTdUpdate(accountId, gen, update)
                    }
                },
                onException = { err ->
                    if (activeClientGen == gen) {
                        Log.e(TAG_AUTH, "TDLib client exception: ${err.message}", err)
                        _authState.value = AuthState.Error(err.message ?: "TDLib runtime error")
                    }
                }
            )
            activeClient = handle
        }.onFailure { err ->
            Log.e(TAG_AUTH, "Failed to initialize TDLib client: ${err.message}", err)
            _authState.value = AuthState.Error(err.message ?: "Failed to initialize TDLib client")
        }
    }

    suspend fun closeSession() = sessionMutex.withLock {
        Log.d(TAG_AUTH, "Closing TDLib session for account=$activeAccountId")
        closeCurrentClientInternal()
        activeAccountId = -1L
        _authState.value = AuthState.LoggedOut
    }

    suspend fun logOutAndClose(accountId: Long) = sessionMutex.withLock {
        Log.d(TAG_AUTH, "Explicit user LogOut for account=$accountId")
        val handle = activeClient
        if (activeAccountId == accountId && handle != null && !handle.closed.get()) {
            runCatching { bridge.send(handle, bridge.buildLogOut()) }
        }
        closeCurrentClientInternal()
        if (activeAccountId == accountId) {
            activeAccountId = -1L
            _authState.value = AuthState.LoggedOut
        }
    }

    private suspend fun closeCurrentClientInternal() {
        activeClientGen = clientGeneration.incrementAndGet()
        val handle = activeClient ?: return
        activeClient = null
        if (!handle.closed.getAndSet(true)) {
            runCatching { bridge.send(handle, bridge.buildClose()) }
        }
    }

    suspend fun submitPhoneNumber(phone: String) {
        val handle = activeClient ?: return
        currentPhoneNumber = phone.trim()
        runCatching {
            bridge.send(handle, bridge.buildSetPhoneNumber(currentPhoneNumber))
        }.onFailure {
            _authState.value = AuthState.Error(it.message ?: "Invalid phone number")
        }
    }

    suspend fun submitAuthCode(code: String) {
        val handle = activeClient ?: return
        runCatching {
            bridge.send(handle, bridge.buildCheckCode(code.trim()))
        }.onFailure {
            _authState.value = AuthState.Error(it.message ?: "Invalid verification code")
        }
    }

    suspend fun submitPassword(password: String) {
        val handle = activeClient ?: return
        runCatching {
            bridge.send(handle, bridge.buildCheckPassword(password))
        }.onFailure {
            _authState.value = AuthState.Error(it.message ?: "Incorrect 2FA password")
        }
    }

    suspend fun refreshChats(accountId: Long) {
        val handle = ensureClient(accountId) ?: return
        runCatching { bridge.send(handle, bridge.buildLoadChats(100)) }
        runCatching {
            val chatsObj = bridge.send(handle, bridge.buildGetChats(100))
            val chatIds = chatsObj.chatIds ?: longArrayOf()
            for (chatId in chatIds) {
                runCatching {
                    val chatObj = bridge.send(handle, bridge.buildGetChat(chatId))
                    bridge.parseChat(chatObj)?.let { upsertChatFolder(accountId, it) }
                }.onFailure { err ->
                    pruneMissingChatIfNotFound(accountId, chatId, err)
                }
            }
        }
        val myEntries = myFolderDao.getByAccount(accountId)
        for (entry in myEntries) {
            runCatching {
                val chatObj = bridge.send(handle, bridge.buildGetChat(entry.chatId))
                bridge.parseChat(chatObj)?.let { upsertChatFolder(accountId, it) }
            }.onFailure { err ->
                pruneMissingChatIfNotFound(accountId, entry.chatId, err)
            }
        }
    }

    private suspend fun pruneMissingChatIfNotFound(accountId: Long, chatId: Long, err: Throwable) {
        if (err is TdApiException && (err.code == 400 || err.code == 404 || err.message.contains("not found", ignoreCase = true))) {
            myFolderDao.delete(accountId, chatId)
            folderDao.deleteFolder(accountId, chatId)
        }
    }

    /**
     * Fetches chat history cleanly from TDLib.
     * TDLib's GetChatHistory may return 0 or 1 locally cached message on the first call,
     * so we open the chat, page backwards until we collect enough file messages or exhaust history,
     * and on initial folder open (fromMessageId == 0L) also query SearchChatMessages with
     * Document/PhotoVideo/Audio filters so APKs, ZIPs, PDFs, and media appear immediately.
     */
    suspend fun loadChatHistory(
        accountId: Long,
        chatId: Long,
        fromMessageId: Long,
        limit: Int
    ): List<TdMessage> {
        val handle = ensureClient(accountId) ?: return emptyList()

        if (fromMessageId == 0L) {
            runCatching { bridge.send(handle, bridge.buildOpenChat(chatId)) }
            runCatching { bridge.send(handle, bridge.buildGetChat(chatId)) }
        }

        val collectedById = LinkedHashMap<Long, TdMessage>()
        var cursorId = fromMessageId
        val maxPages = 8

        for (page in 0 until maxPages) {
            var result = bridge.send(handle, bridge.buildGetChatHistory(chatId, cursorId, 50))
            var batch = bridge.parseMessages(result)

            if (batch.isEmpty() && page == 0 && cursorId == 0L) {
                // First GetChatHistory on an uncached chat often triggers an async server fetch
                delay(350L)
                result = bridge.send(handle, bridge.buildGetChatHistory(chatId, cursorId, 50))
                batch = bridge.parseMessages(result)
            }

            if (batch.isEmpty()) break

            var minIdInBatch = Long.MAX_VALUE
            for (msg in batch) {
                if (msg.id < minIdInBatch) minIdInBatch = msg.id
                if (msg.id != cursorId) {
                    collectedById.putIfAbsent(msg.id, msg)
                }
            }

            if (minIdInBatch == Long.MAX_VALUE || minIdInBatch == cursorId) break
            cursorId = minIdInBatch
            val prevStored = historyCursors[accountId to chatId]
            if (prevStored == null || cursorId < prevStored) {
                historyCursors[accountId to chatId] = cursorId
            }

            val filesSoFar = collectedById.values.count { it.file != null }
            if (filesSoFar >= limit) break
        }

        if (fromMessageId == 0L) {
            // Also fetch documents (APK, ZIP, PDF, etc.) & media directly via SearchChatMessages
            // so files buried behind many text messages appear on first open.
            val filters: List<TdApi.SearchMessagesFilter> = listOf(
                TdApi.SearchMessagesFilterDocument(),
                TdApi.SearchMessagesFilterPhotoAndVideo(),
                TdApi.SearchMessagesFilterAudio()
            )
            for (filter in filters) {
                runCatching {
                    val found = bridge.send(
                        handle,
                        bridge.buildSearchChatMessages(
                            chatId = chatId,
                            query = "",
                            fromMessageId = 0L,
                            limit = 50,
                            filter = filter
                        )
                    )
                    bridge.parseFoundMessages(found).forEach { msg ->
                        collectedById.putIfAbsent(msg.id, msg)
                    }
                }
            }
        }

        return collectedById.values.toList()
    }

    suspend fun searchChatFiles(accountId: Long, chatId: Long, query: String): List<TdMessage> {
        val handle = ensureClient(accountId) ?: return emptyList()
        val result = bridge.send(
            handle,
            bridge.buildSearchChatMessages(
                chatId = chatId,
                query = query,
                fromMessageId = 0L,
                limit = 50,
                filter = null
            )
        )
        return bridge.parseFoundMessages(result)
    }

    suspend fun createFolderChat(accountId: Long, title: String, asChannel: Boolean): TdChat {
        val handle = ensureClient(accountId)
            ?: throw IllegalStateException("TDLib session not active")
        val chatObj = if (asChannel) {
            bridge.send(handle, bridge.buildCreateChannel(title))
        } else {
            val created = bridge.send(handle, bridge.buildCreateBasicGroup(title))
            bridge.send(handle, bridge.buildGetChat(created.chatId))
        }
        val chat = bridge.parseChat(chatObj)
            ?: throw IllegalStateException("Unable to parse created Telegram chat")
        upsertChatFolder(accountId, chat)
        val nextSortOrder = (myFolderDao.getMaxSortOrder(accountId) ?: 0) + 1
        myFolderDao.upsert(
            MyFolderEntity(
                accountId = accountId,
                chatId = chat.id,
                createdAt = System.currentTimeMillis(),
                sortOrder = nextSortOrder,
                pinned = false
            )
        )
        return chat
    }

    suspend fun renameFolderChat(accountId: Long, chatId: Long, newName: String) {
        val handle = ensureClient(accountId)
            ?: throw IllegalStateException("TDLib session not active")
        bridge.send(handle, bridge.buildSetChatTitle(chatId, newName))
        folderDao.updateTitle(accountId, chatId, newName)
    }

    suspend fun deleteFolderChat(accountId: Long, chatId: Long) {
        val handle = ensureClient(accountId)
            ?: throw IllegalStateException("TDLib session not active")
        runCatching { bridge.send(handle, bridge.buildLeaveChat(chatId)) }
        runCatching { bridge.send(handle, bridge.buildDeleteChatHistory(chatId)) }
        folderDao.deleteFolder(accountId, chatId)
        fileDao.deleteByFolder(accountId, chatId)
    }

    suspend fun deleteMessages(accountId: Long, chatId: Long, messageIds: List<Long>) {
        val handle = ensureClient(accountId)
            ?: throw IllegalStateException("TDLib session not active")
        if (messageIds.isNotEmpty()) {
            bridge.send(handle, bridge.buildDeleteMessages(chatId, messageIds.toLongArray()))
        }
    }

    suspend fun startDownloadFile(
        accountId: Long,
        fileId: Int,
        offset: Long = 0L,
        priority: Int = 32
    ): TdFileInfo {
        val handle = ensureClient(accountId)
            ?: throw IllegalStateException("TDLib session not active")
        val tdFile = bridge.send(
            handle,
            bridge.buildDownloadFile(fileId = fileId, priority = priority, offset = offset, limit = 0L)
        )
        val info = bridge.parseFileInfo(tdFile)
        handleFileProgressUpdate(accountId, info)
        _fileUpdates.tryEmit(info)
        return info
    }

    suspend fun getFileInfo(accountId: Long, fileId: Int): TdFileInfo? {
        val handle = ensureClient(accountId) ?: return null
        val tdFile = runCatching { bridge.send(handle, bridge.buildGetFile(fileId)) }.getOrNull() ?: return null
        return bridge.parseFileInfo(tdFile)
    }

    suspend fun getDownloadedPrefixSize(accountId: Long, fileId: Int, offset: Long = 0L): Long {
        val handle = ensureClient(accountId) ?: return 0L
        val prefix = runCatching {
            bridge.send(handle, bridge.buildGetFileDownloadedPrefixSize(fileId, offset)).size
        }.getOrNull()
        if (prefix != null && prefix >= 0L) return prefix
        val info = getFileInfo(accountId, fileId) ?: return 0L
        return if (offset == 0L) maxOf(info.downloadedPrefixSize, info.downloadedSize) else 0L
    }

    suspend fun refreshFileState(accountId: Long, fileId: Int): TdFileInfo? {
        val info = getFileInfo(accountId, fileId) ?: return null
        handleFileProgressUpdate(accountId, info)
        return info
    }

    suspend fun cancelDownloadFile(accountId: Long, fileId: Int) {
        val handle = activeClient ?: return
        if (activeAccountId == accountId && !handle.closed.get()) {
            runCatching { bridge.send(handle, bridge.buildCancelDownloadFile(fileId)) }
        }
    }

    suspend fun cancelUploadFile(accountId: Long, fileId: Int) {
        val handle = activeClient ?: return
        if (activeAccountId == accountId && !handle.closed.get()) {
            runCatching { bridge.send(handle, bridge.buildCancelUploadFile(fileId)) }
        }
    }

    suspend fun sendFileMessage(
        accountId: Long,
        chatId: Long,
        localPath: String,
        mime: String,
        caption: String = ""
    ): TdMessage {
        val handle = ensureClient(accountId)
            ?: throw IllegalStateException("TDLib session not active")
        val msgObj = bridge.send(handle, bridge.buildSendFileMessage(chatId, localPath, mime, caption))
        return bridge.parseMessage(msgObj)
    }

    fun getAccountStorageDir(accountId: Long): File =
        File(context.filesDir, "tdlib/account_$accountId").apply { mkdirs() }

    fun deleteAccountFiles(accountId: Long) {
        getAccountStorageDir(accountId).deleteRecursively()
        databaseKeyManager.clearLegacyTdlibFlag()
    }

    private fun ensureClient(accountId: Long): TdClientHandle? {
        val handle = activeClient
        return if (handle != null && !handle.closed.get() && activeAccountId == accountId) handle else null
    }

    private fun handleTdUpdate(accountId: Long, gen: Long, update: TdUpdate) {
        scope.launch {
            if (activeClientGen != gen) return@launch
            when (update) {
                is TdUpdate.Authorization -> handleAuthUpdate(accountId, gen, update.state)
                is TdUpdate.NewChat -> upsertChatFolder(accountId, update.chat)
                is TdUpdate.ChatRemoved -> {
                    myFolderDao.delete(accountId, update.chatId)
                    folderDao.deleteFolder(accountId, update.chatId)
                }
                is TdUpdate.ChatTitle -> folderDao.updateTitle(accountId, update.chatId, update.title)
                is TdUpdate.ChatUnreadCount -> folderDao.updateUnreadCount(accountId, update.chatId, update.unreadCount)
                is TdUpdate.ChatLastMessage -> {
                    val msg = update.lastMessage ?: return@launch
                    msg.file?.let { file ->
                        upsertMessageFile(accountId, update.chatId, msg.id, msg.dateMillis, file)
                        maybeAutoDownloadFile(accountId, file)
                    }
                    recomputeFolderStats(accountId, update.chatId, msg.dateMillis)
                }
                is TdUpdate.NewMessage -> {
                    val msg = update.message
                    val file = msg.file ?: return@launch
                    upsertMessageFile(accountId, msg.chatId, msg.id, msg.dateMillis, file)
                    maybeAutoDownloadFile(accountId, file)
                    recomputeFolderStats(accountId, msg.chatId, msg.dateMillis)
                }
                is TdUpdate.MessagesDeleted -> {
                    if (update.messageIds.isNotEmpty()) {
                        fileDao.deleteMessages(accountId, update.chatId, update.messageIds.toList())
                        recomputeFolderStats(accountId, update.chatId, 0L)
                    }
                }
                is TdUpdate.MessageContentUpdated -> {
                    val file = update.file ?: return@launch
                    val existing = fileDao.getByMessage(accountId, update.chatId, update.messageId)
                    upsertMessageFile(
                        accountId = accountId,
                        chatId = update.chatId,
                        messageId = update.messageId,
                        dateMillis = existing?.date ?: System.currentTimeMillis(),
                        file = file
                    )
                    recomputeFolderStats(accountId, update.chatId, 0L)
                }
                is TdUpdate.GroupMemberCount -> {
                    val folder = folderDao.getAllForAccount(accountId).firstOrNull {
                        it.type == FolderType.GROUP.name && !update.isSupergroup ||
                            (it.type != FolderType.GROUP.name && update.isSupergroup)
                    }
                    if (folder != null) {
                        folderDao.updateMemberCount(accountId, folder.chatId, update.memberCount)
                    }
                }
                is TdUpdate.FileProgress -> {
                    _fileUpdates.tryEmit(update.file)
                    handleFileProgressUpdate(accountId, update.file)
                }
                is TdUpdate.FileGenerationStart -> {
                    handleFileGeneration(accountId, update)
                }
                is TdUpdate.MessageSendSucceeded -> {
                    val msg = update.message
                    val file = msg.file
                    if (file != null) {
                        upsertMessageFile(accountId, msg.chatId, msg.id, msg.dateMillis, file)
                        recomputeFolderStats(accountId, msg.chatId, msg.dateMillis)
                    }
                }
                is TdUpdate.MessageSendFailed -> {
                    // Handled via TransferWorker / TransferDao tracking
                }
            }
        }
    }

    private suspend fun handleAuthUpdate(accountId: Long, gen: Long, state: TdAuthState) {
        if (activeClientGen != gen) return
        val handle = activeClient ?: return
        Log.d(TAG_AUTH, "UpdateAuthorizationState for account=$accountId -> $state")
        when (state) {
            TdAuthState.WaitTdlibParameters -> {
                val baseDir = getAccountStorageDir(accountId)
                val dbDirFile = File(baseDir, "db").apply { mkdirs() }
                val filesDirFile = File(baseDir, "files").apply { mkdirs() }
                val currentPrefs = prefs.preferences.first()
                if (!currentPrefs.hasValidTelegramCredentials) {
                    Log.d(TAG_AUTH, "Credentials missing during WaitTdlibParameters; switching to MissingApiCredentials")
                    closeCurrentClientInternal()
                    _authState.value = AuthState.MissingApiCredentials
                    return
                }
                val apiId = currentPrefs.telegramApiId
                val apiHash = currentPrefs.telegramApiHash.trim()
                val encryptionKey = databaseKeyManager.getOrCreateTdlibEncryptionKey(dbDirFile)
                runCatching {
                    bridge.send(
                        handle,
                        bridge.buildSetTdlibParameters(
                            databaseDirectory = dbDirFile.absolutePath,
                            filesDirectory = filesDirFile.absolutePath,
                            databaseEncryptionKey = encryptionKey,
                            apiId = apiId,
                            apiHash = apiHash
                        )
                    )
                }.onFailure {
                    Log.e(TAG_AUTH, "SetTdlibParameters failed: ${it.message}", it)
                    _authState.value = AuthState.Error(it.message ?: "Failed to configure TDLib parameters")
                }
            }
            TdAuthState.WaitEncryptionKey -> Unit
            TdAuthState.WaitPhoneNumber -> {
                _authState.value = AuthState.WaitingPhoneNumber
            }
            is TdAuthState.WaitCode -> {
                _authState.value = AuthState.WaitingCode(
                    phoneNumber = currentPhoneNumber,
                    codeLength = state.codeLength,
                    nextTypeLabel = state.nextType
                )
            }
            is TdAuthState.WaitPassword -> {
                _authState.value = AuthState.WaitingPassword(state.hint)
            }
            TdAuthState.Ready -> {
                val me = runCatching {
                    bridge.parseUser(bridge.send(handle, bridge.buildGetMe()))
                }.getOrNull()
                if (me != null) {
                    currentUserId = me.id
                    val existing = accountDao.getById(accountId)
                    if (existing != null) {
                        accountDao.update(
                            existing.copy(
                                phone = me.phoneNumber.ifBlank { currentPhoneNumber },
                                name = me.fullName,
                                username = me.username,
                                tdlibUserId = me.id,
                                current = true
                            )
                        )
                    }
                    _authState.value = AuthState.Ready(
                        accountId = accountId,
                        tdlibUserId = me.id,
                        displayName = me.fullName,
                        phone = me.phoneNumber.ifBlank { currentPhoneNumber }
                    )
                } else {
                    _authState.value = AuthState.Ready(
                        accountId = accountId,
                        tdlibUserId = currentUserId,
                        displayName = "Telegram Vault",
                        phone = currentPhoneNumber
                    )
                }
                refreshChats(accountId)
            }
            TdAuthState.Closing -> Unit
            TdAuthState.Closed -> {
                if (activeAccountId == accountId && activeClientGen == gen) {
                    _authState.value = AuthState.LoggedOut
                }
            }
        }
    }

    private suspend fun upsertChatFolder(accountId: Long, chat: TdChat) {
        val isSavedMessages = chat.isPrivateUserChat && (currentUserId == 0L || chat.privateUserId == currentUserId)
        if (chat.isPrivateUserChat && !isSavedMessages) {
            // Skip 1:1 chats with other users; Teledruvw focuses on Saved Messages, Groups, Supergroups, and Channels
            return
        }
        val effectiveType = if (isSavedMessages) FolderType.SAVED_MESSAGES else chat.type
        val displayTitle = if (isSavedMessages) "Saved Messages" else chat.title.ifBlank { "Untitled Folder" }
        val existing = folderDao.getFolder(accountId, chat.id)

        val entity = FolderEntity(
            id = existing?.id ?: 0L,
            accountId = accountId,
            chatId = chat.id,
            name = displayTitle,
            type = effectiveType.name,
            memberCount = existing?.memberCount ?: if (effectiveType == FolderType.SAVED_MESSAGES) 1 else 0,
            unreadCount = chat.unreadCount,
            fileCount = existing?.fileCount ?: 0,
            totalBytes = existing?.totalBytes ?: 0L,
            latestThumbnailPath = chat.lastMessage?.file?.thumbnailPath ?: existing?.latestThumbnailPath,
            latestFileMime = chat.lastMessage?.file?.mime ?: existing?.latestFileMime,
            lastUpdated = maxOf(existing?.lastUpdated ?: 0L, chat.lastMessage?.dateMillis ?: System.currentTimeMillis()),
            archived = existing?.archived ?: false
        )
        folderDao.upsert(entity)

        if (isSavedMessages && !prefs.hasSeededSavedMessages(accountId)) {
            myFolderDao.insertIgnore(
                MyFolderEntity(
                    accountId = accountId,
                    chatId = chat.id,
                    createdAt = System.currentTimeMillis(),
                    sortOrder = 0,
                    pinned = true
                )
            )
            prefs.markSavedMessagesSeeded(accountId)
        }

        chat.lastMessage?.let { msg ->
            msg.file?.let { file ->
                upsertMessageFile(accountId, chat.id, msg.id, msg.dateMillis, file)
                recomputeFolderStats(accountId, chat.id, msg.dateMillis)
            }
        }
    }

    suspend fun upsertMessageFile(
        accountId: Long,
        chatId: Long,
        messageId: Long,
        dateMillis: Long,
        file: TdMessageFile
    ) {
        val existing = fileDao.getByMessage(accountId, chatId, messageId)
        val state = when {
            file.isDownloaded && !file.localPath.isNullOrBlank() -> FileTransferState.DOWNLOADED
            existing?.state == FileTransferState.DOWNLOADING.name -> FileTransferState.DOWNLOADING
            else -> FileTransferState.REMOTE
        }
        val isFav = (existing?.isStarred == true) || favoriteDao.isFavorite(accountId, chatId, messageId)
        fileDao.upsert(
            FileEntity(
                id = existing?.id ?: 0L,
                accountId = accountId,
                chatId = chatId,
                messageId = messageId,
                fileId = file.fileId,
                name = file.name,
                mime = file.mime,
                size = file.size,
                date = dateMillis,
                isStarred = isFav,
                localPath = file.localPath ?: existing?.localPath,
                thumbnailPath = file.thumbnailPath ?: existing?.thumbnailPath,
                thumbnailFileId = file.thumbnailFileId ?: existing?.thumbnailFileId,
                state = state.name
            )
        )
        if (file.thumbnailFileId != null && file.thumbnailPath == null) {
            thumbnailFileToMessage[file.thumbnailFileId] = chatId to messageId
            activeClient?.let { handle ->
                runCatching { bridge.send(handle, bridge.buildDownloadFile(file.thumbnailFileId, priority = 8)) }
            }
        }
    }

    private suspend fun maybeAutoDownloadFile(accountId: Long, file: TdMessageFile) {
        if (file.isDownloaded || !file.localPath.isNullOrBlank()) return
        val currentPrefs = prefs.preferences.first()
        if (!currentPrefs.autoDownloadEnabled) return
        if (currentPrefs.wifiOnlyDownloads && !networkMonitor.isOnWifiOrUnmetered()) return

        val shouldDownload = when (CloudFile.categorizeMimeAndName(file.mime, file.name)) {
            FileCategory.IMAGES -> currentPrefs.autoDownloadImages
            FileCategory.VIDEOS -> currentPrefs.autoDownloadVideos
            FileCategory.DOCUMENTS -> currentPrefs.autoDownloadDocuments
            else -> false
        }
        if (shouldDownload) {
            runCatching { startDownloadFile(accountId, file.fileId) }
        }
    }

    suspend fun recomputeFolderStats(accountId: Long, chatId: Long, latestDate: Long) {
        val count = fileDao.countInFolder(accountId, chatId)
        val totalSize = fileDao.sumSizeInFolder(accountId, chatId)
        val allSorted = fileDao.getAllInFolder(accountId, chatId)
        val latest = allSorted.firstOrNull()
        val latestMediaThumb = allSorted.firstNotNullOfOrNull { item ->
            val candidate = item.thumbnailPath
                ?: item.localPath?.takeIf { item.mime.startsWith("image/") }
            candidate?.takeIf { it.isNotBlank() && File(it).exists() }
        }
        val latestMediaMime = allSorted.firstOrNull {
            it.mime.startsWith("image/") || it.mime.startsWith("video/")
        }?.mime ?: latest?.mime
        folderDao.updateStats(
            accountId = accountId,
            chatId = chatId,
            fileCount = count,
            totalBytes = totalSize,
            latestThumb = latestMediaThumb,
            latestMime = latestMediaMime,
            lastUpdated = maxOf(latestDate, latest?.date ?: 0L)
        )
    }

    private suspend fun handleFileProgressUpdate(accountId: Long, file: TdFileInfo) {
        if (file.isDownloadingCompleted && !file.localPath.isNullOrBlank()) {
            val thumbTarget = thumbnailFileToMessage.remove(file.id)
            if (thumbTarget != null) {
                fileDao.updateThumbnailPathByMessage(accountId, thumbTarget.first, thumbTarget.second, file.localPath)
                recomputeFolderStats(accountId, thumbTarget.first, 0L)
            }
            fileDao.updateFileDownloadState(
                accountId = accountId,
                fileId = file.id,
                localPath = file.localPath,
                state = FileTransferState.DOWNLOADED.name
            )
            fileDao.updateThumbnailPath(accountId, file.id, file.localPath)
            fileDao.getByFileId(accountId, file.id)?.let { matched ->
                if (matched.mime.startsWith("image/") || matched.mime.startsWith("video/")) {
                    recomputeFolderStats(accountId, matched.chatId, 0L)
                }
            }
        } else if (file.isDownloadingActive) {
            fileDao.updateFileDownloadState(
                accountId = accountId,
                fileId = file.id,
                localPath = file.localPath,
                state = FileTransferState.DOWNLOADING.name
            )
        }

        val task = downloadTaskDao.findByFile(accountId, file.id) ?: return
        if (task.state == DownloadTaskState.PAUSED) {
            // Do not overwrite user-paused state on stale trailing UpdateFile events
            return
        }

        val total = file.effectiveSize.coerceAtLeast(task.totalSize).coerceAtLeast(1L)
        val rawDone = maxOf(
            file.downloadedSize,
            if (file.downloadOffset > 0L) file.downloadOffset + file.downloadedPrefixSize else file.downloadedPrefixSize
        ).coerceIn(0L, total)
        val done = maxOf(task.downloadedOffset.coerceAtMost(total), rawDone)

        val now = System.currentTimeMillis()
        val prev = speedTrackers[file.id]
        val speed = if (prev != null && now > prev.second) {
            ((done - prev.first).coerceAtLeast(0L) * 1000L) / (now - prev.second)
        } else {
            0L
        }
        speedTrackers[file.id] = done to now

        if (file.isDownloadingCompleted && !file.localPath.isNullOrBlank()) {
            speedTrackers.remove(file.id)
            downloadTaskDao.updateProgress(
                id = task.id,
                state = DownloadTaskState.DONE,
                downloadedOffset = total,
                totalSize = total,
                speed = 0L,
                localPath = file.localPath,
                error = null,
                retryOnNetwork = false
            )
        } else if (file.isDownloadingActive) {
            downloadTaskDao.updateProgress(
                id = task.id,
                state = DownloadTaskState.DOWNLOADING,
                downloadedOffset = done,
                totalSize = total,
                speed = speed,
                localPath = file.localPath,
                error = null,
                retryOnNetwork = false
            )
        }
    }

    private suspend fun handleFileGeneration(accountId: Long, gen: TdUpdate.FileGenerationStart) {
        val handle = ensureClient(accountId) ?: return
        val result = runCatching {
            val src = File(gen.originalPath)
            val dst = File(gen.destinationPath)
            if (src.exists()) {
                dst.parentFile?.mkdirs()
                src.copyTo(dst, overwrite = true)
            }
        }
        val errMsg = result.exceptionOrNull()?.message
        runCatching { bridge.send(handle, bridge.buildFinishFileGeneration(gen.generationId, errMsg)) }
    }

    companion object {
        private const val TAG_AUTH = "Auth"
    }
}
