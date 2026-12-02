package com.hisabkora.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Data-access for [SyncStateEntity]. The worker's hot path is
 * [observePushTargets] — every status transition pushes a fresh list
 * to the Flow, which feeds the chip's pending count.
 */
@Dao
interface SyncStateDao {

    /**
     * Insert or replace. The repository calls this after every successful
     * write to `transactions` to mark the row as PENDING; the worker
     * calls it again after a successful push to mark it as SYNCED.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SyncStateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<SyncStateEntity>)

    @Query("DELETE FROM sync_state WHERE transaction_id = :id")
    suspend fun deleteById(id: String)

    /**
     * Drops every pending marker.
     *
     * Used on sign-out: the backlog belongs to the account that created
     * it, so leaving it in place would push one user's transactions
     * under the next user's token. The transactions themselves stay in
     * the local ledger — only the markers that say "this needs pushing"
     * go away.
     */
    @Query("DELETE FROM sync_state")
    suspend fun deleteAll()

    @Query("DELETE FROM sync_state WHERE transaction_id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    /**
     * Rows the worker is about to push. A row that fails stays `FAILED`
     * and re-appears here on the next tick, so nothing is lost by
     * resolving the worker instead of retrying forever.
     */
    @Query(
        "SELECT * FROM sync_state WHERE status IN ('PENDING', 'FAILED') " +
            "ORDER BY last_attempt_at_millis ASC LIMIT 500"
    )
    suspend fun pushTargets(): List<SyncStateEntity>

    /** Stream used by the dashboard chip. */
    @Query(
        "SELECT status, COUNT(*) AS n FROM sync_state GROUP BY status"
    )
    fun observeStatusCounts(): Flow<List<StatusCount>>

    @Query("SELECT * FROM sync_state WHERE transaction_id = :id LIMIT 1")
    suspend fun getById(id: String): SyncStateEntity?
}

/**
 * Bare projection result. We don't need a full entity for the chip's
 * counter; status + count is enough.
 */
data class StatusCount(
    val status: String,
    val n: Int,
)
