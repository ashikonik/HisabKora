package com.hisabkora.app.data.di

import com.hisabkora.app.data.auth.AuthTokenRepository
import com.hisabkora.app.data.auth.AuthTokenStore
import com.hisabkora.app.data.repo.RetrofitSyncRepository
import com.hisabkora.app.data.repo.RoomCategoryRuleRepository
import com.hisabkora.app.data.repo.RoomTransactionRepository
import com.hisabkora.app.domain.category.CategoryRuleRepository
import com.hisabkora.app.domain.repo.SyncRepository
import com.hisabkora.app.domain.repo.TransactionRepository
import com.hisabkora.app.sync.SyncAnchorRepository
import com.hisabkora.app.sync.SyncAnchorStore
import com.hisabkora.app.sync.SyncScheduler
import com.hisabkora.app.sync.WorkManagerSyncScheduler
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Binds the domain interfaces to their data-layer implementations. This is
 * the seam that keeps the domain layer framework-free: nothing above the
 * data layer knows that Room or Retrofit exist.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindTransactionRepository(
        impl: RoomTransactionRepository,
    ): TransactionRepository

    @Binds
    @Singleton
    abstract fun bindCategoryRuleRepository(
        impl: RoomCategoryRuleRepository,
    ): CategoryRuleRepository

    /**
     * Slice 3 wires the network-backed sync repository here. Commit 1
     * ships a no-op implementation; commits 2 and 4 substitute the real
     * Retrofit call sites without changing this binding.
     */
    @Binds
    @Singleton
    abstract fun bindSyncRepository(
        impl: RetrofitSyncRepository,
    ): SyncRepository

    /**
     * Backing-store seams. The repositories depend on these interfaces so
     * unit tests can swap in fakes without booting EncryptedSharedPreferences
     * or DataStore — both of which need real platform machinery.
     */
    @Binds
    @Singleton
    abstract fun bindAuthTokenRepository(
        impl: AuthTokenStore,
    ): AuthTokenRepository

    @Binds
    @Singleton
    abstract fun bindSyncAnchorRepository(
        impl: SyncAnchorStore,
    ): SyncAnchorRepository

    /**
     * WorkManager needs a real `Context` and a running worker factory, so
     * the concrete scheduler cannot be exercised in a plain JVM test.
     * Binding the interface lets the callers — the save ViewModels, the
     * coordinator, the dashboard chip — be unit-tested against a fake.
     */
    @Binds
    @Singleton
    abstract fun bindSyncScheduler(
        impl: WorkManagerSyncScheduler,
    ): SyncScheduler
}
