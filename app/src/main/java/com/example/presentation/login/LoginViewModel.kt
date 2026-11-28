package com.example.presentation.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.prefs.UserPreferencesDataStore
import com.example.domain.model.Account
import com.example.domain.model.AuthState
import com.example.domain.repository.AccountRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val prefs: UserPreferencesDataStore
) : ViewModel() {

    val authState: StateFlow<AuthState> = accountRepository.authState

    val accounts: StateFlow<List<Account>> = accountRepository.observeAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val hasValidCredentials: StateFlow<Boolean> = prefs.preferences
        .map { it.hasValidTelegramCredentials }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _apiIdInput = MutableStateFlow("")
    val apiIdInput: StateFlow<String> = _apiIdInput.asStateFlow()

    private val _apiHashInput = MutableStateFlow("")
    val apiHashInput: StateFlow<String> = _apiHashInput.asStateFlow()

    private val _credentialsError = MutableStateFlow<String?>(null)
    val credentialsError: StateFlow<String?> = _credentialsError.asStateFlow()

    private val _phoneInput = MutableStateFlow("")
    val phoneInput: StateFlow<String> = _phoneInput.asStateFlow()

    private val _codeInput = MutableStateFlow("")
    val codeInput: StateFlow<String> = _codeInput.asStateFlow()

    private val _passwordInput = MutableStateFlow("")
    val passwordInput: StateFlow<String> = _passwordInput.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    init {
        viewModelScope.launch {
            val saved = prefs.preferences.first()
            if (saved.telegramApiId > 0) {
                _apiIdInput.value = saved.telegramApiId.toString()
            }
            if (saved.telegramApiHash.isNotBlank()) {
                _apiHashInput.value = saved.telegramApiHash
            }
        }
    }

    fun onApiIdChange(value: String) {
        _apiIdInput.value = value.filter { it.isDigit() }.take(12)
        _credentialsError.value = null
    }

    fun onApiHashChange(value: String) {
        _apiHashInput.value = value.trim()
        _credentialsError.value = null
    }

    fun saveApiCredentials(onSaved: () -> Unit) {
        val parsedId = _apiIdInput.value.trim().toIntOrNull()
        val trimmedHash = _apiHashInput.value.trim()

        when {
            parsedId == null || parsedId <= 0 -> {
                _credentialsError.value = "Please enter a valid numeric API ID from my.telegram.org/apps."
                return
            }
            trimmedHash.length < 8 || trimmedHash == "YOUR_TELEGRAM_API_HASH" -> {
                _credentialsError.value = "Please enter a valid API Hash from my.telegram.org/apps."
                return
            }
        }

        viewModelScope.launch {
            _isSubmitting.value = true
            _credentialsError.value = null
            accountRepository.saveTelegramApiCredentials(parsedId, trimmedHash)
            _isSubmitting.value = false
            onSaved()
        }
    }

    fun onPhoneChange(value: String) {
        _phoneInput.value = value
    }

    fun onCodeChange(value: String) {
        _codeInput.value = value.filter { it.isDigit() }.take(8)
    }

    fun onPasswordChange(value: String) {
        _passwordInput.value = value
    }

    fun submitPhone() {
        val phone = _phoneInput.value.trim()
        if (phone.isBlank()) return
        viewModelScope.launch {
            val saved = prefs.preferences.first()
            if (!saved.hasValidTelegramCredentials) return@launch
            _isSubmitting.value = true
            accountRepository.submitPhoneNumber(phone)
            _isSubmitting.value = false
        }
    }

    fun submitCode() {
        val code = _codeInput.value.trim()
        if (code.isBlank()) return
        viewModelScope.launch {
            _isSubmitting.value = true
            accountRepository.submitAuthCode(code)
            _isSubmitting.value = false
        }
    }

    fun submitPassword() {
        val password = _passwordInput.value
        if (password.isEmpty()) return
        viewModelScope.launch {
            _isSubmitting.value = true
            accountRepository.submitPassword(password)
            _isSubmitting.value = false
        }
    }

    fun retryInitialization() {
        viewModelScope.launch {
            accountRepository.initializeActiveAccountSession()
        }
    }
}
