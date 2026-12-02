package com.hisabkora.app.sync

import com.hisabkora.app.domain.repo.AuthState
import com.hisabkora.app.domain.repo.SyncRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the auth ↔ worker lifecycle.
 *
 * The contract was already stated in `SyncScheduler`'s KDoc — enqueue
 * after a save, schedule periodically after a sign-in, cancel on
 * sign-out — but it was spread across call sites that mostly did not
 * exist. This class puts it in one place so the invariant can be
 * tested rather than assumed.
 *
 * Two things flow from the auth state:
 *
 *   - **SignedIn** → the periodic worker is scheduled. It is the safety
 *     net for "the user never saved another row but the web dashboard
 *     has new ones".
 *   - **SignedOut** → every scheduled sync is cancelled. This is also
 *     how a 401 surfaces: the repository clears the dead token, the
 *     auth state flips to `SignedOut`, and the worker stops.
 *
 * The coordinator never cancels the *local* ledger — signing out is not
 * a data-loss event, and the user's rows stay on the device.
 */
@Singleton
class SyncCoordinator @Inject constructor(
    private val syncRepository: SyncRepository,
    private val syncScheduler: SyncScheduler,
) {

    private var job: Job? = null

    /**
     * The last auth state the coordinator acted on.
     *
     * Without it, a restart of the observer would re-apply the same
     * state — scheduling the periodic work a second time for a user
     * whose auth state never changed. The action is cheap and
     * idempotent, but "the coordinator acted once per transition" is a
     * property worth being able to assert.
     */
    private var lastApplied: AuthState? = null

    /**
     * Starts observing the auth state. Safe to call more than once — the
     * second call replaces the first rather than adding a second
     * observer, which would schedule the periodic work twice.
     */
    fun start(scope: CoroutineScope) {
        job?.cancel()
        job = scope.launch {
            syncRepository.observeAuthState().collectLatest { auth ->
                if (auth == lastApplied) return@collectLatest
                lastApplied = auth
                when (auth) {
                    is AuthState.SignedIn -> syncScheduler.enqueuePeriodic()
                    AuthState.SignedOut -> syncScheduler.cancelAll()
                }
            }
        }
    }

    /** Stops observing. The scheduled work itself is left in place. */
    fun stop() {
        job?.cancel()
        job = null
    }
}
