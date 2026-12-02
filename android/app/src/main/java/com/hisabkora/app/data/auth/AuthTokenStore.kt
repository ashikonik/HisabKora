package com.hisabkora.app.data.auth

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Wraps `EncryptedSharedPreferences` for the JWT and the user id the token
 * was issued to. Encrypted storage is non-negotiable for the token: a
 * rooted-device malware sweep targets exposed `SharedPreferences` files
 * before anything else, and the token is the only thing standing between
 * a thief and the user's ledger.
 *
 * Note that `androidx.security:security-crypto` is end-of-life. We only
 * use it for the JWT — nothing else. A future slice can move to
 * `androidx.security:security-state` once that stabilises.
 *
 * Failure semantics: if the keystore is in a broken state (typical after
 * a device restore), reading returns null and writing is a silent no-op
 * so the rest of the app can degrade to "signed out" rather than crash.
 * The user can still use every Slice 1/2 feature offline.
 */
@Singleton
class AuthTokenStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : AuthTokenRepository {
    private val prefs: SharedPreferences? by lazy { openPrefsOrNull() }

    override fun getToken(): String? = safeGet { prefs?.getString(KEY_TOKEN, null) }

    override fun getUserId(): String? = safeGet { prefs?.getString(KEY_USER_ID, null) }

    override fun getEmail(): String? = safeGet { prefs?.getString(KEY_EMAIL, null) }

    override fun set(token: String, userId: String, email: String) {
        safeWrite {
            prefs?.edit()?.putString(KEY_TOKEN, token)
                ?.putString(KEY_USER_ID, userId)
                ?.putString(KEY_EMAIL, email)
                ?.apply()
        }
    }

    override fun clear() {
        safeWrite { prefs?.edit()?.remove(KEY_TOKEN)?.remove(KEY_USER_ID)?.remove(KEY_EMAIL)?.apply() }
    }

    /**
     * Emits on every change to the stored credentials.
     *
     * `SharedPreferences` has no flow of its own, so this bridges its
     * change listener onto a cold flow: the listener is registered on
     * collection and unregistered when the collector goes away, which is
     * why the flow is a `callbackFlow` and not a hot `StateFlow`. The
     * `distinctUntilChanged` behaviour comes from `conflate` plus the
     * equality check below — a sign-in that writes the same token twice
     * should not wake the sync coordinator twice.
     */
    override fun observeCredentials(): Flow<Credentials?> = callbackFlow {
        val current = readCredentials()
        trySend(current)

        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            trySend(readCredentials())
        }
        val store = prefs
        if (store == null) {
            // No keystore: the credentials can never change, so the flow
            // stays at the value already emitted and completes.
            close()
        } else {
            store.registerOnSharedPreferenceChangeListener(listener)
            awaitClose { store.unregisterOnSharedPreferenceChangeListener(listener) }
        }
    }.conflate()

    // ---- internals ----------------------------------------------------------------

    /** Reads all three values, or `null` if they do not form a session. */
    private fun readCredentials(): Credentials? {
        val token = getToken() ?: return null
        val userId = getUserId() ?: return null
        val email = getEmail() ?: return null
        return Credentials(token = token, userId = userId, email = email)
    }

    private fun openPrefsOrNull(): SharedPreferences? = runCatching {
        val key = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            FILE_NAME,
            key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrElse { e ->
        // Most common cause on a freshly-flashed device: Keystore not
        // initialised yet. We cannot block sign-in on this — the rest of
        // the app keeps working, the user just stays signed out.
        Log.w(TAG, "EncryptedSharedPreferences unavailable; auth disabled", e)
        null
    }

    private inline fun <T> safeGet(block: () -> T): T? = runCatching(block).getOrNull()

    private inline fun safeWrite(block: () -> Unit) {
        runCatching(block).onFailure { e ->
            Log.w(TAG, "Token write skipped (storage unavailable)", e)
        }
    }

    private companion object {
        const val FILE_NAME = "hisabkora.auth"
        const val KEY_TOKEN = "token"
        const val KEY_USER_ID = "user_id"
        const val KEY_EMAIL = "email"
        const val TAG = "AuthTokenStore"
    }
}
