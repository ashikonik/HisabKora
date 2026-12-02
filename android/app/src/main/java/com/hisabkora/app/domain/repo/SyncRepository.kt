package com.hisabkora.app.domain.repo

import com.hisabkora.app.domain.sync.SyncState
import kotlinx.coroutines.flow.Flow

/**
 * The slice-3 surface that touches the network. The dashboard chip, the
 * auth screen, and the `SyncWorker` all talk to this interface; nothing in
 * the domain or presentation layer imports Retrofit, OkHttp, or Android
 * `Context`.
 *
 * Two streams are exposed:
 *  - [observeAuthState] changes only when the user signs in or out.
 *  - [observeSyncState] changes whenever a row is added, removed, or
 *    its `SyncStatus` transitions, and again on connectivity changes.
 *
 * `AuthRepository` is intentionally not its own type — auth and sync
 * state move together (signing in starts a sync; signing out cancels
 * one) and the dashboard chip needs both at the same place.
 */
interface SyncRepository {

    /**
     * Registers a new account. On success, the JWT is stored and
     * `observeAuthState` transitions to `SignedIn`. On failure,
     * [Result.failure] carries a [SyncError] — surfaces the typed
     * cases the auth UI distinguishes (wrong password, taken email,
     * no network, etc).
     */
    suspend fun register(
        email: String,
        password: String,
        displayName: String? = null,
    ): Result<Unit>

    /** Same as [register] but for a returning user. */
    suspend fun login(email: String, password: String): Result<Unit>

    /**
     * Drops the token and stops the periodic sync worker. Local data
     * is **not** touched — the offline ledger stays usable while signed
     * out, exactly as on day one.
     */
    suspend fun signOut(): Result<Unit>

    /** Stream of the user's sign-in state. Emits on subscribe. */
    fun observeAuthState(): Flow<AuthState>

    /** Stream of the device-wide sync status. Emits on subscribe. */
    fun observeSyncState(): Flow<SyncState>

    fun observeOneTimeRecoveryCode(): Flow<String?> = kotlinx.coroutines.flow.flowOf(null)

    fun dismissOneTimeRecoveryCode() {}

    suspend fun resetPasswordWithRecovery(
        email: String,
        recoveryCode: String,
        newPassword: String,
    ): Result<String?> = Result.failure(SyncError.Unknown())

    suspend fun regenerateRecoveryCode(): Result<String> = Result.failure(SyncError.Unknown())

    suspend fun changePassword(currentPassword: String, newPassword: String): Result<Unit> =
        Result.failure(SyncError.Unknown())
}

/**
 * Whether the device has a token. Keeps the JWT itself out of the
 * presentation layer — that lives in `AuthTokenStore` and never crosses
 * this boundary.
 */
sealed interface AuthState {
    data object SignedOut : AuthState
    data class SignedIn(val userId: String, val email: String) : AuthState
}

/**
 * Typed wire errors so the presentation layer can render a meaningful
 * message instead of "Something went wrong".
 *
 *  - [InvalidCredentials]   → the login form should say "Wrong password".
 *  - [EmailTaken]           → the register form should say "That email
 *                             is in use".
 *  - [InvalidRequest]       → the form has an input the backend rejected;
 *                             the UI can surface the [issues] list.
 *  - [NetworkUnreachable]   → no connectivity; the form should stay
 *                             submittable for the user to retry.
 *  - [ServerError]          → the backend returned 5xx; show "Try again
 *                             later".
 *  - [Unknown]              → anything else.
 *
 * Modelled as a sealed *class* (not interface) so `Result.failure` can
 * carry one as a Throwable. The base class extends [Throwable] but the
 * [rootCause] field is local to each instance — we deliberately do not
 * pass it through to [Throwable.cause] because the rest of the runtime
 * treats our errors as terminal UI signals, not as something to chain
 * further.
 */
sealed class SyncError(rootCause: Throwable? = null) : Throwable() {
    val rootCause: Throwable? = rootCause
    abstract val userMessage: String

    class InvalidCredentials(rootCause: Throwable? = null) : SyncError(rootCause) {
        override val userMessage: String = "Wrong email or password"
    }
    class EmailTaken(rootCause: Throwable? = null) : SyncError(rootCause) {
        override val userMessage: String = "That email is already in use"
    }
    class InvalidRequest(
        val issues: List<String> = emptyList(),
        rootCause: Throwable? = null,
    ) : SyncError(rootCause) {
        override val userMessage: String =
            if (issues.isEmpty()) "Some fields are not valid" else issues.joinToString("; ")
    }
    class NetworkUnreachable(rootCause: Throwable? = null) : SyncError(rootCause) {
        override val userMessage: String = "No network connection"
    }
    class ServerError(
        val httpStatus: Int,
        rootCause: Throwable? = null,
    ) : SyncError(rootCause) {
        override val userMessage: String = "Server error ($httpStatus). Try again later."
    }
    class Unknown(rootCause: Throwable? = null) : SyncError(rootCause) {
        override val userMessage: String = "Something went wrong"
    }
}
