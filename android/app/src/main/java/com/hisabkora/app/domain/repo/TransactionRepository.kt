package com.hisabkora.app.domain.repo

import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.model.TransactionSource
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

interface TransactionRepository {

    fun observeAll(): Flow<List<Transaction>>

    fun observeBalance(): Flow<Long>

    fun observeById(id: UUID): Flow<Transaction?>

    suspend fun add(
        kind: TransactionKind,
        amount: BigDecimal,
        merchant: String,
        note: String?,
        occurredAt: Instant,
        source: TransactionSource = TransactionSource.MANUAL,
        category: TransactionCategory? = null,
        accountTag: AccountTag = AccountTag.CASH,
        txnId: String? = null,
        feeMinor: Long = 0L,
        reportedBalanceMinor: Long? = null,
        needsReview: Boolean = false,
        receiptPath: String? = null,
    ): Result<Transaction>

    suspend fun update(
        id: UUID,
        kind: TransactionKind,
        amount: BigDecimal,
        merchant: String,
        note: String?,
        occurredAt: Instant,
        category: TransactionCategory,
        accountTag: AccountTag,
        needsReview: Boolean = false,
        receiptPath: String? = null,
        updatedAt: Instant = Instant.now(),
    ): Result<Transaction>

    suspend fun attachReceiptAndMerge(
        targetSmsTransactionId: UUID,
        receiptPath: String?,
        merchantOverride: String?,
        categoryOverride: TransactionCategory?,
        noteAddition: String?,
        duplicateTransactionIdToRemove: UUID? = null,
        updatedAt: Instant = Instant.now(),
    ): Result<Transaction>

    suspend fun delete(id: UUID): Result<Unit>

    suspend fun getById(id: UUID): Transaction?

    suspend fun findByTxnId(txnId: String): Transaction?
}
