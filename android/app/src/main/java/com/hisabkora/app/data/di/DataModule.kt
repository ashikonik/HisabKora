package com.hisabkora.app.data.di

import android.content.Context
import androidx.room.Room
import com.hisabkora.app.data.db.HisabKoraDatabase
import com.hisabkora.app.data.db.TransactionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import javax.inject.Singleton

/**
 * Provides the Room database and DAO. Both are @Singleton so the connection
 * pool and in-memory query cache are shared process-wide — opening a second
 * Room instance to the same file is a common source of "database is locked"
 * bugs.
 */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): HisabKoraDatabase =
        Room.databaseBuilder(
            context,
            HisabKoraDatabase::class.java,
            "hisabkora.db",
        ).build()

    @Provides
    fun provideTransactionDao(db: HisabKoraDatabase): TransactionDao = db.transactionDao()
}

/**
 * Injects a CoroutineDispatcher rather than hard-coding Dispatchers.IO at
 * call sites, so unit tests can substitute a deterministic test dispatcher.
 */
@Module
@InstallIn(SingletonComponent::class)
object DispatcherModule {

    @Provides
    @Singleton
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO
}