package com.hisabkora.app.data.di

import com.hisabkora.app.data.repo.RetrofitSyncRepository
import com.hisabkora.app.data.repo.RoomTransactionRepository
import com.hisabkora.app.domain.repo.SyncRepository
import com.hisabkora.app.domain.repo.TransactionRepository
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
}
