package com.hisabkora.app.data.di

import com.hisabkora.app.data.backup.BackupPreferences
import com.hisabkora.app.data.backup.BackupSettingsStore
import com.hisabkora.app.data.backup.DriveAppDataClient
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class BackupBindingsModule {

    @Binds
    @Singleton
    abstract fun bindBackupPreferences(impl: BackupSettingsStore): BackupPreferences
}

@Module
@InstallIn(SingletonComponent::class)
object BackupNetworkModule {

    /**
     * Separate bare [OkHttpClient] so HisabKora JWT Bearer interceptor never
     * leaks tokens to Google Drive / OAuth endpoints.
     */
    @Provides
    @Singleton
    fun provideDriveAppDataClient(): DriveAppDataClient =
        DriveAppDataClient(httpClient = OkHttpClient.Builder().build())
}
