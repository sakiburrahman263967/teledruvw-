package com.example.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.example.data.db.dao.AccountDao
import com.example.data.db.dao.ContactDao
import com.example.data.db.dao.DownloadTaskDao
import com.example.data.db.dao.FavoriteDao
import com.example.data.db.dao.FileDao
import com.example.data.db.dao.FolderDao
import com.example.data.db.dao.MyFolderDao
import com.example.data.db.dao.TransferDao
import com.example.data.db.entity.AccountEntity
import com.example.data.db.entity.ContactEntity
import com.example.data.db.entity.DownloadTaskEntity
import com.example.data.db.entity.FavoriteEntity
import com.example.data.db.entity.FileEntity
import com.example.data.db.entity.FolderEntity
import com.example.data.db.entity.MyFolderEntity
import com.example.data.db.entity.TransferEntity

@Database(
    entities = [
        AccountEntity::class,
        FolderEntity::class,
        FileEntity::class,
        TransferEntity::class,
        FavoriteEntity::class,
        DownloadTaskEntity::class,
        MyFolderEntity::class,
        ContactEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class TeledruvwDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun folderDao(): FolderDao
    abstract fun fileDao(): FileDao
    abstract fun transferDao(): TransferDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun downloadTaskDao(): DownloadTaskDao
    abstract fun myFolderDao(): MyFolderDao
    abstract fun contactDao(): ContactDao
}
