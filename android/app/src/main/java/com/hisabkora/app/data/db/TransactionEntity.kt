package com.hisabkora.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room row for a transaction.
 *
 * Money is stored as a signed integer count of the currency's smallest unit
 * (paisa for BDT) rather than a floating-point or Double. Signed so that
 * income (+) and expense (−) sum directly into a balance with no
 * CASE/IF in SQL — the SUM() is the balance.
 *
 * The id is a client-generated UUID (Slice 3 adds a separate serverId
 * column so sync can reconcile without trusting either side's autoincrement).
 */
@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "kind")
    val kind: String,          // "INCOME" | "EXPENSE" — stored as text, parsed via enum

    /** Signed minor units: positive for INCOME, negative for EXPENSE. */
    @ColumnInfo(name = "amount_minor")
    val amountMinor: Long,

    @ColumnInfo(name = "currency")
    val currency: String,

    @ColumnInfo(name = "merchant")
    val merchant: String,

    @ColumnInfo(name = "note")
    val note: String?,

    @ColumnInfo(name = "occurred_at_millis")
    val occurredAtMillis: Long,
)