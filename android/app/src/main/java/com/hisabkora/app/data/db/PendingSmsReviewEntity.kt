package com.hisabkora.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pending_sms_reviews")
data class PendingSmsReviewEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "sender")
    val sender: String,

    @ColumnInfo(name = "raw_body")
    val rawBody: String,

    @ColumnInfo(name = "received_at_millis")
    val receivedAtMillis: Long,

    /** "PENDING" | "RESOLVED" | "DISMISSED" */
    @ColumnInfo(name = "status")
    val status: String = "PENDING",
)
