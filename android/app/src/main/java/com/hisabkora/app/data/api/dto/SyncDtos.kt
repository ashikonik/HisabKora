package com.hisabkora.app.data.api.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Wire shape for a single transaction change in either the push or pull
 * direction. Mirrors `SyncPushSchema` / `TransactionListSchema` in
 * `backend/src/routes/transactions.ts`.
 *
 * `note` is optional on the wire because the backend treats NULL and
 * missing the same way. `kind` is locked to INCOME / EXPENSE — the
 * local-only `SMS` source value never crosses the wire.
 *
 * `amountMinor` arrives as a `number`, but the backend's column is
 * `bigint`; the server truncates above `Number.MAX_SAFE_INTEGER`. We
 * keep the wire type as `Long` to make the round-trip lossless for the
 * paisa-amounts hisabkora actually carries.
 */
@Serializable
data class TransactionDto(
    val id: String,
    val kind: String,        // "INCOME" | "EXPENSE"
    val amountMinor: Long,
    val currency: String,
    val merchant: String,
    val note: String? = null,
    val occurredAt: String,  // ISO 8601 UTC; receiver parses with Instant.parse
    val updatedAt: String,   // ISO 8601 UTC; present only on pull responses
    val deleted: Boolean? = null,
)

/**
 * A change the device is reporting to the server. Same shape as
 * [TransactionDto]; the only difference is that on push, `updatedAt`
 * is local-intent and the server stamps its own — but the field is
 * still in the DTO because kotlinx-serialization maps to a single
 * schema and not having it means a discriminator.
 *
 * For tombstones: send a row with `deleted=true` and the original id.
 * The server soft-deletes by id; if the row is unknown it is a no-op.
 */
typealias ChangeDto = TransactionDto

@Serializable
data class ConflictDto(
    val id: String,
    val reason: String,
)

/**
 * Request body for `POST /api/v1/transactions/sync`. `since` is the
 * last server-acknowledged `Instant` formatted as ISO 8601, or `null`
 * for the first sync.
 */
@Serializable
data class SyncRequest(
    val since: String? = null,
    val changes: List<ChangeDto>,
)

/**
 * Response body. `applied` and `conflicts` describe the push half;
 * `transactions` is the pull half (rows the device didn't know about).
 * `serverTime` becomes the device's new anchor for the next call.
 */
@Serializable
data class SyncResponse(
    val applied: List<String> = emptyList(),
    val conflicts: List<ConflictDto> = emptyList(),
    val transactions: List<TransactionDto> = emptyList(),
    val serverTime: String,
)

/**
 * `GET /api/v1/health` response. Used at sign-in to distinguish
 * "backend down" from "wrong password" — a connection-level failure
 * means the server is unreachable, while a 401 means the credentials
 * were wrong but the server is alive.
 */
@Serializable
data class HealthDto(
    @SerialName("ok") val ok: Boolean = true,
)
