package com.example.di

import com.example.data.repo.AccountRepositoryImpl
import com.example.data.repo.ContactRepositoryImpl
import com.example.data.repo.FileRepositoryImpl
import com.example.data.repo.FolderRepositoryImpl
import com.example.data.repo.TransferRepositoryImpl
import com.example.domain.repository.AccountRepository
import com.example.domain.repository.ContactRepository
import com.example.domain.repository.FileRepository
import com.example.domain.repository.FolderRepository
import com.example.domain.repository.TransferRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindAccountRepository(impl: AccountRepositoryImpl): AccountRepository

    @Binds
    @Singleton
    abstract fun bindFolderRepository(impl: FolderRepositoryImpl): FolderRepository

    @Binds
    @Singleton
    abstract fun bindFileRepository(impl: FileRepositoryImpl): FileRepository

    @Binds
    @Singleton
    abstract fun bindTransferRepository(impl: TransferRepositoryImpl): TransferRepository

    @Binds
    @Singleton
    abstract fun bindContactRepository(impl: ContactRepositoryImpl): ContactRepository
}
