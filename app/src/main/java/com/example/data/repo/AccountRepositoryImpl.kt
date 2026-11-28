package com.example.data.repo

import com.example.data.db.dao.AccountDao
import com.example.data.db.dao.FileDao
import com.example.data.db.dao.FolderDao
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
    private val fileDao: FileDao,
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
        val current = accountDao.getCurrent() ?: accountDao.getAll().firstOrNull()
        val accountId = if (current != null) {
            if (!current.current) accountDao.setCurrentAccount(current.id)
            current.id
        } else {
            val insertedId = accountDao.insert(AccountEntity(name = "New Account", current = true))
            insertedId
        }
        tdLibManager.startSessionForAccount(accountId)
    }

    override suspend fun startNewAccountLogin(): Long {
        val newId = accountDao.insert(AccountEntity(name = "New Account", current = false))
        accountDao.setCurrentAccount(newId)
        tdLibManager.startSessionForAccount(newId)
        return newId
    }

    override suspend fun switchAccount(accountId: Long) {
        accountDao.setCurrentAccount(accountId)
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
        val wasCurrent = accountDao.getCurrent()?.id == accountId
        if (wasCurrent) {
            tdLibManager.closeSession()
        }
        transferDao.deleteByAccount(accountId)
        fileDao.deleteByAccount(accountId)
        folderDao.deleteByAccount(accountId)
        accountDao.deleteById(accountId)
        tdLibManager.deleteAccountFiles(accountId)

        val remaining = accountDao.getAll().firstOrNull()
        if (remaining != null) {
            accountDao.setCurrentAccount(remaining.id)
            tdLibManager.startSessionForAccount(remaining.id)
        } else {
            val freshId = accountDao.insert(AccountEntity(name = "New Account", current = true))
            tdLibManager.startSessionForAccount(freshId)
        }
    }
}
