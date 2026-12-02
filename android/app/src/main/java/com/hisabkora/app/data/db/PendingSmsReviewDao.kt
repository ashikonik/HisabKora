package com.hisabkora.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingSmsReviewDao {

    @Query("SELECT * FROM pending_sms_reviews WHERE status = 'PENDING' ORDER BY received_at_millis DESC")
    fun observePending(): Flow<List<PendingSmsReviewEntity>>

    @Query("SELECT * FROM pending_sms_reviews WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PendingSmsReviewEntity?

    @Query("SELECT COUNT(*) FROM pending_sms_reviews WHERE status = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(entity: PendingSmsReviewEntity): Long

    @Query("UPDATE pending_sms_reviews SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: String)
}
