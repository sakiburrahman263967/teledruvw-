package com.example.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.model.Account

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val phone: String = "",
    val name: String = "",
    val username: String? = null,
    val current: Boolean = false,
    val tdlibUserId: Long = 0L
) {
    fun toDomain() = Account(
        id = id,
        phone = phone,
        name = name,
        username = username,
        isCurrent = current,
        tdlibUserId = tdlibUserId
    )
}
