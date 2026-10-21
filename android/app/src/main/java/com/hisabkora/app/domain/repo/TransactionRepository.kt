package com.hisabkora.app.domain.repo

import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.model.TransactionSource
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/**
 * The only entry point between the data layer and anything else.
 *
 * Hilt binds the concrete Room-backed implementation in the data layer
 * (see com.hisabkora.app.data.di.RepositoryModule). ViewModels receive
 * this interface so they can be unit-tested with a fake without
 * touching Room.
 *
 * Returning Flow for read queries lets Compose observe the DB directly
 * via collectAsStateWithLifecycle. Writes return the persisted entity
 * (or a typed failure) so callers can perform follow-up work like
 * opening a confirmation toast.
 */
interface TransactionRepository {

    fun observeAll(): Flow<List<Transaction>>

    fun observeBalance(): Flow<Long>

    suspend fun add(
        kind: TransactionKind,
        amount: BigDecimal,
        merchant: String,
        note: String?,
        occurredAt: Instant,
        source: TransactionSource = TransactionSource.MANUAL,
    ): Result<Transaction>

    suspend fun delete(id: UUID): Result<Unit>

    suspend fun getById(id: UUID): Transaction?
}