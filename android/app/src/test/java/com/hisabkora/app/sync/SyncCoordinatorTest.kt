package com.hisabkora.app.sync

import com.hisabkora.app.domain.repo.AuthState
import com.hisabkora.app.domain.repo.SyncError
import com.hisabkora.app.domain.repo.SyncRepository
import com.hisabkora.app.domain.sync.SyncState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The coordinator owns the auth ↔ worker lifecycle. Its contract:
 *
 *   - SignedIn  → the periodic worker is scheduled.
 *   - SignedOut → every scheduled sync is cancelled.
 *
 * The second half is what makes a 401 user-visible: the repository
 * clears the dead token, the auth state flips to `SignedOut`, and the
 * worker stops instead of hammering a token the server will never
 * accept.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncCoordinatorTest {

    @Test
    fun `a signed-in user gets the periodic worker scheduled`() = runTest {
        val repo = FakeSyncRepository(AuthState.SignedIn("u-1", "a@b.com"))
        val scheduler = FakeSyncScheduler()
        val coordinator = SyncCoordinator(repo, scheduler)

        coordinator.start(TestScope(testScheduler))
        advanceUntilIdle()

        assertEquals(1, scheduler.enqueuePeriodicCount)
        assertEquals(0, scheduler.cancelAllCount)
    }

    @Test
    fun `a signed-out user gets every scheduled sync cancelled`() = runTest {
        val repo = FakeSyncRepository(AuthState.SignedOut)
        val scheduler = FakeSyncScheduler()
        val coordinator = SyncCoordinator(repo, scheduler)

        coordinator.start(TestScope(testScheduler))
        advanceUntilIdle()

        assertEquals(1, scheduler.cancelAllCount)
        assertEquals(0, scheduler.enqueuePeriodicCount)
    }

    @Test
    fun `signing in after a sign-out schedules the worker`() = runTest {
        val repo = FakeSyncRepository(AuthState.SignedOut)
        val scheduler = FakeSyncScheduler()
        val coordinator = SyncCoordinator(repo, scheduler)

        coordinator.start(TestScope(testScheduler))
        advanceUntilIdle()
        assertEquals(1, scheduler.cancelAllCount)

        repo.authState.value = AuthState.SignedIn("u-1", "a@b.com")
        advanceUntilIdle()

        assertEquals(1, scheduler.enqueuePeriodicCount)
    }

    @Test
    fun `a 401 that clears the token cancels the worker`() = runTest {
        // The end-to-end shape of the 401 path: the repository clears
        // the token, the auth flow re-emits SignedOut, and the worker
        // is cancelled.
        val repo = FakeSyncRepository(AuthState.SignedIn("u-1", "a@b.com"))
        val scheduler = FakeSyncScheduler()
        val coordinator = SyncCoordinator(repo, scheduler)

        coordinator.start(TestScope(testScheduler))
        advanceUntilIdle()
        assertEquals(1, scheduler.enqueuePeriodicCount)

        // What `RetrofitSyncRepository` does on a 401.
        repo.authState.value = AuthState.SignedOut
        advanceUntilIdle()

        assertEquals(1, scheduler.cancelAllCount)
    }

    @Test
    fun `starting twice replaces the observer rather than adding a second one`() = runTest {
        // Two observers would schedule the periodic work twice. The
        // second `start` must cancel the first.
        val repo = FakeSyncRepository(AuthState.SignedIn("u-1", "a@b.com"))
        val scheduler = FakeSyncScheduler()
        val coordinator = SyncCoordinator(repo, scheduler)

        // One scope for both starts — a second scope would run on a
        // different scheduler, and the cancellation would not be
        // visible to the test's `advanceUntilIdle`.
        val scope = TestScope(testScheduler)
        coordinator.start(scope)
        advanceUntilIdle()
        coordinator.start(scope)
        advanceUntilIdle()

        assertEquals(1, scheduler.enqueuePeriodicCount)
    }
}

/**
 * A [SyncRepository] whose auth state the test drives directly. The
 * real repository's auth flow comes from the token store; here the
 * test *is* the token store.
 */
private class FakeSyncRepository(initial: AuthState) : SyncRepository {
    val authState = MutableStateFlow(initial)

    override suspend fun register(email: String, password: String, displayName: String?): Result<Unit> =
        Result.failure(SyncError.Unknown())

    override suspend fun login(email: String, password: String): Result<Unit> =
        Result.failure(SyncError.Unknown())

    override suspend fun signOut(): Result<Unit> {
        authState.value = AuthState.SignedOut
        return Result.success(Unit)
    }

    override fun observeAuthState(): Flow<AuthState> = authState

    override fun observeSyncState(): Flow<SyncState> = flowOf(SyncState())
}
