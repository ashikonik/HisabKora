package com.hisabkora.app.domain.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The read model used by the dashboard's sync chip. The chip's predicate
 * for "show the green checkmark" is `isUpToDate`; everything else is just
 * numbers it surfaces to the user. Get this wrong and the chip either
 * shows green while rows are still pending, or stays red forever after
 * the user clears the backlog.
 */
class SyncStateTest {

    @Test
    fun `default state is offline with no anchor and not up to date`() {
        val s = SyncState()

        assertEquals(0, s.pending)
        assertEquals(0, s.failed)
        assertEquals(Connectivity.OFFLINE, s.connectivity)
        assertNull(s.lastSyncedAtMillis)
        assertFalse(
            "an offline device can never report as up to date — the chip would lie",
            s.isUpToDate,
        )
    }

    @Test
    fun `online with nothing pending and nothing failed is up to date`() {
        val s = SyncState(connectivity = Connectivity.ONLINE)

        assertTrue(s.isUpToDate)
    }

    @Test
    fun `a single pending row disqualifies the chip from being up to date`() {
        val s = SyncState(connectivity = Connectivity.ONLINE, pending = 1)

        assertFalse(s.isUpToDate)
    }

    @Test
    fun `a previously-failed row that is still pending disqualifies too`() {
        val s = SyncState(connectivity = Connectivity.ONLINE, failed = 1)

        assertFalse(s.isUpToDate)
    }

    @Test
    fun `the anchor timestamp is independent of the up-to-date flag`() {
        // `lastSyncedAtMillis` is metadata, not a precondition for green.
        // The chip should be able to render even before the worker has
        // recorded a successful round-trip — we just won't have a clock
        // to show beside the checkmark.
        val withAnchor = SyncState(
            connectivity = Connectivity.ONLINE,
            lastSyncedAtMillis = 1_000L,
        )
        assertTrue(withAnchor.isUpToDate)

        val withoutAnchor = SyncState(connectivity = Connectivity.ONLINE)
        assertTrue(withoutAnchor.isUpToDate)
    }

    @Test
    fun `enum entries match the documented loop in order`() {
        // The per-row status loop is documented in SyncStatus.kt:
        //   PENDING → IN_FLIGHT → SYNCED
        //             ↓
        //           FAILED
        //
        // Reordering the entries would silently break any code that
        // persists the enum *name* into Room — the ordinal would
        // shift and old rows would be read as a different state.
        // Pin the order so a rename has to be deliberate.
        assertEquals(listOf("PENDING", "IN_FLIGHT", "FAILED", "SYNCED"), SyncStatus.entries.map { it.name })
    }
}
