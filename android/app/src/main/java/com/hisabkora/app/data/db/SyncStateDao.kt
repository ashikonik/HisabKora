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
     * Rows the worker is about to push. `IN_FLIGHT` rows are explicitly
     * excluded so a worker crash between marking IN_FLIGHT and clearing
     * it doesn't leave a stuck row — on the next tick the row re-appears
     * in this query and tries again.
     */
    @Query(
        "SELECT * FROM sync_state WHERE status IN ('PENDING', 'FAILED') " +
            "ORDER BY last_attempt_at_millis ASC"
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
