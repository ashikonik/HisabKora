package com.hisabkora.app.presentation.analytics

import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.repo.TransactionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AnalyticsViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `category drilldown filters to EXPENSE transactions only`() = runTest {
        val now = ZonedDateTime.now(ZoneId.systemDefault()).toInstant()
        val store = MutableStateFlow(
            listOf(
                Transaction(
                    id = UUID.randomUUID(),
                    kind = TransactionKind.EXPENSE,
                    amountMinor = 15_000L,
                    currency = "BDT",
                    merchant = "Cafe",
                    note = null,
                    occurredAt = now,
                    category = TransactionCategory.FOOD,
                    accountTag = AccountTag.CASH,
                ),
                Transaction(
                    id = UUID.randomUUID(),
                    kind = TransactionKind.INCOME,
                    amountMinor = 50_000L,
                    currency = "BDT",
                    merchant = "Refund tagged FOOD",
                    note = null,
                    occurredAt = now,
                    category = TransactionCategory.FOOD,
                    accountTag = AccountTag.CASH,
                ),
            ),
        )
        val repo = object : TransactionRepository {
            override fun observeAll(): Flow<List<Transaction>> = store
            override fun observeBalance(): Flow<Long> = store.map { it.sumOf { t -> t.amountMinor } }
            override fun observeById(id: UUID): Flow<Transaction?> = store.map { l -> l.find { it.id == id } }
            override suspend fun add(
                kind: TransactionKind, amount: BigDecimal, merchant: String, note: String?, occurredAt: Instant,
                source: com.hisabkora.app.domain.model.TransactionSource, category: TransactionCategory?,
                accountTag: AccountTag, txnId: String?, feeMinor: Long, reportedBalanceMinor: Long?,
                needsReview: Boolean, receiptPath: String?,
            ): Result<Transaction> = error("unused")
            override suspend fun update(
                id: UUID, kind: TransactionKind, amount: BigDecimal, merchant: String, note: String?,
                occurredAt: Instant, category: TransactionCategory, accountTag: AccountTag,
                needsReview: Boolean, receiptPath: String?, updatedAt: Instant,
            ): Result<Transaction> = error("unused")
            override suspend fun attachReceiptAndMerge(
                targetSmsTransactionId: UUID, receiptPath: String?, merchantOverride: String?,
                categoryOverride: TransactionCategory?, noteAddition: String?,
                duplicateTransactionIdToRemove: UUID?, updatedAt: Instant,
            ): Result<Transaction> = error("unused")
            override suspend fun delete(id: UUID): Result<Unit> = error("unused")
            override suspend fun getById(id: UUID): Transaction? = null
            override suspend fun findByTxnId(txnId: String): Transaction? = null
        }

        val vm = AnalyticsViewModel(repo)
        val job = launch { vm.state.collect {} }
        advanceUntilIdle()

        vm.toggleCategoryFilter(TransactionCategory.FOOD)
        advanceUntilIdle()

        assertEquals(1, vm.state.value.visibleTransactions.size)
        assertEquals(TransactionKind.EXPENSE, vm.state.value.visibleTransactions.single().kind)
        job.cancel()
    }
}
