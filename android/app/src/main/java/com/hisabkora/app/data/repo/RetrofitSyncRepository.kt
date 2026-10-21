package com.hisabkora.app.data.repo

import com.hisabkora.app.data.auth.AuthTokenStore
import com.hisabkora.app.domain.repo.AuthState
import com.hisabkora.app.domain.repo.SyncError
import com.hisabkora.app.domain.repo.SyncRepository
import com.hisabkora.app.domain.sync.Connectivity
import com.hisabkora.app.domain.sync.SyncState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementation of [SyncRepository] backed by the HisabKora backend.
 *
 * Commit 1 of Slice 3 ships a *stub*: it honours the contract but makes
 * no HTTP calls. Slice 3 commits 2 and 4 fill in the Retrofit method
 * bodies, the DTO mapping, and the worker orchestration. Until then:
 *
 *   - [register] / [login] / [signOut] return `SyncError.NetworkUnreachable`.
 *   - [observeAuthState] reflects whatever the on-disk token says (so
 *     later commits can flip it without changing the consumers), but
 *     never transitions.
 *   - [observeSyncState] emits an empty offline `SyncState` once.
 *
 * Existing Slice 1/2 behaviour is unchanged — there is still no network
 * access for an unauthenticated user, and no token is ever written.
 */
@Singleton
class RetrofitSyncRepository @Inject constructor(
    private val tokens: AuthTokenStore,
) : SyncRepository {

    override suspend fun register(email: String, password: String, displayName: String?): Result<Unit> =
        Result.failure(SyncError.NetworkUnreachable())

    override suspend fun login(email: String, password: String): Result<Unit> =
        Result.failure(SyncError.NetworkUnreachable())

    override suspend fun signOut(): Result<Unit> {
        tokens.clear()
        return Result.success(Unit)
    }

    override fun observeAuthState(): Flow<AuthState> {
        val token = tokens.getToken()
        val userId = tokens.getUserId()
        val email = tokens.getEmail()
        return if (token != null && userId != null && email != null) {
            MutableStateFlow<AuthState>(AuthState.SignedIn(userId, email)).asStateFlow()
        } else {
            MutableStateFlow<AuthState>(AuthState.SignedOut).asStateFlow()
        }
    }

    override fun observeSyncState(): Flow<SyncState> =
        MutableStateFlow(SyncState(connectivity = Connectivity.OFFLINE)).asStateFlow()
}
