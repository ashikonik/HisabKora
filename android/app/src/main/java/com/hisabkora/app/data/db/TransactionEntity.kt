package com.hisabkora.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["txn_id"], unique = true),
    ],
)
data class TransactionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "kind")
    val kind: String,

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

    @ColumnInfo(name = "source", defaultValue = "MANUAL")
    val source: String = "MANUAL",

    @ColumnInfo(name = "category", defaultValue = "UNCATEGORISED")
    val category: String = "UNCATEGORISED",

    @ColumnInfo(name = "account_tag", defaultValue = "CASH")
    val accountTag: String = "CASH",

    @ColumnInfo(name = "txn_id")
    val txnId: String? = null,

    @ColumnInfo(name = "fee_minor", defaultValue = "0")
    val feeMinor: Long = 0L,

    @ColumnInfo(name = "reported_balance_minor")
    val reportedBalanceMinor: Long? = null,

    @ColumnInfo(name = "needs_review", defaultValue = "0")
    val needsReview: Boolean = false,

    @ColumnInfo(name = "receipt_path")
    val receiptPath: String? = null,

    @ColumnInfo(name = "updated_at_millis", defaultValue = "0")
    val updatedAtMillis: Long = occurredAtMillis,
)
