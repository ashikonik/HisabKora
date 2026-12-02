package com.hisabkora.app.data.di

import android.content.Context
import androidx.room.Room
import com.hisabkora.app.data.db.HisabKoraDatabase
import com.hisabkora.app.data.db.MerchantCategoryRuleDao
import com.hisabkora.app.data.db.PendingSmsReviewDao
import com.hisabkora.app.data.db.SyncStateDao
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
        )
            // Required: without this, an existing v1 install throws on open
            // rather than upgrading. Never enable fallbackToDestructiveMigration
            // here — silently deleting a user's ledger is worse than a crash.
            .addMigrations(*HisabKoraDatabase.ALL_MIGRATIONS)
            .build()

    @Provides
    fun provideTransactionDao(db: HisabKoraDatabase): TransactionDao = db.transactionDao()

    @Provides
    fun provideSyncStateDao(db: HisabKoraDatabase): SyncStateDao = db.syncStateDao()

    @Provides
    fun provideMerchantCategoryRuleDao(db: HisabKoraDatabase): MerchantCategoryRuleDao =
        db.merchantCategoryRuleDao()

    @Provides
    fun providePendingSmsReviewDao(db: HisabKoraDatabase): PendingSmsReviewDao =
        db.pendingSmsReviewDao()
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