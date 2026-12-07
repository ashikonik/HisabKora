package com.hisabkora.app.data.api.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Mirrors the Fastify Zod schemas in `backend/src/routes/auth.ts`. Email is
 * always lowercased server-side, but we send `email.trim()` in lowercase
 * ourselves to keep the network call idempotent.
 */
@Serializable
data class RegisterRequest(
    val email: String,
    val password: String,
    val displayName: String? = null,
)

/**
 * Login payload. The backend reuses the lowercased-email convention.
 * The 401 response body uses `"error": "invalid_credentials"` — see
 * [com.hisabkora.app.data.repo.RetrofitSyncRepository] for the mapping.
 */
@Serializable
data class LoginRequest(
    val email: String,
    val password: String,
)

/**
 * Token + the user record it was issued to. We carry `email` so the
 * dashboard's "Signed in as …" line doesn't have to ask for it
 * separately.
 */
@Serializable
data class AuthResponse(
    val token: String,
    val user: UserDto,
    val recoveryCode: String? = null,
)

@Serializable
data class ResetPasswordRequest(
    val email: String,
    val recoveryCode: String,
    val newPassword: String,
)

@Serializable
data class ResetPasswordResponse(
    val ok: Boolean,
    val nextRecoveryCode: String? = null,
)

@Serializable
data class ChangePasswordRequest(
    val currentPassword: String,
    val newPassword: String,
)

@Serializable
data class RecoveryCodeResponse(
    val recoveryCode: String,
)

@Serializable
data class OkResponse(
    val ok: Boolean,
)

@Serializable
data class UserDto(
    val id: String,
    val email: String,
)

/**
 * Backend error envelope. Anything outside the happy path comes back
 * shaped like this — `error` is a machine-readable code
 * (`"invalid_credentials"`, `"email_taken"`, etc.), `issues` is
 * optional and only present on Zod validation failures.
 *
 * `SerialName` maps the wire key `error` to `errorCode` in Kotlin
 * so we don't shadow the `error` property name on the sealed
 * `SyncError` we eventually map onto.
 */
@Serializable
data class ErrorEnvelope(
    @SerialName("error") val errorCode: String,
    val issues: List<JsonElement>? = null,
) {
    fun formattedIssues(): List<String> = issues.orEmpty().mapNotNull { el ->
        when (el) {
            is JsonPrimitive -> el.contentOrNull
            else -> runCatching {
                el.jsonObject["message"]?.let { msg -> (msg as? JsonPrimitive)?.contentOrNull }
            }.getOrNull() ?: el.toString()
        }
    }
}
