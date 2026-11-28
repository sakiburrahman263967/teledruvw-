package com.example.domain.repository

import com.example.domain.model.Account
import com.example.domain.model.AuthState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface AccountRepository {
    val authState: StateFlow<AuthState>
    fun observeAccounts(): Flow<List<Account>>
    fun observeCurrentAccount(): Flow<Account?>
    suspend fun getCurrentAccount(): Account?
    suspend fun initializeActiveAccountSession()
    suspend fun startNewAccountLogin(): Long
    suspend fun switchAccount(accountId: Long)
    suspend fun saveTelegramApiCredentials(apiId: Int, apiHash: String)
    suspend fun submitPhoneNumber(phone: String)
    suspend fun submitAuthCode(code: String)
    suspend fun submitPassword(password: String)
    suspend fun logoutAccount(accountId: Long)
}
