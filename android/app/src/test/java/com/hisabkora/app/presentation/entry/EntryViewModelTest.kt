package com.hisabkora.app.presentation.entry

import com.hisabkora.app.domain.category.CategoryResolver
import com.hisabkora.app.domain.category.CategoryRuleRepository
import com.hisabkora.app.domain.category.MerchantCategoryRule
import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.model.TransactionSource
import com.hisabkora.app.domain.repo.TransactionRepository
import com.hisabkora.app.sync.FakeSyncScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class EntryViewModelTest {

    private lateinit var repo: FakeTransactionRepository
    private lateinit var scheduler: FakeSyncScheduler
    private lateinit var viewModel: EntryViewModel
    private val testDispatcher: TestDispatcher = StandardTestDispatcher()
    private val fixedInstant = Instant.parse("2026-10-21T12:00:00Z")
    private val fixedClock: Clock = Clock.fixed(fixedInstant, ZoneOffset.UTC)

    @Before
    fun setUp() {
        // ViewModel scope launches on Dispatchers.Main; swap it for the test
        // dispatcher so viewModelScope work is deterministic and advances
        // only under advanceUntilIdle().
        Dispatchers.setMain(testDispatcher)
        repo = FakeTransactionRepository()
        scheduler = FakeSyncScheduler()
        viewModel = EntryViewModel(repo, fixedClock, scheduler)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `blank amount triggers AMOUNT_REQUIRED and does not call repo`() = runTest {
        viewModel.onAmountChange("")
        viewModel.onMerchantChange("Groceries")
        viewModel.onSave()

        val mask = viewModel.state.value.errors
        assertTrue(EntryUiState.Errors.isActive(mask, EntryUiState.Errors.AMOUNT_REQUIRED))
        assertEquals(0, repo.addCallCount)
    }

    @Test
    fun `zero or negative amount triggers AMOUNT_INVALID`() = runTest {
        viewModel.onAmountChange("0")
        viewModel.onMerchantChange("Groceries")
        viewModel.onSave()
        assertTrue(
            EntryUiState.Errors.isActive(
                viewModel.state.value.errors,
                EntryUiState.Errors.AMOUNT_INVALID,
            ),
        )
    }

    @Test
    fun `blank merchant triggers MERCHANT_REQUIRED`() = runTest {
        viewModel.onAmountChange("100")
        viewModel.onMerchantChange("   ")
        viewModel.onSave()
        assertTrue(
            EntryUiState.Errors.isActive(
                viewModel.state.value.errors,
                EntryUiState.Errors.MERCHANT_REQUIRED,
            ),
        )
    }

    @Test
    fun `valid income save calls repo with INCOME and fixed clock timestamp`() = runTest(testDispatcher) {
        viewModel.onKindChange(EntryUiState.Kind.INCOME)
        viewModel.onAmountChange("250.50")
        viewModel.onMerchantChange("Salary")
        viewModel.onSave()
        advanceUntilIdle()

        val call = repo.lastAdd
        assertEquals(TransactionKind.INCOME, call?.kind)
        assertEquals(0, BigDecimal("250.50").compareTo(call?.amount))
        assertEquals("Salary", call?.merchant)
        assertEquals(fixedInstant, call?.occurredAt)
        assertTrue(viewModel.events.value is EntryEvent.Saved)
    }

    @Test
    fun `a successful save asks the scheduler to push the new row`() = runTest(testDispatcher) {
        // Without this the row sits in the local ledger marked PENDING
        // and nothing ever pushes it — the app would look like it was
        // syncing while never doing so.
        viewModel.onAmountChange("10")
        viewModel.onMerchantChange("Tea")
        viewModel.onSave()
        advanceUntilIdle()

        assertEquals(1, scheduler.enqueueNowCount)
    }

    @Test
    fun `a failed save does not ask the scheduler to push anything`() = runTest(testDispatcher) {
        repo.failNext = true
        viewModel.onAmountChange("10")
        viewModel.onMerchantChange("Tea")
        viewModel.onSave()
        advanceUntilIdle()

        assertEquals(0, scheduler.enqueueNowCount)
    }

    @Test
    fun `note is normalised to null when blank`() = runTest(testDispatcher) {
        viewModel.onAmountChange("10")
        viewModel.onMerchantChange("Tea")
        viewModel.onNoteChange("   ")
        viewModel.onSave()
        advanceUntilIdle()

        assertEquals(null, repo.lastAdd?.note)
    }

    @Test
    fun `repo failure surfaces SAVE_FAILED`() = runTest(testDispatcher) {
        repo.failNext = true
        viewModel.onAmountChange("10")
        viewModel.onMerchantChange("Tea")
        viewModel.onSave()
        advanceUntilIdle()

        assertTrue(
            EntryUiState.Errors.isActive(
                viewModel.state.value.errors,
                EntryUiState.Errors.SAVE_FAILED,
            ),
        )
        assertFalse(viewModel.state.value.isSaving)
    }

    @Test
    fun `loadForEdit populates existing transaction and updates it on save`() = runTest(testDispatcher) {
        val existing = repo.add(
            kind = TransactionKind.EXPENSE,
            amount = BigDecimal("120.00"),
            merchant = "Old Shop",
            note = "initial",
            occurredAt = fixedInstant,
            category = TransactionCategory.UNCATEGORISED,
            accountTag = AccountTag.CASH,
        ).getOrThrow()

        viewModel.loadForEdit(existing.id.toString())
        advanceUntilIdle()

        assertTrue(viewModel.state.value.isEditMode)
        assertEquals("Old Shop", viewModel.state.value.merchant)
        assertEquals("120.00", viewModel.state.value.amountText)

        viewModel.onMerchantChange("Shwapno")
        viewModel.onAmountChange("150.00")
        viewModel.onCategoryChange(TransactionCategory.SHOPPING)
        viewModel.onAccountChange(AccountTag.BKASH)
        viewModel.onSave()
        advanceUntilIdle()

        val updated = repo.getById(existing.id)
        assertEquals("Shwapno", updated?.merchant)
        assertEquals(15_000L, updated?.amountMinor)
        assertEquals(TransactionCategory.SHOPPING, updated?.category)
        assertEquals(AccountTag.BKASH, updated?.accountTag)
        assertTrue(viewModel.events.value is EntryEvent.Saved)
    }

    @Test
    fun `sub-paisa amount rounding to zero triggers AMOUNT_INVALID`() = runTest(testDispatcher) {
        viewModel.onAmountChange("0.001")
        viewModel.onMerchantChange("Tea")
        viewModel.onSave()

        assertTrue(
            EntryUiState.Errors.isActive(
                viewModel.state.value.errors,
                EntryUiState.Errors.AMOUNT_INVALID,
            ),
        )
        assertEquals(0, repo.addCallCount)
    }

    @Test
    fun `saved merchant rule takes priority over keyword inference on save`() = runTest(testDispatcher) {
        val rules = object : CategoryRuleRepository {
            override fun observeAll(): Flow<List<MerchantCategoryRule>> = MutableStateFlow(emptyList())
            override suspend fun findCategory(merchant: String): TransactionCategory? =
                if (CategoryResolver.normalizeMerchantKey(merchant) == "pathao") TransactionCategory.FOOD else null
            override suspend fun saveRule(merchant: String, category: TransactionCategory) {}
            override suspend fun deleteRule(merchantKey: String) {}
            override suspend fun replaceAll(rules: List<MerchantCategoryRule>) {}
        }
        val vm = EntryViewModel(repo, fixedClock, scheduler, rules)
        vm.onAmountChange("150")
        vm.onMerchantChange("Pathao") // keyword infers TRANSPORT, saved rule prefers FOOD
        vm.onSave()
        advanceUntilIdle()

        assertEquals(TransactionCategory.FOOD, repo.observeAll().first().single().category)
    }
}

/**
 * Minimal in-memory fake. Enough surface for EntryViewModel without pulling
 * in MockK — the interface is small, and a hand-written fake is easier to
 * read than a mock with relaxed answers.
 */
private class FakeTransactionRepository : TransactionRepository {
    var addCallCount = 0
        private set
    var failNext = false
    var lastAdd: AddCall? = null
        private set

    data class AddCall(
        val kind: TransactionKind,
        val amount: BigDecimal,
        val merchant: String,
        val note: String?,
        val occurredAt: Instant,
        val source: TransactionSource,
    )

    private val store = MutableStateFlow<List<Transaction>>(emptyList())

    override fun observeAll(): Flow<List<Transaction>> = store

    override fun observeBalance(): Flow<Long> =
        store.map { list -> list.sumOf { if (it.kind == TransactionKind.INCOME) it.amountMinor else -it.amountMinor } }

    override fun observeById(id: UUID): Flow<Transaction?> =
        store.map { list -> list.firstOrNull { it.id == id } }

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
        addCallCount++
        lastAdd = AddCall(kind, amount, merchant, note, occurredAt, source)
        if (failNext) {
            failNext = false
            return Result.failure(IllegalStateException("disk full"))
        }
        val txn = Transaction(
            id = UUID.randomUUID(),
            kind = kind,
            amountMinor = amount.movePointRight(2).longValueExact(),
            currency = "BDT",
            merchant = merchant,
            note = note,
            occurredAt = occurredAt,
            source = source,
            category = category ?: TransactionCategory.UNCATEGORISED,
            accountTag = accountTag,
        )
        store.value = store.value + txn
        return Result.success(txn)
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
    ): Result<Transaction> {
        val current = store.value.firstOrNull { it.id == id }
            ?: return Result.failure(NoSuchElementException())
        val updated = current.copy(
            kind = kind,
            amountMinor = amount.movePointRight(2).longValueExact(),
            merchant = merchant,
            note = note,
            occurredAt = occurredAt,
            category = category,
            accountTag = accountTag,
            updatedAt = updatedAt,
        )
        store.value = store.value.map { if (it.id == id) updated else it }
        return Result.success(updated)
    }

    override suspend fun attachReceiptAndMerge(
        targetSmsTransactionId: UUID,
        receiptPath: String?,
        merchantOverride: String?,
        categoryOverride: TransactionCategory?,
        noteAddition: String?,
        duplicateTransactionIdToRemove: UUID?,
        updatedAt: Instant,
    ): Result<Transaction> = Result.failure(UnsupportedOperationException())

    override suspend fun delete(id: UUID): Result<Unit> {
        store.value = store.value.filterNot { it.id == id }
        return Result.success(Unit)
    }

    override suspend fun getById(id: UUID): Transaction? = store.value.firstOrNull { it.id == id }

    override suspend fun findByTxnId(txnId: String): Transaction? =
        store.value.firstOrNull { it.txnId == txnId }
}