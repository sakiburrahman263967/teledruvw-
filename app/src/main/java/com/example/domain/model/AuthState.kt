package com.example.domain.model

sealed interface AuthState {
    data object Initializing : AuthState
    data object WaitingPhoneNumber : AuthState
    data class WaitingCode(
        val phoneNumber: String,
        val codeLength: Int = 5,
        val nextTypeLabel: String = "Telegram / SMS"
    ) : AuthState
    data class WaitingPassword(val passwordHint: String = "") : AuthState
    data class Ready(
        val accountId: Long,
        val tdlibUserId: Long,
        val displayName: String,
        val phone: String
    ) : AuthState
    data object MissingApiCredentials : AuthState
    data class Error(val message: String) : AuthState
    data object LoggedOut : AuthState
}
