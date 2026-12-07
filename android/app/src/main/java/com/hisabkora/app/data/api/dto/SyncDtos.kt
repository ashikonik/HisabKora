package com.hisabkora.app.data.api.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TransactionDto(
    val id: String,
    val kind: String,        // "INCOME" | "EXPENSE"
    val amountMinor: Long,
    val currency: String,
    val merchant: String,
    val category: String = "UNCATEGORISED",
    val accountTag: String = "CASH",
    val note: String? = null,
    val occurredAt: String,
    val source: String = "MANUAL",
    val txnId: String? = null,
    val feeMinor: Long = 0L,
    val reportedBalanceMinor: Long? = null,
    val needsReview: Boolean = false,
    val updatedAt: String,
    val deleted: Boolean? = null,
)

@Serializable
data class ConflictDto(
    val id: String,
    val reason: String,
)

@Serializable
data class SyncRequest(
    val since: String? = null,
    val sinceId: String? = null,
    val changes: List<SyncChange>,
)

@Serializable
data class SyncResponse(
    val applied: List<String> = emptyList(),
    val conflicts: List<ConflictDto> = emptyList(),
    val transactions: List<TransactionDto> = emptyList(),
    val serverTime: String,
    val serverId: String? = null,
)

@Serializable
data class HealthDto(
    val status: String = "ok",
    @SerialName("ok") val ok: Boolean = true,
)
