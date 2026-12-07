package com.hisabkora.app.presentation.dashboard

import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.repo.AuthState
import com.hisabkora.app.domain.repo.SyncError
import com.hisabkora.app.domain.repo.SyncRepository
import com.hisabkora.app.domain.repo.TransactionRepository
import com.hisabkora.app.domain.sync.Connectivity
import com.hisabkora.app.domain.sync.SyncState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.util.UUID

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class DashboardViewModelTest {

    private lateinit var repo: FakeTransactionRepository
    private lateinit var syncRepo: FakeSyncRepository
    private lateinit var viewModel: DashboardViewModel
    private val testDispatcher: TestDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repo = FakeTransactionRepository()
        syncRepo = FakeSyncRepository()
        viewModel = DashboardViewModel(repo, syncRepo)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `the balance is the signed sum of the transactions`() = runTest {
        val job = launch { viewModel.state.collect { } }
        advanceUntilIdle()

        repo.emit(
            listOf(
                txn(TransactionKind.INCOME, 25_000L),
                txn(TransactionKind.EXPENSE, -1_250L),
            ),
        )
        advanceUntilIdle()

        assertEquals(23_750L, viewModel.state.value.balanceMinor)
        job.cancel()
    }

    @Test
    fun `the auth state reaches the dashboard`() = runTest {
        val job = launch { viewModel.state.collect { } }
        advanceUntilIdle()
        assertEquals(AuthState.SignedOut, viewModel.state.value.authState)

        syncRepo.authState.value = AuthState.SignedIn("u-1", "a@b.com")
        advanceUntilIdle()

        assertEquals(AuthState.SignedIn("u-1", "a@b.com"), viewModel.state.value.authState)
        job.cancel()
    }

    @Test
    fun `the sync state reaches the dashboard`() = runTest {
        val job = launch { viewModel.state.collect { } }
        advanceUntilIdle()

        syncRepo.syncState.value = SyncState(
            pending = 3,
            failed = 0,
            connectivity = Connectivity.ONLINE,
        )
        advanceUntilIdle()

        val sync = viewModel.state.value.syncState
        assertTrue("the chip needs a sync state", sync != null)
        assertEquals(3, sync!!.pending)
        job.cancel()
    }

    @Test
    fun `filters transactions by search query, category, account, and uncategorised flag`() = runTest {
        val job = launch { viewModel.state.collect { } }
        advanceUntilIdle()

        repo.emit(
            listOf(
                txn(TransactionKind.EXPENSE, -300L, merchant = "Shawarma House", category = TransactionCategory.FOOD, account = AccountTag.BKASH),
                txn(TransactionKind.EXPENSE, -500L, merchant = "Corner Stall", category = TransactionCategory.UNCATEGORISED, account = AccountTag.CASH),
                txn(TransactionKind.EXPENSE, -900L, merchant = "DESCO", category = TransactionCategory.UTILITIES, account = AccountTag.NAGAD),
            ),
        )
        advanceUntilIdle()

        assertEquals(3, viewModel.state.value.transactions.size)

        viewModel.onSearchQueryChange("shawarma")
        advanceUntilIdle()
        assertEquals(listOf("Shawarma House"), viewModel.state.value.transactions.map { it.merchant })

        viewModel.onSearchQueryChange("")
        viewModel.onToggleUncategorisedOnly()
        advanceUntilIdle()
        assertEquals(listOf("Corner Stall"), viewModel.state.value.transactions.map { it.merchant })

        viewModel.clearFilters()
        viewModel.onSelectAccount(AccountTag.NAGAD)
        advanceUntilIdle()
        assertEquals(listOf("DESCO"), viewModel.state.value.transactions.map { it.merchant })
        job.cancel()
    }

    @Test
    fun `unfiltered and account-filtered hero balances align with SMS-anchored AccountsBalanceCalculator`() = runTest {
        val job = launch { viewModel.state.collect { } }
        advanceUntilIdle()

        repo.emit(
            listOf(
                Transaction(
                    id = UUID.randomUUID(),
                    kind = TransactionKind.EXPENSE,
                    amountMinor = 50_000L,
                    currency = "BDT",
                    merchant = "bKash Payment",
                    note = null,
                    occurredAt = Instant.parse("2026-10-10T10:00:00Z"),
                    source = com.hisabkora.app.domain.model.TransactionSource.SMS,
                    category = TransactionCategory.SHOPPING,
                    accountTag = AccountTag.BKASH,
                    reportedBalanceMinor = 500_000L,
                ),
                Transaction(
                    id = UUID.randomUUID(),
                    kind = TransactionKind.EXPENSE,
                    amountMinor = 10_000L,
                    feeMinor = 500L,
                    currency = "BDT",
                    merchant = "Cash Snack",
                    note = null,
                    occurredAt = Instant.parse("2026-10-10T12:00:00Z"),
                    source = com.hisabkora.app.domain.model.TransactionSource.MANUAL,
                    category = TransactionCategory.FOOD,
                    accountTag = AccountTag.CASH,
                ),
            ),
        )
        advanceUntilIdle()

        // Combined: 500,000 (bKash anchor) - 10,500 (cash + fee) = 489,500
        assertEquals(489_500L, viewModel.state.value.balanceMinor)

        viewModel.onSelectAccount(AccountTag.BKASH)
        advanceUntilIdle()
        assertEquals(500_000L, viewModel.state.value.balanceMinor)
        job.cancel()
    }

    private fun txn(
        kind: TransactionKind,
        amountMinor: Long,
        merchant: String = "M",
        category: TransactionCategory = TransactionCategory.UNCATEGORISED,
        account: AccountTag = AccountTag.CASH,
    ) = Transaction(
        id = UUID.randomUUID(),
        kind = kind,
        amountMinor = amountMinor,
        currency = "BDT",
        merchant = merchant,
        note = null,
        occurredAt = Instant.parse("2026-10-21T11:00:00Z"),
        category = category,
        accountTag = account,
    )
}

private class FakeTransactionRepository : TransactionRepository {
    private val store = MutableStateFlow<List<Transaction>>(emptyList())

    fun emit(rows: List<Transaction>) {
        store.value = rows
    }

    override fun observeAll(): Flow<List<Transaction>> = store

    override fun observeBalance(): Flow<Long> =
        // `amountMinor` is already signed — income positive, expense
        // negative — so the balance is a plain sum. Flipping the sign
        // again here (as an earlier draft of this fake did) would
        // double-negate every expense.
        store.map { list -> list.sumOf { it.amountMinor } }

    override fun observeById(id: UUID): Flow<Transaction?> =
        store.map { list -> list.firstOrNull { it.id == id } }

    override suspend fun add(
        kind: TransactionKind,
        amount: java.math.BigDecimal,
        merchant: String,
        note: String?,
        occurredAt: Instant,
        source: com.hisabkora.app.domain.model.TransactionSource,
        category: TransactionCategory?,
        accountTag: AccountTag,
        txnId: String?,
        feeMinor: Long,
        reportedBalanceMinor: Long?,
        needsReview: Boolean,
        receiptPath: String?,
    ): Result<Transaction> = Result.failure(SyncError.Unknown())

    override suspend fun update(
        id: UUID,
        kind: TransactionKind,
        amount: java.math.BigDecimal,
        merchant: String,
        note: String?,
        occurredAt: Instant,
        category: TransactionCategory,
        accountTag: AccountTag,
        needsReview: Boolean,
        receiptPath: String?,
        updatedAt: Instant,
    ): Result<Transaction> = Result.failure(SyncError.Unknown())

    override suspend fun attachReceiptAndMerge(
        targetSmsTransactionId: UUID,
        receiptPath: String?,
        merchantOverride: String?,
        categoryOverride: TransactionCategory?,
        noteAddition: String?,
        duplicateTransactionIdToRemove: UUID?,
        updatedAt: Instant,
    ): Result<Transaction> = Result.failure(SyncError.Unknown())

    override suspend fun delete(id: UUID): Result<Unit> = Result.success(Unit)

    override suspend fun getById(id: UUID): Transaction? = store.value.firstOrNull { it.id == id }

    override suspend fun findByTxnId(txnId: String): Transaction? =
        store.value.firstOrNull { it.txnId == txnId }
}

private class FakeSyncRepository : SyncRepository {
    val authState = MutableStateFlow<AuthState>(AuthState.SignedOut)
    val syncState = MutableStateFlow(SyncState())

    override suspend fun register(email: String, password: String, displayName: String?): Result<Unit> =
        Result.failure(SyncError.Unknown())

    override suspend fun login(email: String, password: String): Result<Unit> =
        Result.failure(SyncError.Unknown())

    override suspend fun signOut(): Result<Unit> {
        authState.value = AuthState.SignedOut
        return Result.success(Unit)
    }

    override fun observeAuthState(): Flow<AuthState> = authState

    override fun observeSyncState(): Flow<SyncState> = syncState
}
