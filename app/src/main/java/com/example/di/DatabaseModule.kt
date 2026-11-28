package com.example.di

import android.content.Context
import androidx.room.Room
import com.example.data.db.DatabaseKeyManager
import com.example.data.db.TeledruvwDatabase
import com.example.data.db.dao.AccountDao
import com.example.data.db.dao.FileDao
import com.example.data.db.dao.FolderDao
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
        return builder.fallbackToDestructiveMigration(dropAllTables = true).build()
    }

    @Provides
    fun provideAccountDao(db: TeledruvwDatabase): AccountDao = db.accountDao()

    @Provides
    fun provideFolderDao(db: TeledruvwDatabase): FolderDao = db.folderDao()

    @Provides
    fun provideFileDao(db: TeledruvwDatabase): FileDao = db.fileDao()

    @Provides
    fun provideTransferDao(db: TeledruvwDatabase): TransferDao = db.transferDao()
}
