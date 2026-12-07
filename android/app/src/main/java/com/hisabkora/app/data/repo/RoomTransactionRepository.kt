package com.hisabkora.app.data.repo

import androidx.room.withTransaction
import com.hisabkora.app.data.db.HisabKoraDatabase
import com.hisabkora.app.data.db.SyncStateDao
import com.hisabkora.app.data.db.SyncStateEntity
import com.hisabkora.app.data.db.TransactionDao
import com.hisabkora.app.data.db.TransactionEntity
import com.hisabkora.app.data.mapper.MAX_SAFE_MINOR_UNITS
import com.hisabkora.app.data.mapper.toDomain
import com.hisabkora.app.data.mapper.toSignedMinor
import com.hisabkora.app.domain.category.CategoryResolver
import com.hisabkora.app.domain.category.CategoryRuleRepository
import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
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

@Singleton
class RoomTransactionRepository @Inject constructor(
    private val dao: TransactionDao,
    private val syncStateDao: SyncStateDao,
    private val categoryRules: CategoryRuleRepository? = null,
    private val db: HisabKoraDatabase,
    private val io: CoroutineDispatcher,
) : TransactionRepository {

    override fun observeAll(): Flow<List<Transaction>> =
        dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override fun observeBalance(): Flow<Long> = dao.observeBalanceMinor()

    override fun observeById(id: UUID): Flow<Transaction?> =
        dao.observeById(id.toString()).map { it?.toDomain() }

    override suspend fun add(
        kind: TransactionKind,
        amount: BigDecimal,
        merchant: String,
        note: String?,
        occurredAt: Instant,
        source: TransactionSource,
        category: TransactionCategory?,
        accountTag: AccountTag,
        txnId: String?,
        feeMinor: Long,
        reportedBalanceMinor: Long?,
        needsReview: Boolean,
        receiptPath: String?,
    ): Result<Transaction> = withContext(io) {
        runCatching {
            require(amount > BigDecimal.ZERO) { "Amount must be positive, got $amount" }
            require(merchant.isNotBlank()) { "Merchant must not be blank" }

            val cleanTxnId = txnId?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanTxnId != null) {
                val existing = dao.getByTxnId(cleanTxnId)
                if (existing != null) {
                    return@runCatching existing.toDomain()
                }
            }

            val trimmedMerchant = merchant.trim()
            val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }
            val resolvedCategory = resolveCategory(
                explicit = category,
                merchant = trimmedMerchant,
                kind = kind,
                note = cleanNote,
            )

            val nowMillis = occurredAt.toEpochMilli()
            val signedMinor = toSignedMinor(amount, kind)
            require(signedMinor != 0L && kotlin.math.abs(signedMinor) <= MAX_SAFE_MINOR_UNITS) {
                "Amount minor units out of supported range: $signedMinor"
            }
            val entity = TransactionEntity(
                id = UUID.randomUUID().toString(),
                kind = kind.name,
                amountMinor = signedMinor,
                currency = CURRENCY,
                merchant = trimmedMerchant,
                note = cleanNote,
                occurredAtMillis = nowMillis,
                source = source.name,
                category = resolvedCategory.name,
                accountTag = accountTag.name,
                txnId = cleanTxnId,
                feeMinor = feeMinor,
                reportedBalanceMinor = reportedBalanceMinor,
                needsReview = needsReview,
                receiptPath = receiptPath,
                updatedAtMillis = maxOf(nowMillis, Instant.now().toEpochMilli()),
            )
            db.withTransaction {
                dao.upsert(entity)
                markPending(entity.id)
            }
            entity.toDomain()
        }
    }

    override suspend fun update(
        id: UUID,
        kind: TransactionKind,
        amount: BigDecimal,
        merchant: String,
        note: String?,
        occurredAt: Instant,
        category: TransactionCategory,
        accountTag: AccountTag,
        needsReview: Boolean,
        receiptPath: String?,
        updatedAt: Instant,
    ): Result<Transaction> = withContext(io) {
        runCatching {
            require(amount > BigDecimal.ZERO) { "Amount must be positive, got $amount" }
            require(merchant.isNotBlank()) { "Merchant must not be blank" }

            val signedMinor = toSignedMinor(amount, kind)
            require(signedMinor != 0L && kotlin.math.abs(signedMinor) <= MAX_SAFE_MINOR_UNITS) {
                "Amount minor units out of supported range: $signedMinor"
            }
            val existing = dao.getById(id.toString())
                ?: throw NoSuchElementException("Transaction $id not found")

            val updated = existing.copy(
                kind = kind.name,
                amountMinor = signedMinor,
                merchant = merchant.trim(),
                note = note?.trim()?.takeIf { it.isNotEmpty() },
                occurredAtMillis = occurredAt.toEpochMilli(),
                category = category.name,
                accountTag = accountTag.name,
                needsReview = needsReview,
                receiptPath = receiptPath ?: existing.receiptPath,
                updatedAtMillis = updatedAt.toEpochMilli(),
            )
            db.withTransaction {
                dao.upsert(updated)
                markPending(updated.id)
            }
            updated.toDomain()
        }
    }

    override suspend fun attachReceiptAndMerge(
        targetSmsTransactionId: UUID,
        receiptPath: String?,
        merchantOverride: String?,
        categoryOverride: TransactionCategory?,
        noteAddition: String?,
        duplicateTransactionIdToRemove: UUID?,
        updatedAt: Instant,
    ): Result<Transaction> = withContext(io) {
        runCatching {
            val target = dao.getById(targetSmsTransactionId.toString())
                ?: throw NoSuchElementException("Target transaction $targetSmsTransactionId not found")

            val mergedNote = listOfNotNull(
                target.note?.takeIf { it.isNotBlank() },
                noteAddition?.trim()?.takeIf { it.isNotBlank() },
            ).distinct().joinToString(" · ").takeIf { it.isNotBlank() }

            val updated = target.copy(
                merchant = merchantOverride?.trim()?.takeIf { it.isNotEmpty() } ?: target.merchant,
                category = categoryOverride?.name ?: target.category,
                note = mergedNote,
                receiptPath = receiptPath ?: target.receiptPath,
                needsReview = false,
                updatedAtMillis = updatedAt.toEpochMilli(),
            )

            db.withTransaction {
                dao.upsert(updated)
                markPending(updated.id)
                if (duplicateTransactionIdToRemove != null &&
                    duplicateTransactionIdToRemove != targetSmsTransactionId
                ) {
                    val dupId = duplicateTransactionIdToRemove.toString()
                    dao.deleteById(dupId)
                    markPending(dupId)
                }
            }
            updated.toDomain()
        }
    }

    override suspend fun delete(id: UUID): Result<Unit> = withContext(io) {
        runCatching {
            db.withTransaction {
                dao.deleteById(id.toString())
                markPending(id.toString())
            }
        }
    }

    override suspend fun getById(id: UUID): Transaction? = withContext(io) {
        dao.getById(id.toString())?.toDomain()
    }

    override suspend fun findByTxnId(txnId: String): Transaction? = withContext(io) {
        dao.getByTxnId(txnId.trim())?.toDomain()
    }

    private suspend fun resolveCategory(
        explicit: TransactionCategory?,
        merchant: String,
        kind: TransactionKind,
        note: String?,
    ): TransactionCategory {
        if (explicit != null && explicit != TransactionCategory.UNCATEGORISED) {
            return explicit
        }
        val savedRule = categoryRules?.findCategory(merchant)
        if (savedRule != null) {
            return savedRule
        }
        if (explicit == TransactionCategory.UNCATEGORISED) {
            return CategoryResolver.infer(merchant, kind, note)
        }
        return CategoryResolver.infer(merchant, kind, note)
    }

    private suspend fun markPending(transactionId: String) {
        syncStateDao.upsert(
            SyncStateEntity(
                transactionId = transactionId,
                status = SyncStatus.PENDING.name,
            ),
        )
    }

    private companion object {
        const val CURRENCY = "BDT"
    }
}
