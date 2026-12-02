package com.hisabkora.app.data.auth

import kotlinx.coroutines.flow.Flow

/**
 * The credential seam the rest of the app programs against.
 *
 * It exists so callers (notably [com.hisabkora.app.data.repo.RetrofitSyncRepository])
 * never depend on the encrypted-storage *mechanism*. Robolectric cannot
 * reliably boot an Android Keystore, so the repository tests need an
 * in-memory stand-in; depending on this interface rather than on
 * [AuthTokenStore] is what makes that possible without making
 * [AuthTokenStore] `open`.
 *
 * Failure semantics are the caller's problem, not ours — an implementation
 * that cannot reach its backing store reports "signed out" (all getters
 * null, writes silently dropped) rather than throwing.
 */
interface AuthTokenRepository {
    fun getToken(): String?
    fun getUserId(): String?
    fun getEmail(): String?

    fun set(token: String, userId: String, email: String)

    fun clear()

    /**
     * Emits the current credentials, and again whenever they change.
     *
     * A live signal, not a one-shot. The sync coordinator has to know
     * when the user signs in so it can start a sync, and when the session
     * ends so it can stop; a flow that emitted once and completed would
     * answer neither.
     *
     * `null` means signed out.
     */
    fun observeCredentials(): Flow<Credentials?>
}

/**
 * The three values that together decide whether the device is signed in.
 *
 * A token without a user id is not a usable session — the backend scopes
 * every query by user id — so they travel together.
 */
data class Credentials(
    val token: String,
    val userId: String,
    val email: String,
)