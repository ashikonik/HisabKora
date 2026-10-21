package com.hisabkora.app.data.mapper

import com.hisabkora.app.data.api.dto.ChangeDto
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
 *   2. `amountMinor` — absolute value + `kind` on the wire, signed long
 *      in Room. A sign flip here would misclassify an expense as income
 *      and double-count on the SUM().
 *
 *   3. `kind` — `"INCOME"` / `"EXPENSE"` enum text on both sides, but the
 *      wire representation is locked to those two values; an unknown value
 *      from the server degrades rather than crashing.
 */
class TransactionMappersWireTest {

    private val fixed = Instant.parse("2026-10-21T12:00:00Z")

    @Test
    fun `toWire on a push drops source, takes absolute amount, stamps updatedAt`() {
        val entity = TransactionEntity(
            id = "9c1b6d4a-3c0f-4d8e-9a72-1e7ab4f0d2aa",
            kind = "EXPENSE",
            amountMinor = -39600L,           // 396.00 taka expense
            currency = "BDT",
            merchant = "SHAWARMA HOUSE",
            note = "lunch",
            occurredAtMillis = Instant.parse("2026-07-12T00:00:00Z").toEpochMilli(),
            source = "OCR",                  // local-only — must NOT round-trip
        )
        val delta = TransactionDelta(entity, TransactionDelta.DeltaKind.Push)

        val wire = delta.toWire(fixed)

        assertEquals(entity.id, wire.id)
        assertEquals("EXPENSE", wire.kind)
        assertEquals(39600L, wire.amountMinor)
        assertEquals("BDT", wire.currency)
        assertEquals("SHAWARMA HOUSE", wire.merchant)
        assertEquals("lunch", wire.note)
        assertEquals("2026-07-12T00:00:00Z", wire.occurredAt)
        assertEquals("2026-10-21T12:00:00Z", wire.updatedAt)
        // `source` is not on the wire at all.
        assertFalse("push wire must omit source — backend drops it", wire.toString().contains("source"))
        assertNull("push is not a tombstone", wire.deleted)
    }

    @Test
    fun `toWire on a tombstone carries the deleted flag`() {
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

        // The server uses the *id* to identify the row; the rest of the
        // body is best-effort. We still produce a faithful body so a
        // server-side audit log can show what the device claimed.
        assertEquals(true, wire.deleted)
        assertEquals(5000L, wire.amountMinor)
    }

    @Test
    fun `toEntityOrNull converts a non-deleted wire row with the correct sign`() {
        val wire = ChangeDto(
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
    fun `toEntityOrNull flips the sign for an EXPENSE on the wire`() {
        val wire = ChangeDto(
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

        // The wire carries absolute amounts; the local entity is signed.
        // The SUM() in the dashboard depends on this sign — a flip would
        // move 396 taka from expenses into income on every pull.
        assertEquals(-39600L, entity.amountMinor)
        assertEquals("EXPENSE", entity.kind)
    }

    @Test
    fun `toEntityOrNull returns null for a tombstone wire row`() {
        val wire = ChangeDto(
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
        val wire = ChangeDto(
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
        assertNotNull(push.toEntityOrNull())

        // Pull side: server returns the same row with `MANUAL` re-stamped
        // (the server has its own source column but doesn't tell us).
        val pull = push.copy(updatedAt = fixed.toString()).toEntityOrNull()!!

        assertEquals("GROCERIES", pull.merchant)
        assertEquals("eggs, milk", pull.note)
        assertEquals("EXPENSE", pull.kind)
        assertEquals(-12500L, pull.amountMinor)
        assertEquals(entity.occurredAtMillis, pull.occurredAtMillis)
    }

    @Test
    fun `DeltaKind Push and Tombstone produce distinct wire shapes`() {
        // Both kinds must produce a DTO the server can apply. The
        // only difference on the wire is the `deleted` flag — the
        // server's `onConflictDoUpdate` accepts the row either way
        // and uses the deleted flag to switch to a soft-delete
        // branch.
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
        val tombstone = TransactionDelta(entity, TransactionDelta.DeltaKind.Tombstone).toWire(fixed)

        assertTrue("Push wire must NOT be marked deleted", push.deleted != true)
        assertEquals(true, tombstone.deleted)
    }
}
