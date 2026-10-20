package com.hisabkora.app.core.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Singleton

/**
 * Injects a [Clock] rather than calling Instant.now() directly.
 *
 * This is the one real reason for the indirection: transaction timestamps
 * become part of the domain contract (they drive ordering and later, the
 * sync conflict resolution). A fixed Clock in tests makes "happened at time
 * T" assertable instead of flaky.
 */
@Module
@InstallIn(SingletonComponent::class)
object CoreModule {

    @Provides
    @Singleton
    fun provideClock(): Clock = Clock.systemUTC()
}