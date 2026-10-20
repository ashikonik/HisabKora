package com.hisabkora.app.data.di

import com.hisabkora.app.data.repo.RoomTransactionRepository
import com.hisabkora.app.domain.repo.TransactionRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Binds the domain interface to its data-layer implementation. This is the
 * seam that keeps the domain layer framework-free: nothing above the data
 * layer knows that Room exists.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindTransactionRepository(
        impl: RoomTransactionRepository,
    ): TransactionRepository
}