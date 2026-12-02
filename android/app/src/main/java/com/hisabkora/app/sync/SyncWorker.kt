package com.hisabkora.app.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.hisabkora.app.data.repo.RetrofitSyncRepository
import com.hisabkora.app.domain.repo.SyncError
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Drives one round-trip against the backend. The body of the work
 * lives on [RetrofitSyncRepository.performSync] so the worker stays a
 * thin adapter to WorkManager — and so the repository can be tested
 * against a MockWebServer without standing up WorkManager.
 *
 * Failure handling:
 *   - `Result.success` on a clean round-trip, and on every terminal
 *     client error. Retrying a 401 is doomed — the user has to
 *     re-enter credentials, and a doomed retry just burns battery.
 *   - `Result.retry` on a 5xx or a connection failure, capped at
 *     [MAX_ATTEMPTS]. WorkManager's exponential back-off (30s base)
 *     governs the cadence between those.
 *
 * There is no `Result.failure()` path. Every error the repository can
 * produce is either retryable or terminal, and both cases are
 * represented above — leaving `failure()` unused is deliberate: it is
 * the value that produces permanently-stuck work in WorkManager's
 * bookkeeping, and nothing here needs it.
 */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: RetrofitSyncRepository,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val outcome = repository.performSync()

        return outcome.fold(
            onSuccess = { Result.success() },
            onFailure = { error ->
                if (error.isRetryable() && runAttemptCount < MAX_ATTEMPTS) {
                    Result.retry()
                } else {
                    // The repository already recorded the error on the
                    // affected sync_state rows, so nothing is lost by
                    // resolving here — the periodic worker picks the
                    // backlog up on its next tick.
                    Result.success()
                }
            },
        )
    }

    /** Only transient server and transport faults are worth a retry. */
    private fun Throwable.isRetryable(): Boolean =
        this is SyncError.NetworkUnreachable || this is SyncError.ServerError

    private companion object {
        /**
         * Cap of attempts before the worker resolves as success.
         * Beyond that the user has either fixed the connection — in
         * which case the 6h periodic worker drains the backlog — or
         * is offline entirely, and the periodic worker covers that too.
         */
        const val MAX_ATTEMPTS = 5
    }
}