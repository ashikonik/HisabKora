package com.hisabkora.app.data.repo

import androidx.room.withTransaction
import com.hisabkora.app.data.db.HisabKoraDatabase
import com.hisabkora.app.data.db.SyncStateDao
import com.hisabkora.app.data.db.SyncStateEntity
import com.hisabkora.app.data.db.TransactionDao
import com.hisabkora.app.data.db.TransactionEntity
import com.hisabkora.app.data.mapper.toDomain
import com.hisabkora.app.data.mapper.toSignedMinor
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.model.TransactionSource
import com.hisabkora.app.domain.repo.TransactionRepository
import com.hisabkora.app.domain.sync.SyncStatus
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
 * Slice 3 adds a write-side effect: every successful insert or delete
 * also writes a `sync_state` row at status PENDING. The SyncWorker
 * picks those up on the next tick.
 *
 * **The transaction body and its sync marker are written in one database
 * transaction.** They have to be: a crash between the two writes orphans
 * the transaction — it exists locally, is invisible to the sync worker,
 * and never reaches the server. In the delete direction the failure is
 * worse, because the row is gone locally *and* the server never hears
 * about it, so the row resurrects on the next pull.
 *
 * Reads are unchanged — the dashboard Flow does not gain a join.
 */
@Singleton
class RoomTransactionRepository @Inject constructor(
    private val dao: TransactionDao,
    private val syncStateDao: SyncStateDao,
    private val db: HisabKoraDatabase,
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
            db.withTransaction {
                dao.upsert(entity)
                syncStateDao.upsert(
                    SyncStateEntity(
                        transactionId = entity.id,
                        status = SyncStatus.PENDING.name,
                    )
                )
            }
            entity.toDomain()
        }
    }

    override suspend fun delete(id: UUID): Result<Unit> = withContext(io) {
        runCatching {
            db.withTransaction {
                dao.deleteById(id.toString())
                // Mark the row as a tombstone the next push will replay.
                // We don't delete the sync_state row here — that would
                // happen automatically on a successful pull once the
                // server replays the tombstone. Until then, a local
                // "delete" is just a soft-delete on the wire.
                syncStateDao.upsert(
                    SyncStateEntity(
                        transactionId = id.toString(),
                        status = SyncStatus.PENDING.name,
                    )
                )
            }
        }
    }

    override suspend fun getById(id: UUID): Transaction? = withContext(io) {
        dao.getById(id.toString())?.toDomain()
    }

    private companion object {
        /** Single-currency MVP. Slice 5 adds a per-account currency. */
        const val CURRENCY = "BDT"
    }
}
