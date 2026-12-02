package com.hisabkora.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Data-access for transactions. All methods are suspend or return Flow so
 * Room dispatches them off the main thread — no extra Dispatchers.IO
 * wrapping is needed at the call sites.
 */
@Dao
interface TransactionDao {

    @Query("SELECT * FROM transactions ORDER BY occurred_at_millis DESC, id DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    /** One-shot read for migrations/tests; avoids waiting on invalidation. */
    @Query("SELECT * FROM transactions ORDER BY occurred_at_millis DESC, id DESC")
    suspend fun getAll(): List<TransactionEntity>

    /**
     * Because amount_minor is signed (see TransactionEntity), the balance
     * is a plain SUM — no sign flipping, no CASE expression.
     */
    @Query("SELECT COALESCE(SUM(amount_minor), 0) FROM transactions")
    fun observeBalanceMinor(): Flow<Long>

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TransactionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: String)
}