package com.hisabkora.app.presentation.ocr

import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.model.TransactionSource
import com.hisabkora.app.domain.ocr.Confidence
import com.hisabkora.app.domain.ocr.FieldConfidence
import com.hisabkora.app.domain.ocr.ParsedReceipt
import com.hisabkora.app.domain.ocr.ReceiptParser
import com.hisabkora.app.domain.repo.TransactionRepository
import com.hisabkora.app.sync.FakeSyncScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class OcrReviewViewModelTest {

    private lateinit var repo: FakeTransactionRepository
    private lateinit var parser: StubReceiptParser
    private lateinit var scheduler: FakeSyncScheduler
    private lateinit var viewModel: OcrReviewViewModel
    private val testDispatcher: TestDispatcher = StandardTestDispatcher()
    private val fixedInstant = Instant.parse("2026-10-21T12:00:00Z")
    private val fixedClock: Clock = Clock.fixed(fixedInstant, ZoneOffset.UTC)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repo = FakeTransactionRepository()
        parser = StubReceiptParser()
        scheduler = FakeSyncScheduler()
        viewModel = OcrReviewViewModel(repo, parser, fixedClock, scheduler)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun parsed(
        amountMinor: Long? = 39600L,
        merchant: String? = "SHAWARMA HOUSE",
        occurredAt: Instant? = Instant.parse("2026-07-12T00:00:00Z"),
        confidence: FieldConfidence = FieldConfidence(Confidence.HIGH, Confidence.HIGH, Confidence.HIGH),
        rawText: String = "SHAWARMA HOUSE\nGrand Total 396.00",
    ) = ParsedReceipt(
        amountMinor = amountMinor,
        currency = "BDT",
        merchant = merchant,
        occurredAt = occurredAt,
        rawText = rawText,
        kind = TransactionKind.EXPENSE,
        confidence = confidence,
    )

    // ------------------------------------------------------------ prefill

    @Test
    fun `prefill converts minor units to editable text`() = runTest {
        viewModel.prefillFrom(parsed())
        assertEquals("396.00", viewModel.state.value.amountText)
    }

    @Test
    fun `prefill carries confidence through to state`() = runTest {
        val confidence = FieldConfidence(Confidence.LOW, Confidence.HIGH, Confidence.NONE)
        viewModel.prefillFrom(parsed(confidence = confidence))
        assertEquals(confidence, viewModel.state.value.confidence)
    }

    @Test
    fun `prefill leaves unread fields empty rather than placeholder text`() = runTest {
        viewModel.prefillFrom(
            parsed(amountMinor = null, merchant = null, occurredAt = null,
                confidence = FieldConfidence.NOTHING),
        )
        val s = viewModel.state.value
        // Empty, not "0.00" — a placeholder the user forgets to change is worse
        // than a visibly blank field.
        assertEquals("", s.amountText)
        assertEquals("", s.merchant)
        assertNull(s.occurredAtMillis)
    }

    @Test
    fun `prefill does not clobber user edits on recomposition`() = runTest {
        viewModel.prefillFrom(parsed())
        viewModel.onMerchantChange("Corrected name")
        viewModel.prefillFrom(parsed(merchant = "SOMETHING ELSE"))

        assertEquals("Corrected name", viewModel.state.value.merchant)
    }

    @Test
    fun `parseAndPrefill delegates to the parser and seeds the form`() = runTest {
        parser.next = parsed()
        viewModel.parseAndPrefill("SHAWARMA HOUSE\nGrand Total 396.00")

        assertEquals("396.00", viewModel.state.value.amountText)
        assertEquals("SHAWARMA HOUSE", viewModel.state.value.merchant)
        assertEquals("SHAWARMA HOUSE\nGrand Total 396.00", parser.lastRaw)
        assertEquals(fixedInstant, parser.lastHint)
    }

    @Test
    fun `parseAndPrefill is a no-op on blank text`() = runTest {
        viewModel.parseAndPrefill("   ")
        // No stub.next was set; if the parser had been invoked, this would
        // throw — passing the test means the guard fired.
        assertEquals("", viewModel.state.value.amountText)
        assertEquals("", viewModel.state.value.merchant)
    }

    // -------------------------------------------------------- confidence UI

    @Test
    fun `nothing recognised is flagged unreadable so the screen offers a fallback`() = runTest {
        viewModel.prefillFrom(parsed(amountMinor = null, merchant = null,
            occurredAt = null, confidence = FieldConfidence.NOTHING))

        assertTrue(viewModel.state.value.isUnreadable)
        assertEquals(0, viewModel.state.value.recognisedCount)
    }

    @Test
    fun `partial parse is not unreadable so no fallback is forced`() = runTest {
        viewModel.prefillFrom(
            parsed(merchant = null, confidence = FieldConfidence(Confidence.HIGH, Confidence.NONE, Confidence.HIGH)),
        )
        assertFalse(viewModel.state.value.isUnreadable)
        assertEquals(2, viewModel.state.value.recognisedCount)
    }

    @Test
    fun `editing a field suppresses its check badge`() = runTest {
        viewModel.prefillFrom(parsed(confidence = FieldConfidence(Confidence.LOW, Confidence.HIGH, Confidence.HIGH)))
        assertEquals(Confidence.LOW, viewModel.state.value.displayedConfidence(OcrUiState.Field.AMOUNT))

        viewModel.onAmountChange("400.00")

        // The badge is gone, but the parser's own score is untouched — we don't
        // pretend the guess became correct, we just stop warning about it.
        assertEquals(Confidence.HIGH, viewModel.state.value.displayedConfidence(OcrUiState.Field.AMOUNT))
        assertEquals(Confidence.LOW, viewModel.state.value.confidenceFor(OcrUiState.Field.AMOUNT))
    }

    // ---------------------------------------------------------------- save

    @Test
    fun `a successful save asks the scheduler to push the new row`() = runTest(testDispatcher) {
        // The OCR path is the second of the two save hooks; without it
        // a scanned receipt would sit on the device forever.
        viewModel.prefillFrom(parsed())
        viewModel.onSave()
        advanceUntilIdle()

        assertEquals(1, scheduler.enqueueNowCount)
    }

    @Test
    fun `save writes OCR source not MANUAL`() = runTest(testDispatcher) {
        viewModel.prefillFrom(parsed())
        viewModel.onSave()
        advanceUntilIdle()

        assertEquals(TransactionSource.OCR, repo.lastAdd?.source)
        assertTrue(viewModel.events.value is OcrEvent.Saved)
    }

    @Test
    fun `save uses the parsed date rather than now`() = runTest(testDispatcher) {
        viewModel.prefillFrom(parsed(occurredAt = Instant.parse("2026-07-12T00:00:00Z")))
        viewModel.onSave()
        advanceUntilIdle()

        assertEquals(Instant.parse("2026-07-12T00:00:00Z"), repo.lastAdd?.occurredAt)
    }

    @Test
    fun `save falls back to now when no date was parsed`() = runTest(testDispatcher) {
        viewModel.prefillFrom(parsed(occurredAt = null))
        viewModel.onSave()
        advanceUntilIdle()

        assertEquals(fixedInstant, repo.lastAdd?.occurredAt)
    }

    @Test
    fun `an unread receipt still cannot be saved without a valid amount`() = runTest {
        // OCR failing must not loosen validation — this is the guard against a
        // silent zero-amount row reaching the ledger.
        viewModel.prefillFrom(parsed(amountMinor = null, confidence = FieldConfidence.NOTHING))
        viewModel.onSave()

        assertTrue(OcrUiState.Errors.isActive(viewModel.state.value.errors, OcrUiState.Errors.AMOUNT_REQUIRED))
        assertEquals(0, repo.addCallCount)
    }

    @Test
    fun `an unread receipt still requires a merchant`() = runTest {
        viewModel.prefillFrom(
            parsed(amountMinor = 10000L, merchant = null,
                confidence = FieldConfidence(Confidence.HIGH, Confidence.NONE, Confidence.HIGH)),
        )
        viewModel.onMerchantChange("")
        viewModel.onSave()

        assertTrue(OcrUiState.Errors.isActive(viewModel.state.value.errors, OcrUiState.Errors.MERCHANT_REQUIRED))
        assertEquals(0, repo.addCallCount)
    }

    @Test
    fun `user corrections replace the parsed guess on save`() = runTest(testDispatcher) {
        viewModel.prefillFrom(parsed())
        viewModel.onAmountChange("450.75")
        viewModel.onMerchantChange("Apu Sweets")
        viewModel.onSave()
        advanceUntilIdle()

        assertEquals(0, BigDecimal("450.75").compareTo(repo.lastAdd?.amount))
        assertEquals("Apu Sweets", repo.lastAdd?.merchant)
    }

    @Test
    fun `repo failure surfaces SAVE_FAILED`() = runTest(testDispatcher) {
        repo.failNext = true
        viewModel.prefillFrom(parsed())
        viewModel.onSave()
        advanceUntilIdle()

        assertTrue(OcrUiState.Errors.isActive(viewModel.state.value.errors, OcrUiState.Errors.SAVE_FAILED))
        assertFalse(viewModel.state.value.isSaving)
    }

    // -------------------------------------------------------------- events

    @Test
    fun `retake emits the retake event`() = runTest {
        viewModel.onRetake()
        assertTrue(viewModel.events.value is OcrEvent.Retake)
    }

    @Test
    fun `enter manually carries the current state as a seed`() = runTest {
        viewModel.prefillFrom(parsed())
        viewModel.onEnterManually()

        val event = viewModel.events.value
        assertTrue(event is OcrEvent.EnterManually)
        // Whatever was readable should follow the user to the manual form so
        // they do not retype what the parser already got right.
        assertEquals("396.00", (event as OcrEvent.EnterManually).seed.amountText)
        assertEquals("SHAWARMA HOUSE", event.seed.merchant)
    }

    @Test
    fun `raw text toggle flips the expander`() = runTest {
        viewModel.prefillFrom(parsed())
        assertFalse(viewModel.state.value.showRawText)
        viewModel.toggleRawText()
        assertTrue(viewModel.state.value.showRawText)
    }
}

/** In-memory fake; mirrors the one used by EntryViewModelTest. */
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
    ): Result<Transaction> = Result.failure(UnsupportedOperationException())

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

/**
 * Stub parser whose next() result is set by tests that exercise the
 * [parseAndPrefill] path. Tests that use [prefillFrom] directly bypass
 * it.
 */
private class StubReceiptParser : ReceiptParser {
    var next: ParsedReceipt? = null
    var lastRaw: String? = null
        private set
    var lastHint: Instant? = null
        private set

    override fun parse(rawText: String, occurredAtHint: Instant): ParsedReceipt {
        lastRaw = rawText
        lastHint = occurredAtHint
        return next ?: error("StubReceiptParser.next was not configured for this call")
    }
}