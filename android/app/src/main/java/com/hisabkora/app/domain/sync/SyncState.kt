package com.hisabkora.app.domain.sync

/**
 * A read model of *whether the device is in sync with the backend*. It is the
 * union of:
 *
 *  - local rows that haven't been pushed yet (`pending`),
 *  - rows whose last push attempt failed (`failed`),
 *  - a coarse connectivity state (`offline`).
 *
 * `Synced` is reported when nothing pending and connectivity is up. It is a
 * derived value — never stored — so it cannot drift from the actual
 * `SyncStateEntity` table.
 *
 * `lastSyncedAtMillis` is the timestamp recorded on the device after the
 * last successful round-trip; the worker uses it as `since` on the next
 * pull so we only fetch deltas.
 */
data class SyncState(
    val pending: Int = 0,
    val failed: Int = 0,
    /**
     * Whether a sync round-trip is running right now.
     *
     * This is not a per-row status — it is the repository's own
     * in-memory knowledge that `performSync` holds the mutex. There is
     * deliberately no `IN_FLIGHT` row status: a row marked in-flight
     * could be stranded there if the process died mid-request, whereas
     * this flag simply resets when the process restarts.
     */
    val inFlight: Boolean = false,
    /**
     * Defaults to OFFLINE because we never *know* we are online until the
     * first successful request has come back — assume the worst, and let
     * the periodic worker and the connectivity-restored receiver lift us
     * to ONLINE on the first success.
     */
    val connectivity: Connectivity = Connectivity.OFFLINE,
    val lastSyncedAtMillis: Long? = null,
) {
    val isUpToDate: Boolean get() = pending == 0 && failed == 0 && connectivity == Connectivity.ONLINE
}

/**
 * Background orientation of the network. Tracked separately from the
 * full Android `NetworkInfo` so presentation can read it without a Context.
 */
enum class Connectivity { ONLINE, OFFLINE }

/**
 * Per-row sync status carried on `sync_state`. Not stored on `transactions`
 * — see `SyncStateEntity`. The states form a tight loop on a write:
 *
 *   PENDING → SYNCED
 *        ↓
 *      FAILED → PENDING (on next attempt)
 *
 * There is deliberately no `IN_FLIGHT` state. An earlier draft described a
 * two-phase protocol (mark in-flight, then push, then clear) that nothing
 * implemented — the marker would have been a row that could be stranded in
 * a half-pushed state if the process died mid-request. The worker's
 * `syncMutex` already serialises pushes, so the extra phase bought
 * nothing but a way to lose a row.
 */
enum class SyncStatus { PENDING, FAILED, SYNCED }
