package com.hisabkora.app.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.hisabkora.app.data.db.HisabKoraDatabase
import com.hisabkora.app.data.db.SyncStateEntity
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.model.TransactionSource
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/**
 * Tests the Slice 3 write-side effect: every successful [add] and every
 * [delete] must also write a matching `sync_state` row at status PENDING,
 * atomically with the row itself. The SyncWorker owns the *push*, but the
 * repository owns the *intent* — and if the intent is missing, the row
 * never reaches the server.
 *
 * Read-side flows are unchanged and stay covered by RoomTransactionRepositoryTest.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class RoomSyncSideEffectsTest {

    private lateinit var db: HisabKoraDatabase
    private lateinit var repo: RoomTransactionRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, HisabKoraDatabase::class.java)
            .allowMainThreadQueries()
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
    fun `add writes a sync_state row at status PENDING`() = runTest {
        val result = repo.add(
            kind = TransactionKind.EXPENSE,
            amount = BigDecimal("100.00"),
            merchant = "Lunch",
            note = null,
            occurredAt = Instant.parse("2026-10-21T12:00:00Z"),
            source = TransactionSource.MANUAL,
        )

        val tx = result.getOrThrow()
        val pending = db.syncStateDao().getById(tx.id.toString())
        assertNotNull(pending)
        assertEquals("PENDING", pending!!.status)
        assertNull("first write has no attempt history", pending.lastAttemptAtMillis)
        assertNull("first write has no error", pending.lastError)
    }

    @Test
    fun `the sync marker and the transaction share one id`() = runTest {
        // The invariant the atomic write guarantees: the worker picks rows
        // out of sync_state and looks each one up in transactions by the
        // same id. If the two ever disagreed, the worker would push a
        // marker for a row that isn't there.
        val tx = repo.add(
            kind = TransactionKind.EXPENSE,
            amount = BigDecimal("100.00"),
            merchant = "Lunch",
            note = null,
            occurredAt = Instant.parse("2026-10-21T12:00:00Z"),
            source = TransactionSource.MANUAL,
        ).getOrThrow()

        val marker = db.syncStateDao().getById(tx.id.toString())
        val body = db.transactionDao().getById(tx.id.toString())
        assertNotNull("marker missing for the written transaction", marker)
        assertNotNull("transaction body missing", body)
        assertEquals(marker!!.transactionId, body!!.id)

        // And the worker sees exactly that row as a push target.
        assertEquals(listOf(tx.id.toString()), db.syncStateDao().pushTargets().map { it.transactionId })
    }

    @Test
    fun `a delete leaves the marker and the body consistent`() = runTest {
        val tx = repo.add(
            kind = TransactionKind.EXPENSE,
            amount = BigDecimal("50.00"),
            merchant = "Tea",
            note = null,
            occurredAt = Instant.parse("2026-10-21T12:00:00Z"),
            source = TransactionSource.MANUAL,
        ).getOrThrow()

        repo.delete(tx.id).getOrThrow()

        // The body is gone; the marker stays and is flagged PENDING so the
        // worker pushes a tombstone. If the marker had been dropped with
        // the body, the server would never hear about the delete and the
        // row would come back on the next pull.
        assertNull("transaction body should be deleted", db.transactionDao().getById(tx.id.toString()))
        val marker = db.syncStateDao().getById(tx.id.toString())
        assertNotNull("tombstone marker should survive the delete", marker)
        assertEquals("PENDING", marker!!.status)
        assertEquals(listOf(tx.id.toString()), db.syncStateDao().pushTargets().map { it.transactionId })
    }

    @Test
    fun `delete writes a sync_state row at status PENDING for the tombstone`() = runTest {
        val tx = repo.add(
            kind = TransactionKind.EXPENSE,
            amount = BigDecimal("50.00"),
            merchant = "Tea",
            note = null,
            occurredAt = Instant.parse("2026-10-21T12:00:00Z"),
            source = TransactionSource.MANUAL,
        ).getOrThrow()

        // Pretend the worker tried and failed — mark FAILED.
        db.syncStateDao().upsert(
            SyncStateEntity(
                transactionId = tx.id.toString(),
                status = "FAILED",
                lastAttemptAtMillis = 1_000L,
                lastError = "boom",
            )
        )

        repo.delete(tx.id).getOrThrow()

        // Delete must re-flag the row as PENDING. The worker treats that
        // as "tombstone to push" — the row's `transactions` entry is
        // already gone, but the sync_state row carries the intent.
        val reFlagged = db.syncStateDao().getById(tx.id.toString())
        assertNotNull(reFlagged)
        assertEquals("PENDING", reFlagged!!.status)
        // The previous error trail must NOT linger — re-attempting a
        // tombstone starts fresh.
        assertNull(reFlagged.lastError)
    }

    @Test
    fun `upserting the same sync_state row twice produces a single row, not two`() = runTest {
        val id = UUID.randomUUID().toString()
        db.syncStateDao().upsert(SyncStateEntity(transactionId = id, status = "FAILED"))
        db.syncStateDao().upsert(SyncStateEntity(transactionId = id, status = "PENDING"))

        // Picked up exactly once — not duplicated.
        assertEquals(1, db.syncStateDao().pushTargets().size)
    }

    @Test
    fun `the pushTargets query is empty right after a fresh install`() = runTest {
        val pushTargets = db.syncStateDao().pushTargets()
        assertEquals(0, pushTargets.size)
    }

    @Test
    fun `PENDING and FAILED are pushed next, SYNCED is not`() = runTest {
        val pendingId = UUID.randomUUID().toString()
        // PENDING row
        db.syncStateDao().upsert(SyncStateEntity(transactionId = pendingId, status = "PENDING"))
        // FAILED row
        db.syncStateDao().upsert(
            SyncStateEntity(transactionId = UUID.randomUUID().toString(), status = "FAILED")
        )
        // SYNCED — must NOT be picked up
        db.syncStateDao().upsert(
            SyncStateEntity(transactionId = UUID.randomUUID().toString(), status = "SYNCED")
        )
        // PENDING again with attempt history — also picked up
        val withHistory = UUID.randomUUID().toString()
        db.syncStateDao().upsert(
            SyncStateEntity(
                transactionId = withHistory,
                status = "PENDING",
                lastAttemptAtMillis = 1_700_000_000_000L,
            )
        )

        val targets = db.syncStateDao().pushTargets()

        // Three rows qualify: the two PENDING we wrote plus the FAILED.
        assertEquals(3, targets.size)
        val ids = targets.map { it.transactionId }
        assertEquals(true, ids.contains(pendingId))
        assertEquals(true, ids.contains(withHistory))

        // The order matters — `withHistory` has the only non-NULL
        // attempt timestamp, so it sorts strictly *after* the two
        // never-attempted rows under default ASC + NULLS FIRST.
        // SQLite's tie-break between the two NULLS is arbitrary, so we
        // only pin the boundary that is actually load-bearing.
        assertEquals(withHistory, targets.last().transactionId)
    }
}
