package com.example.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.db.DatabaseKeyManager
import com.example.data.db.TeledruvwDatabase
import com.example.data.db.dao.AccountDao
import com.example.data.db.dao.ContactDao
import com.example.data.db.dao.DownloadTaskDao
import com.example.data.db.dao.FavoriteDao
import com.example.data.db.dao.FileDao
import com.example.data.db.dao.FolderDao
import com.example.data.db.dao.MyFolderDao
import com.example.data.db.dao.TransferDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    private val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE files ADD COLUMN thumbnailFileId INTEGER")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `favorites` (
                    `accountId` INTEGER NOT NULL,
                    `chatId` INTEGER NOT NULL,
                    `messageId` INTEGER NOT NULL,
                    `fileId` INTEGER NOT NULL,
                    `name` TEXT NOT NULL,
                    `mime` TEXT NOT NULL,
                    `category` TEXT NOT NULL,
                    `size` INTEGER NOT NULL,
                    `date` INTEGER NOT NULL,
                    `thumbnailFileId` INTEGER,
                    `thumbnailPath` TEXT,
                    `localPath` TEXT,
                    `addedAt` INTEGER NOT NULL,
                    PRIMARY KEY(`accountId`, `chatId`, `messageId`)
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_favorites_accountId_addedAt` ON `favorites` (`accountId`, `addedAt`)"
            )
            db.execSQL(
                """
                INSERT OR IGNORE INTO `favorites` (
                    `accountId`, `chatId`, `messageId`, `fileId`, `name`, `mime`, `category`,
                    `size`, `date`, `thumbnailFileId`, `thumbnailPath`, `localPath`, `addedAt`
                )
                SELECT
                    `accountId`, `chatId`, `messageId`, `fileId`, `name`, `mime`, 'OTHER',
                    `size`, `date`, NULL, `thumbnailPath`, `localPath`, `date`
                FROM `files` WHERE `isStarred` = 1
                """.trimIndent()
            )

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `download_tasks` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `accountId` INTEGER NOT NULL,
                    `chatId` INTEGER NOT NULL,
                    `messageId` INTEGER NOT NULL,
                    `fileId` INTEGER NOT NULL,
                    `fileName` TEXT NOT NULL,
                    `mime` TEXT NOT NULL,
                    `downloadedOffset` INTEGER NOT NULL,
                    `totalSize` INTEGER NOT NULL,
                    `speedBytesPerSec` INTEGER NOT NULL,
                    `state` TEXT NOT NULL,
                    `localPath` TEXT,
                    `error` TEXT,
                    `retryOnNetwork` INTEGER NOT NULL,
                    `retryAttempt` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_download_tasks_accountId_fileId` ON `download_tasks` (`accountId`, `fileId`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_download_tasks_state` ON `download_tasks` (`state`)"
            )
            db.execSQL(
                """
                INSERT OR IGNORE INTO `download_tasks` (
                    `accountId`, `chatId`, `messageId`, `fileId`, `fileName`, `mime`,
                    `downloadedOffset`, `totalSize`, `speedBytesPerSec`, `state`,
                    `localPath`, `error`, `retryOnNetwork`, `retryAttempt`, `createdAt`, `updatedAt`
                )
                SELECT
                    `accountId`, `chatId`, `messageId`, `fileId`, `fileName`, `mime`,
                    `bytesDone`, `bytesTotal`, `speedBytesPerSec`,
                    CASE `state` WHEN 'RUNNING' THEN 'DOWNLOADING' ELSE `state` END,
                    `localPath`, `error`, 0, 0, `createdAt`, `createdAt`
                FROM `transfers` WHERE `type` = 'DOWN' AND `fileId` > 0
                """.trimIndent()
            )
            db.execSQL("DELETE FROM `transfers` WHERE `type` = 'DOWN'")
        }
    }

    private val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `my_folders` (
                    `accountId` INTEGER NOT NULL,
                    `chatId` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `pinned` INTEGER NOT NULL,
                    PRIMARY KEY(`accountId`, `chatId`)
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_my_folders_accountId_pinned_sortOrder` ON `my_folders` (`accountId`, `pinned`, `sortOrder`)"
            )
        }
    }

    private val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `contacts` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `accountId` INTEGER NOT NULL,
                    `name` TEXT NOT NULL,
                    `phone` TEXT NOT NULL,
                    `normalizedPhone` TEXT NOT NULL,
                    `email` TEXT NOT NULL,
                    `address` TEXT NOT NULL,
                    `note` TEXT NOT NULL,
                    `isFavorite` INTEGER NOT NULL,
                    `photoUri` TEXT,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_contacts_accountId_normalizedPhone` ON `contacts` (`accountId`, `normalizedPhone`)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_contacts_accountId_isFavorite_name` ON `contacts` (`accountId`, `isFavorite`, `name`)"
            )
        }
    }

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
        keyManager: DatabaseKeyManager
    ): TeledruvwDatabase {
        val builder = Room.databaseBuilder(
            context,
            TeledruvwDatabase::class.java,
            "teledruvw_encrypted.db"
        )
        val sqlCipherLoaded = runCatching {
            System.loadLibrary("sqlcipher")
            true
        }.getOrDefault(false)

        if (sqlCipherLoaded) {
            val passphrase = keyManager.getOrCreateDatabasePassphrase()
            builder.openHelperFactory(SupportOpenHelperFactory(passphrase))
        }
        return builder
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
    }

    @Provides
    fun provideAccountDao(db: TeledruvwDatabase): AccountDao = db.accountDao()

    @Provides
    fun provideFolderDao(db: TeledruvwDatabase): FolderDao = db.folderDao()

    @Provides
    fun provideFileDao(db: TeledruvwDatabase): FileDao = db.fileDao()

    @Provides
    fun provideTransferDao(db: TeledruvwDatabase): TransferDao = db.transferDao()

    @Provides
    fun provideFavoriteDao(db: TeledruvwDatabase): FavoriteDao = db.favoriteDao()

    @Provides
    fun provideDownloadTaskDao(db: TeledruvwDatabase): DownloadTaskDao = db.downloadTaskDao()

    @Provides
    fun provideMyFolderDao(db: TeledruvwDatabase): MyFolderDao = db.myFolderDao()

    @Provides
    fun provideContactDao(db: TeledruvwDatabase): ContactDao = db.contactDao()
}
