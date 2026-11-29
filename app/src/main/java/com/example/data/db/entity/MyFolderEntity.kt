package com.example.data.db.entity

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "my_folders",
    primaryKeys = ["accountId", "chatId"],
    indices = [Index(value = ["accountId", "pinned", "sortOrder"])]
)
data class MyFolderEntity(
    val accountId: Long,
    val chatId: Long,
    val createdAt: Long = System.currentTimeMillis(),
    val sortOrder: Int = 0,
    val pinned: Boolean = false
)
