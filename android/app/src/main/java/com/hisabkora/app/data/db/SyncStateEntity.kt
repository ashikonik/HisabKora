package com.hisabkora.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Per-row sync state. One row per `transactions` row, keyed by the same
 * device UUID.
 *
 * Carried in a separate table rather than as columns on `transactions`
 * so a row can transition through PENDING → IN_FLIGHT → SYNCED without
 * rewriting the transaction body. Rewriting the transaction on every
 * status flip would invalidate Room's change-detection and force a
 * full re-emission on the dashboard's Flow.
 *
 * Index on `status` so the worker's pending-fanout query
 * (`WHERE status IN ('PENDING','FAILED')`) is cheap on a ledger with
 * thousands of rows.
 *
 * `lastError` and `lastAttemptAtMillis` are advisory: they back the
 * failed/pending count on the dashboard chip. The actual retry happens
 * on the next sync tick; we do not store a back-off timer here because
 * WorkManager's own retry policy governs the cadence.
 */
@Entity(
    tableName = "sync_state",
    indices = [androidx.room.Index("status")],
)
data class SyncStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "transaction_id")
    val transactionId: String,

    /**
     * Stored as the ordinal *name* (`"PENDING"`, `"IN_FLIGHT"`,
     * `"FAILED"`, `"SYNCED"`) — never the ordinal number. A future
     * enum reorder would silently flip the meaning of stored rows
     * otherwise; the enum-ordering test in `domain/sync/SyncStateTest`
     * makes that mistake loud.
     */
    @ColumnInfo(name = "status")
    val status: String,

    @ColumnInfo(name = "last_attempt_at_millis")
    val lastAttemptAtMillis: Long? = null,

    @ColumnInfo(name = "last_error")
    val lastError: String? = null,
)
