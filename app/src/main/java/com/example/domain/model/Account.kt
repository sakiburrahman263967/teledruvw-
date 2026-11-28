package com.example.domain.model

data class Account(
    val id: Long,
    val phone: String,
    val name: String,
    val username: String? = null,
    val isCurrent: Boolean,
    val tdlibUserId: Long = 0L
)
