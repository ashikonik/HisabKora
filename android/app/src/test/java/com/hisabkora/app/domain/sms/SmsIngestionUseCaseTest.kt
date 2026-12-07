package com.hisabkora.app.domain.sms

import com.hisabkora.app.data.db.PendingSmsReviewDao
import com.hisabkora.app.data.db.PendingSmsReviewEntity
import com.hisabkora.app.domain.category.CategoryResolver
import com.hisabkora.app.domain.category.CategoryRuleRepository
import com.hisabkora.app.domain.category.MerchantCategoryRule
import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.model.TransactionSource
import com.hisabkora.app.domain.repo.TransactionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

class SmsIngestionUseCaseTest {

    private val now = Instant.parse("2026-02-15T12:00:00Z")

    @Test
    fun `ignores OTP, deduplicates matching TrxID, applies merchant rule, and queues unrecognized SMS`() = runTest {
        val repo = InMemoryTxRepo()
        val rules = InMemoryRuleRepo().also {
            it.saveRule("Cafe Karim", TransactionCategory.FOOD)
        }
        val reviewDao = InMemoryPendingReviewDao()
        val useCase = SmsIngestionUseCase(repo, rules, reviewDao)

        // 1. OTP is ignored
        val otp = useCase.ingest("bKash", "Your OTP is 123456. Do not share.", now)
        assertTrue(otp is SmsIngestionResult.Ignored)
        assertEquals(0, repo.items.value.size)

        // 2. Payment SMS creates transaction and uses learned merchant category rule
        val payMsg = "Payment of Tk 350.00 to Cafe Karim is successful. Fee Tk 0.00. Balance Tk 1,200.00. TrxID 99CAFE01"
        val first = useCase.ingest("bKash", payMsg, now)
        assertTrue(first is SmsIngestionResult.Imported)
        val created = (first as SmsIngestionResult.Imported).transaction
        assertEquals(TransactionCategory.FOOD, created.category)
        assertEquals("99CAFE01", created.txnId)
        assertEquals(TransactionSource.SMS, created.source)

        // 3. Re-ingesting identical TrxID skips safely without duplicate
        val second = useCase.ingest("bKash", payMsg, now.plusSeconds(60))
        assertEquals(SmsIngestionResult.DuplicateSkipped, second)
        assertEquals(1, repo.items.value.size)

        // 4. Financial-looking SMS from unknown bank goes to pending review queue
        val unparsed = useCase.ingest("ABCBANK", "Account notice: Tk 900.00 settled via XYZ987654, TrxID ABC777888.", now)
        assertTrue(unparsed is SmsIngestionResult.QueuedForReview)
        assertEquals(1, reviewDao.rows.value.size)

        // 5. Parsed bank SMS without TrxID still deduplicates on re-ingest
        val bankNoTxn = "Your A/C ****9876 has been credited with BDT 65,000.00 for Monthly Salary. Avl Bal: BDT 82,000.00"
        val bankFirst = useCase.ingest("BRACBANK", bankNoTxn, now)
        assertTrue(bankFirst is SmsIngestionResult.Imported)
        val bankRepeat = useCase.ingest("BRACBANK", bankNoTxn, now.plusSeconds(120))
        assertEquals(SmsIngestionResult.DuplicateSkipped, bankRepeat)
    }

    private class InMemoryTxRepo : TransactionRepository {
        val items = MutableStateFlow<List<Transaction>>(emptyList())

        override fun observeAll(): Flow<List<Transaction>> = items
        override fun observeBalance(): Flow<Long> = items.map { list ->
            list.sumOf { if (it.kind == TransactionKind.INCOME) it.amountMinor else -it.amountMinor }
        }
        override fun observeById(id: UUID): Flow<Transaction?> = items.map { list -> list.find { it.id == id } }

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
        ): Result<Transaction> {
            val tx = Transaction(
                id = UUID.randomUUID(),
                kind = kind,
                amountMinor = amount.multiply(BigDecimal(100)).toLong(),
                currency = "BDT",
                merchant = merchant,
                note = note,
                occurredAt = occurredAt,
                source = source,
                category = category ?: TransactionCategory.UNCATEGORISED,
                accountTag = accountTag,
                txnId = txnId,
                feeMinor = feeMinor,
                reportedBalanceMinor = reportedBalanceMinor,
                needsReview = needsReview,
                receiptPath = receiptPath,
            )
            items.value = items.value + tx
            return Result.success(tx)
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
        ): Result<Transaction> = error("unused")

        override suspend fun attachReceiptAndMerge(
            targetSmsTransactionId: UUID,
            receiptPath: String?,
            merchantOverride: String?,
            categoryOverride: TransactionCategory?,
            noteAddition: String?,
            duplicateTransactionIdToRemove: UUID?,
            updatedAt: Instant,
        ): Result<Transaction> = error("unused")

        override suspend fun delete(id: UUID): Result<Unit> = error("unused")
        override suspend fun getById(id: UUID): Transaction? = items.value.find { it.id == id }
        override suspend fun findByTxnId(txnId: String): Transaction? = items.value.find { it.txnId == txnId }
    }

    private class InMemoryRuleRepo : CategoryRuleRepository {
        val map = mutableMapOf<String, MerchantCategoryRule>()
        override fun observeAll(): Flow<List<MerchantCategoryRule>> = MutableStateFlow(map.values.toList())
        override suspend fun findCategory(merchant: String): TransactionCategory? =
            map[CategoryResolver.normalizeMerchantKey(merchant)]?.category
        override suspend fun saveRule(merchant: String, category: TransactionCategory) {
            val key = CategoryResolver.normalizeMerchantKey(merchant)
            map[key] = MerchantCategoryRule(key, merchant, category, Instant.now())
        }
        override suspend fun deleteRule(merchantKey: String) {
            map.remove(merchantKey)
        }
        override suspend fun replaceAll(rules: List<MerchantCategoryRule>) {
            map.clear()
            rules.forEach { map[it.merchantKey] = it }
        }
    }

    private class InMemoryPendingReviewDao : PendingSmsReviewDao {
        val rows = MutableStateFlow<List<PendingSmsReviewEntity>>(emptyList())
        override fun observePending(): Flow<List<PendingSmsReviewEntity>> =
            rows.map { list -> list.filter { it.status == "PENDING" } }
        override suspend fun getById(id: String): PendingSmsReviewEntity? =
            rows.value.find { it.id == id }
        override fun observePendingCount(): Flow<Int> =
            rows.map { list -> list.count { it.status == "PENDING" } }
        override suspend fun insertIfAbsent(entity: PendingSmsReviewEntity): Long {
            if (rows.value.any { it.id == entity.id }) return -1L
            rows.value = rows.value + entity
            return 1L
        }
        override suspend fun updateStatus(id: String, status: String) {
            rows.value = rows.value.map { if (it.id == id) it.copy(status = status) else it }
        }
    }
}
