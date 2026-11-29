package com.example.data.repo

import com.example.data.db.dao.AccountDao
import com.example.data.db.dao.DownloadTaskDao
import com.example.data.db.dao.FavoriteDao
import com.example.data.db.dao.FileDao
import com.example.data.db.dao.FolderDao
import com.example.data.db.dao.MyFolderDao
import com.example.data.db.dao.TransferDao
import com.example.data.db.entity.AccountEntity
import com.example.data.prefs.UserPreferencesDataStore
import com.example.data.tdlib.TdLibManager
import com.example.domain.model.Account
import com.example.domain.model.AuthState
import com.example.domain.repository.AccountRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AccountRepositoryImpl @Inject constructor(
    private val accountDao: AccountDao,
    private val folderDao: FolderDao,
    private val myFolderDao: MyFolderDao,
    private val fileDao: FileDao,
    private val favoriteDao: FavoriteDao,
    private val downloadTaskDao: DownloadTaskDao,
    private val transferDao: TransferDao,
    private val prefs: UserPreferencesDataStore,
    private val tdLibManager: TdLibManager
) : AccountRepository {

    override val authState: StateFlow<AuthState> = tdLibManager.authState

    override fun observeAccounts(): Flow<List<Account>> =
        accountDao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeCurrentAccount(): Flow<Account?> =
        accountDao.observeCurrent().map { it?.toDomain() }

    override suspend fun getCurrentAccount(): Account? =
        accountDao.getCurrent()?.toDomain()

    override suspend fun initializeActiveAccountSession() {
        val persistedId = prefs.getActiveAccountId()
        val current = accountDao.getCurrent()
            ?: persistedId?.let { accountDao.getById(it) }
            ?: accountDao.getAll().firstOrNull()
        val accountId = if (current != null) {
            if (!current.current) accountDao.setCurrentAccount(current.id)
            current.id
        } else {
            accountDao.insert(AccountEntity(name = "New Account", current = true))
        }
        prefs.setActiveAccountId(accountId)
        tdLibManager.startSessionForAccount(accountId)
    }

    override suspend fun startNewAccountLogin(): Long {
        val newId = accountDao.insert(AccountEntity(name = "New Account", current = false))
        accountDao.setCurrentAccount(newId)
        prefs.setActiveAccountId(newId)
        tdLibManager.startSessionForAccount(newId)
        return newId
    }

    override suspend fun switchAccount(accountId: Long) {
        accountDao.setCurrentAccount(accountId)
        prefs.setActiveAccountId(accountId)
        tdLibManager.startSessionForAccount(accountId)
    }

    override suspend fun saveTelegramApiCredentials(apiId: Int, apiHash: String) {
        prefs.setTelegramApiCredentials(apiId, apiHash)
        tdLibManager.closeSession()
        initializeActiveAccountSession()
    }

    override suspend fun submitPhoneNumber(phone: String) {
        tdLibManager.submitPhoneNumber(phone)
    }

    override suspend fun submitAuthCode(code: String) {
        tdLibManager.submitAuthCode(code)
    }

    override suspend fun submitPassword(password: String) {
        tdLibManager.submitPassword(password)
    }

    override suspend fun logoutAccount(accountId: Long) {
        tdLibManager.logOutAndClose(accountId)
        favoriteDao.deleteByAccount(accountId)
        downloadTaskDao.deleteByAccount(accountId)
        transferDao.deleteByAccount(accountId)
        fileDao.deleteByAccount(accountId)
        myFolderDao.deleteByAccount(accountId)
        folderDao.deleteByAccount(accountId)
        accountDao.deleteById(accountId)
        prefs.clearSavedMessagesSeeded(accountId)
        tdLibManager.deleteAccountFiles(accountId)

        val remaining = accountDao.getAll().firstOrNull()
        if (remaining != null) {
            accountDao.setCurrentAccount(remaining.id)
            prefs.setActiveAccountId(remaining.id)
            tdLibManager.startSessionForAccount(remaining.id)
        } else {
            val freshId = accountDao.insert(AccountEntity(name = "New Account", current = true))
            prefs.setActiveAccountId(freshId)
            tdLibManager.startSessionForAccount(freshId)
        }
    }
}
