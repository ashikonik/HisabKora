package com.hisabkora.app.domain.model

import java.time.Instant
import java.util.UUID

/**
 * A single money event. Pure Kotlin — no Android or framework types —
 * so it can flow from Room to ViewModel to Compose without adapters.
 *
 * Slice 1 carries just enough to prove the manual-entry loop:
 * the amount, kind, merchant/source label, an optional note, and a
 * server-side UUID + epoch-millis timestamp.
 *
 * Slice 3 adds: accountId, syncStatus, serverId, source (MANUAL | OCR | SMS).
 * Slice 5 adds: groupId, paidById, splits.
 */
data class Transaction(
    val id: UUID,
    val kind: TransactionKind,
    val amountMinor: Long,        // smallest currency unit; BDT uses paisa = 1/100 taka
    val currency: String,         // ISO 4217 — always "BDT" for Slice 1
    val merchant: String,
    val note: String?,
    val occurredAt: Instant,
)