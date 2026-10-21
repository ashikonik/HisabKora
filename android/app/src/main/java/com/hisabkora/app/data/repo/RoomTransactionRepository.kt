package com.hisabkora.app.data.repo

import com.hisabkora.app.data.db.TransactionDao
import com.hisabkora.app.data.db.TransactionEntity
import com.hisabkora.app.data.mapper.toDomain
import com.hisabkora.app.data.mapper.toSignedMinor
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.model.TransactionSource
import com.hisabkora.app.domain.repo.TransactionRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Room-backed implementation of [TransactionRepository].
 *
 * Writes are wrapped in runCatching and returned as [Result] so a failed
 * insert (disk full, DB locked) surfaces as a typed failure the ViewModel
 * can turn into user-facing text instead of an unhandled exception.
 */
@Singleton
class RoomTransactionRepository @Inject constructor(
    private val dao: TransactionDao,
    private val io: CoroutineDispatcher,
) : TransactionRepository {

    override fun observeAll(): Flow<List<Transaction>> =
        dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override fun observeBalance(): Flow<Long> = dao.observeBalanceMinor()

    override suspend fun add(
        kind: TransactionKind,
        amount: BigDecimal,
        merchant: String,
        note: String?,
        occurredAt: Instant,
        source: TransactionSource,
    ): Result<Transaction> = withContext(io) {
        runCatching {
            // Validate at the boundary: a non-positive amount is a caller bug,
            // and storing it would corrupt the SUM-based balance.
            require(amount > BigDecimal.ZERO) { "Amount must be positive, got $amount" }
            require(merchant.isNotBlank()) { "Merchant must not be blank" }

            val entity = TransactionEntity(
                id = UUID.randomUUID().toString(),
                kind = kind.name,
                amountMinor = toSignedMinor(amount, kind),
                currency = CURRENCY,
                merchant = merchant.trim(),
                note = note?.trim()?.takeIf { it.isNotEmpty() },
                occurredAtMillis = occurredAt.toEpochMilli(),
                source = source.name,
            )
            dao.upsert(entity)
            entity.toDomain()
        }
    }

    override suspend fun delete(id: UUID): Result<Unit> = withContext(io) {
        runCatching { dao.deleteById(id.toString()) }
    }

    override suspend fun getById(id: UUID): Transaction? = withContext(io) {
        dao.getById(id.toString())?.toDomain()
    }

    private companion object {
        /** Single-currency MVP. Slice 5 adds a per-account currency. */
        const val CURRENCY = "BDT"
    }
}