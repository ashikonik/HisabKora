package com.hisabkora.app.domain.model

import java.time.Instant
import java.util.UUID

/**
 * A single money event. Pure Kotlin — no Android or framework types —
 * so it can flow from Room to ViewModel to Compose without adapters.
 *
 * Slice 1 carries just enough to prove the manual-entry loop:
 * the amount, kind, merchant/source label, an optional note, and a
 * device-generated UUID + epoch-millis timestamp.
 *
 * Slice 2 adds: source (MANUAL | OCR). Slice 4 adds: SMS.
 *
 * Sync state (Slice 3) is intentionally NOT a field on this row — it lives
 * in a separate `sync_state` table so we can change one row's status
 * without re-writing the entity. Account / group / split shapes are not
 * in the shipped backend API and are deliberately omitted here.
 */
data class Transaction(
    val id: UUID,
    val kind: TransactionKind,
    val amountMinor: Long,        // smallest currency unit; BDT uses paisa = 1/100 taka
    val currency: String,         // ISO 4217 — always "BDT" for Slice 1
    val merchant: String,
    val note: String?,
    val occurredAt: Instant,
    /** How this row entered the ledger. Slice 2 introduces the distinction. */
    val source: TransactionSource = TransactionSource.MANUAL,
)

/**
 * Provenance of a transaction — which capture path produced it.
 *
 * Slice 2 introduces this so OCR-scanned receipts are distinguishable from
 * hand-typed ones without re-deriving anything at read time. Slice 4 adds
 * [SMS] for the sideload-only SMS-capture flavour.
 */
enum class TransactionSource {
    MANUAL,
    OCR,
}