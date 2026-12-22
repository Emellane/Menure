package com.menure.app.di

import com.menure.app.data.repository.AuthRepositoryImpl
import com.menure.app.data.repository.DownloadRepositoryImpl
import com.menure.app.data.repository.LibraryRepositoryImpl
import com.menure.app.domain.repository.AuthRepository
import com.menure.app.domain.repository.DownloadRepository
import com.menure.app.domain.repository.LibraryRepository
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
    abstract fun bindAuthRepository(impl: AuthRepositoryImpl): AuthRepository

    @Binds
    @Singleton
    abstract fun bindLibraryRepository(impl: LibraryRepositoryImpl): LibraryRepository

    @Binds
    @Singleton
    abstract fun bindDownloadRepository(impl: DownloadRepositoryImpl): DownloadRepository
}
