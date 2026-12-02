package com.hisabkora.app.data.repo

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.hisabkora.app.data.db.HisabKoraDatabase
import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.model.TransactionSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/**
 * Repository tests use an in-memory Room via Robolectric — Room's
 * generated code requires an Android context, which Robolectric supplies
 * without an emulator. This proves the SQL "balance = SUM(amount_minor)"
 * invariant, which is the only thing the data layer actually owns.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class RoomTransactionRepositoryTest {

    private lateinit var db: HisabKoraDatabase
    private lateinit var repo: RoomTransactionRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, HisabKoraDatabase::class.java)
            .allowMainThreadQueries()  // Room tests run on the test thread.
            .build()
        repo = RoomTransactionRepository(
            dao = db.transactionDao(),
            syncStateDao = db.syncStateDao(),
            db = db,
            io = kotlinx.coroutines.Dispatchers.Unconfined,
        )
    }

    @After
    fun tearDown() { db.close() }

    @Test
    fun `balance sums signed amounts so incomes add and expenses subtract`() = runTest {
        repo.add(TransactionKind.INCOME, BigDecimal("250.00"), "Salary", null, Instant.parse("2026-10-01T00:00:00Z")).getOrThrow()
        repo.add(TransactionKind.EXPENSE, BigDecimal("40.75"), "Groceries", null, Instant.parse("2026-10-02T00:00:00Z")).getOrThrow()
        repo.add(TransactionKind.EXPENSE, BigDecimal("9.25"), "Tea", null, Instant.parse("2026-10-03T00:00:00Z")).getOrThrow()

        // 25000 - 4075 - 925 = 20000 minor = ৳200.00
        assertEquals(20_000L, repo.observeBalance().first())
    }

    @Test
    fun `rows are ordered most recent first`() = runTest {
        repo.add(TransactionKind.EXPENSE, BigDecimal("1"), "First", null, Instant.parse("2026-10-01T00:00:00Z")).getOrThrow()
        repo.add(TransactionKind.EXPENSE, BigDecimal("2"), "Second", null, Instant.parse("2026-10-02T00:00:00Z")).getOrThrow()
        repo.add(TransactionKind.EXPENSE, BigDecimal("3"), "Third", null, Instant.parse("2026-10-03T00:00:00Z")).getOrThrow()

        val rows = repo.observeAll().first()
        assertEquals(listOf("Third", "Second", "First"), rows.map { it.merchant })
    }

    @Test
    fun `blank merchant is rejected at the repository boundary`() = runTest {
        val result = repo.add(
            TransactionKind.EXPENSE, BigDecimal("10"), merchant = "   ", note = null,
            occurredAt = Instant.parse("2026-10-01T00:00:00Z"),
        )
        assertTrue(result.isFailure)
    }

    @Test
    fun `zero amount is rejected at the repository boundary`() = runTest {
        val result = repo.add(
            TransactionKind.EXPENSE, BigDecimal("0"), merchant = "X", note = null,
            occurredAt = Instant.parse("2026-10-01T00:00:00Z"),
        )
        assertTrue(result.isFailure)
    }

    @Test
    fun `source defaults to MANUAL when not specified`() = runTest {
        val saved = repo.add(
            TransactionKind.EXPENSE, BigDecimal("10"), merchant = "Tea", note = null,
            occurredAt = Instant.parse("2026-10-01T00:00:00Z"),
        ).getOrThrow()

        assertEquals(TransactionSource.MANUAL, saved.source)
    }

    @Test
    fun `OCR source round-trips through the database`() = runTest {
        val saved = repo.add(
            TransactionKind.EXPENSE, BigDecimal("396"), merchant = "Shawarma House", note = null,
            occurredAt = Instant.parse("2026-07-12T00:00:00Z"),
            source = TransactionSource.OCR,
        ).getOrThrow()

        assertEquals(TransactionSource.OCR, saved.source)

        // And it survives a read back out of Room, not just the returned domain.
        val readBack = repo.getById(saved.id)
        assertEquals(TransactionSource.OCR, readBack?.source)
    }

    @Test
    fun `manual and OCR rows coexist and both remain readable`() = runTest {
        repo.add(
            TransactionKind.EXPENSE, BigDecimal("10"), merchant = "Manual one", note = null,
            occurredAt = Instant.parse("2026-10-01T00:00:00Z"),
        ).getOrThrow()
        repo.add(
            TransactionKind.EXPENSE, BigDecimal("20"), merchant = "Scanned one", note = null,
            occurredAt = Instant.parse("2026-10-02T00:00:00Z"),
            source = TransactionSource.OCR,
        ).getOrThrow()

        val rows = repo.observeAll().first()
        assertEquals(2, rows.size)
        assertEquals(TransactionSource.OCR, rows.first { it.merchant == "Scanned one" }.source)
        assertEquals(TransactionSource.MANUAL, rows.first { it.merchant == "Manual one" }.source)
    }

    @Test
    fun `update edits fields, preserves provenance, and re-flags PENDING`() = runTest {
        val created = repo.add(
            TransactionKind.EXPENSE,
            BigDecimal("50"),
            merchant = "Old Merchant",
            note = null,
            occurredAt = Instant.parse("2026-10-01T00:00:00Z"),
        ).getOrThrow()

        db.syncStateDao().deleteById(created.id.toString())

        val updated = repo.update(
            id = created.id,
            kind = TransactionKind.INCOME,
            amount = BigDecimal("75.50"),
            merchant = "New Merchant",
            note = "updated",
            occurredAt = Instant.parse("2026-10-05T00:00:00Z"),
            category = TransactionCategory.SALARY,
            accountTag = AccountTag.BKASH,
        ).getOrThrow()

        assertEquals(TransactionKind.INCOME, updated.kind)
        assertEquals(7550L, updated.amountMinor)
        assertEquals(TransactionCategory.SALARY, updated.category)
        assertEquals(AccountTag.BKASH, updated.accountTag)
        assertEquals("PENDING", db.syncStateDao().getById(created.id.toString())?.status)
    }

    @Test
    fun `duplicate txnId returns existing row instead of inserting twice`() = runTest {
        val first = repo.add(
            kind = TransactionKind.EXPENSE,
            amount = BigDecimal("120"),
            merchant = "Unimart",
            note = null,
            occurredAt = Instant.parse("2026-10-05T10:00:00Z"),
            source = TransactionSource.SMS,
            accountTag = AccountTag.BKASH,
            txnId = "TXN-999",
        ).getOrThrow()

        val second = repo.add(
            kind = TransactionKind.EXPENSE,
            amount = BigDecimal("120"),
            merchant = "Unimart",
            note = null,
            occurredAt = Instant.parse("2026-10-05T10:00:00Z"),
            source = TransactionSource.SMS,
            accountTag = AccountTag.BKASH,
            txnId = "TXN-999",
        ).getOrThrow()

        assertEquals(first.id, second.id)
        assertEquals(1, repo.observeAll().first().size)
    }

    @Test
    fun `attachReceiptAndMerge attaches receipt photo and removes duplicate entry`() = runTest {
        val sms = repo.add(
            kind = TransactionKind.EXPENSE,
            amount = BigDecimal("396"),
            merchant = "bKash Payment",
            note = null,
            occurredAt = Instant.parse("2026-10-05T10:00:00Z"),
            source = TransactionSource.SMS,
            accountTag = AccountTag.BKASH,
            txnId = "BK-123",
        ).getOrThrow()

        val merged = repo.attachReceiptAndMerge(
            targetSmsTransactionId = sms.id,
            receiptPath = "/data/local/receipt.jpg",
            merchantOverride = "Shawarma House",
            categoryOverride = TransactionCategory.FOOD,
            noteAddition = "Lunch receipt",
        ).getOrThrow()

        assertEquals("Shawarma House", merged.merchant)
        assertEquals(TransactionCategory.FOOD, merged.category)
        assertEquals("/data/local/receipt.jpg", merged.receiptPath)
        assertEquals(1, repo.observeAll().first().size)
    }
}