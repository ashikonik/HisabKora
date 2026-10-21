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
 * The id is a client-generated UUID. Slice 3 keeps that as the primary
 * key — there is no separate serverId column because the backend already
 * uses the client UUID as PK on `transactions.user_id, transactions.id`.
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

    /**
     * Provenance — "MANUAL" | "OCR". Added in schema v2.
     *
     * Defaults to MANUAL so that any caller constructing an entity (including
     * tests written before Slice 2) keeps working, and so the v1→v2 migration's
     * ALTER TABLE default matches the Kotlin default exactly.
     */
    @ColumnInfo(name = "source", defaultValue = "MANUAL")
    val source: String = "MANUAL",
)