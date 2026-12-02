package com.hisabkora.app.domain.model

import java.time.Instant
import java.util.UUID

/**
 * A single money event. Pure Kotlin — no Android or framework types —
 * so it can flow from Room to ViewModel to Compose without adapters.
 */
data class Transaction(
    val id: UUID,
    val kind: TransactionKind,
    val amountMinor: Long,        // unsigned magnitude in domain; storage/wire use signed minor units
    val currency: String,         // ISO 4217 — "BDT"
    val merchant: String,
    val note: String?,
    val occurredAt: Instant,
    val source: TransactionSource = TransactionSource.MANUAL,
    val category: TransactionCategory = TransactionCategory.UNCATEGORISED,
    val accountTag: AccountTag = AccountTag.CASH,
    val txnId: String? = null,
    val feeMinor: Long = 0L,
    val reportedBalanceMinor: Long? = null,
    val needsReview: Boolean = false,
    val receiptPath: String? = null,
    val updatedAt: Instant = occurredAt,
)

enum class TransactionSource {
    MANUAL,
    OCR,
    SMS,
}

enum class TransactionCategory(val label: String) {
    FOOD("Food"),
    TRANSPORT("Transport"),
    UTILITIES("Utilities"),
    SHOPPING("Shopping"),
    MOBILE_RECHARGE("Mobile Recharge"),
    HEALTH("Health"),
    EDUCATION("Education"),
    SALARY("Salary"),
    RECEIVED_MONEY("Received Money"),
    UNCATEGORISED("Uncategorised"),
    OTHER("Other"),
}

enum class AccountTag(val label: String) {
    CASH("Pocket Cash"),
    BKASH("bKash"),
    NAGAD("Nagad"),
    ROCKET("Rocket"),
    UPAY("Upay"),
    BANK("Bank Card"),
    OTHER("Other"),
}
