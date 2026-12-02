package com.hisabkora.app.data.mapper

import com.hisabkora.app.data.api.dto.SyncChange
import com.hisabkora.app.data.api.dto.TransactionDto
import com.hisabkora.app.data.db.TransactionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * The wire format is owned by the backend, and drifts in it would silently
 * corrupt the device-side ledger. The mapper handles three conversions on
 * every round-trip:
 *
 *   1. `occurredAt` / `updatedAt` — ISO 8601 strings on the wire, epoch
 *      millis in Room. A one-second drift here would land transactions in
 *      the wrong calendar bucket on the chart.
 *
 *   2. `amountMinor` — signed long on both the wire and in Room. A sign
 *      flip here would misclassify an expense as income and double-count
 *      on the SUM().
 *
 *   3. `kind` — `"INCOME"` / `"EXPENSE"` enum text on both sides, but the
 *      wire representation is locked to those two values; an unknown value
 *      from the server degrades rather than crashing.
 */
class TransactionMappersWireTest {

    private val fixed = Instant.parse("2026-10-21T12:00:00Z")

    @Test
    fun `toWire on a push preserves provenance, category, accountTag, signed amount, and updatedAt`() {
        val entity = TransactionEntity(
            id = "9c1b6d4a-3c0f-4d8e-9a72-1e7ab4f0d2aa",
            kind = "EXPENSE",
            amountMinor = -39600L,
            currency = "BDT",
            merchant = "SHAWARMA HOUSE",
            note = "lunch",
            occurredAtMillis = Instant.parse("2026-07-12T00:00:00Z").toEpochMilli(),
            source = "OCR",
            category = "FOOD",
            accountTag = "BKASH",
            updatedAtMillis = fixed.toEpochMilli(),
        )
        val delta = TransactionDelta(entity, TransactionDelta.DeltaKind.Push)

        val wire = delta.toWire(fixed)

        assertTrue("a push must be an Upsert", wire is SyncChange.Upsert)
        val upsert = wire as SyncChange.Upsert
        assertEquals(entity.id, upsert.id)
        assertEquals("EXPENSE", upsert.kind)
        assertEquals(-39600L, upsert.amountMinor)
        assertEquals("BDT", upsert.currency)
        assertEquals("SHAWARMA HOUSE", upsert.merchant)
        assertEquals("FOOD", upsert.category)
        assertEquals("BKASH", upsert.accountTag)
        assertEquals("OCR", upsert.source)
        assertEquals("lunch", upsert.note)
        assertEquals("2026-07-12T00:00:00Z", upsert.occurredAt)
        assertEquals("2026-10-21T12:00:00Z", upsert.updatedAt)
    }

    @Test
    fun `toWire on a tombstone delta still produces an upsert body`() {
        val entity = TransactionEntity(
            id = "9c1b6d4a-3c0f-4d8e-9a72-1e7ab4f0d2aa",
            kind = "INCOME",
            amountMinor = 5000L,
            currency = "BDT",
            merchant = "REFUND",
            note = null,
            occurredAtMillis = 1_700_000_000_000L,
        )
        val delta = TransactionDelta(entity, TransactionDelta.DeltaKind.Tombstone)

        val wire = delta.toWire(fixed)

        // The mapper only knows how to build a body. The tombstone
        // *shape* is chosen by the repository, which has the row's
        // absence to go on: if the local transaction is gone there is
        // nothing to describe, so it sends `{id, deleted: true}`.
        assertTrue(wire is SyncChange.Upsert)
        assertEquals(5000L, (wire as SyncChange.Upsert).amountMinor)
    }

    @Test
    fun `toEntityOrNull converts a non-deleted wire row with the correct sign`() {
        val wire = TransactionDto(
            id = "9c1b6d4a-3c0f-4d8e-9a72-1e7ab4f0d2aa",
            kind = "INCOME",
            amountMinor = 12300L,
            currency = "BDT",
            merchant = "SALARY",
            note = "oct",
            occurredAt = "2026-10-01T00:00:00Z",
            updatedAt = "2026-10-21T12:00:00Z",
            deleted = false,
        )

        val entity = wire.toEntityOrNull()

        assertNotNull(entity)
        entity!!
        assertEquals(12300L, entity.amountMinor)
        assertEquals("INCOME", entity.kind)
        assertEquals("SALARY", entity.merchant)
        assertEquals("oct", entity.note)
        assertEquals(Instant.parse("2026-10-01T00:00:00Z").toEpochMilli(), entity.occurredAtMillis)
        // Pulled rows always default to MANUAL — see kdoc.
        assertEquals("MANUAL", entity.source)
    }

    @Test
    fun `toEntityOrNull normalizes a positive legacy expense payload to negative`() {
        val wire = TransactionDto(
            id = "9c1b6d4a-3c0f-4d8e-9a72-1e7ab4f0d2aa",
            kind = "EXPENSE",
            amountMinor = 39600L,
            currency = "BDT",
            merchant = "SHAWARMA HOUSE",
            note = null,
            occurredAt = "2026-07-12T00:00:00Z",
            updatedAt = "2026-10-21T12:00:00Z",
            deleted = false,
        )

        val entity = wire.toEntityOrNull()!!

        // The wire is signed; this payload is the legacy absolute shape.
        // Normalizing on pull keeps old server data from flipping an
        // expense into income on the device.
        assertEquals(-39600L, entity.amountMinor)
        assertEquals("EXPENSE", entity.kind)
    }

    @Test
    fun `toEntityOrNull returns null for a tombstone wire row`() {
        val wire = TransactionDto(
            id = "9c1b6d4a-3c0f-4d8e-9a72-1e7ab4f0d2aa",
            kind = "EXPENSE",
            amountMinor = 39600L,
            currency = "BDT",
            merchant = "SHAWARMA HOUSE",
            note = null,
            occurredAt = "2026-07-12T00:00:00Z",
            updatedAt = "2026-10-21T12:00:00Z",
            deleted = true,
        )

        // The mapper's job is to flag the tombstone; the worker is
        // responsible for applying the local delete. A null from this
        // function is how the worker knows which it is.
        assertNull(wire.toEntityOrNull())
    }

    @Test
    fun `toEntityOrNull degrades an unknown kind to EXPENSE rather than crashing`() {
        // The backend schema pins kind to INCOME/EXPENSE, but a future
        // server-side schema bump could send a new value. The mapper
        // must not throw — the row still appears, just without the
        // expected sign.
        val wire = TransactionDto(
            id = "9c1b6d4a-3c0f-4d8e-9a72-1e7ab4f0d2aa",
            kind = "TRANSFER",            // unknown
            amountMinor = 1000L,
            currency = "BDT",
            merchant = "INTERNAL",
            note = null,
            occurredAt = "2026-07-12T00:00:00Z",
            updatedAt = "2026-10-21T12:00:00Z",
            deleted = false,
        )

        val entity = wire.toEntityOrNull()!!

        assertEquals("EXPENSE", entity.kind)
        // Defensive default signs as negative (EXPENSE).
        assertEquals(-1000L, entity.amountMinor)
    }

    @Test
    fun `round-trip preserves the data the wire is expected to carry`() {
        // What we don't carry on the wire must not "round-trip" — `source`
        // is the obvious example. The amount sign must survive; the
        // timestamp drift between server-issued and locally-parsed must
        // be zero.
        val entity = TransactionEntity(
            id = "9c1b6d4a-3c0f-4d8e-9a72-1e7ab4f0d2aa",
            kind = "EXPENSE",
            amountMinor = -12500L,
            currency = "BDT",
            merchant = "GROCERIES",
            note = "eggs, milk",
            occurredAtMillis = Instant.parse("2026-09-30T18:30:00Z").toEpochMilli(),
            source = "MANUAL",
        )
        val push = TransactionDelta(entity, TransactionDelta.DeltaKind.Push).toWire(fixed)
        val upsert = push as SyncChange.Upsert
        val pullWire = TransactionDto(
            id = upsert.id,
            kind = upsert.kind,
            amountMinor = upsert.amountMinor,
            currency = upsert.currency,
            merchant = upsert.merchant,
            note = upsert.note,
            occurredAt = upsert.occurredAt,
            updatedAt = fixed.toString(),
            deleted = false,
        )
        val pull = pullWire.toEntityOrNull()!!

        assertEquals("GROCERIES", pull.merchant)
        assertEquals("eggs, milk", pull.note)
        assertEquals("EXPENSE", pull.kind)
        assertEquals(-12500L, pull.amountMinor)
        assertEquals(entity.occurredAtMillis, pull.occurredAtMillis)
    }

    @Test
    fun `an upsert and a tombstone are different types on the wire`() {
        // The two shapes the server accepts. `Upsert` carries a body;
        // `Tombstone` carries only the id and the `deleted` flag. They
        // are separate types precisely so that a caller cannot forget
        // `amountMinor` and push a valid-looking ৳0.00 expense, or
        // forget `merchant` and push a row reading "DELETED".
        val entity = TransactionEntity(
            id = "9c1b6d4a-3c0f-4d8e-9a72-1e7ab4f0d2aa",
            kind = "EXPENSE",
            amountMinor = -1L,
            currency = "BDT",
            merchant = "M",
            note = null,
            occurredAtMillis = 0L,
        )
        val push = TransactionDelta(entity, TransactionDelta.DeltaKind.Push).toWire(fixed)
        val tombstone = SyncChange.Tombstone(id = "tx-not-an-id", updatedAt = fixed.toString())

        assertTrue("a push must be an Upsert", push is SyncChange.Upsert)
        assertEquals("tx-not-an-id", (tombstone as SyncChange.Tombstone).id)
    }
}
