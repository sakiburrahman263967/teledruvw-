package com.example.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "contacts",
    indices = [
        Index(value = ["accountId", "normalizedPhone"]),
        Index(value = ["accountId", "isFavorite", "name"])
    ]
)
data class ContactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val accountId: Long,
    val name: String,
    val phone: String,
    val normalizedPhone: String,
    val email: String = "",
    val address: String = "",
    val note: String = "",
    val isFavorite: Boolean = false,
    val photoUri: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
