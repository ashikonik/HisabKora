package com.hisabkora.app.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Duration
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The WorkManager-backed [SyncScheduler].
 *
 * Names are stable strings rather than UUIDs so the same logical
 * work is replaced, not duplicated, on repeated calls. Forgetting
 * `KEEP` here is a classic cause of multiple concurrent sync workers
 * running against the same anchor and overwriting each other's rows.
 */
@Singleton
class WorkManagerSyncScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) : SyncScheduler {

    override fun enqueueNow() {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            // Worker failures (5xx, IO) hit this; auth/validation
            // 4xx are surfaced as `success` because retrying them
            // is doomed.
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, Duration.ofSeconds(30))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NOW,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    override fun enqueuePeriodic() {
        // 6h is half of the device's daily usage window — frequent
        // enough to drain a full backlog in a single foreground
        // session, rare enough that the periodic worker has barely
        // any battery impact on a low-priority schedule.
        val request = PeriodicWorkRequestBuilder<SyncWorker>(Duration.ofHours(6))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, Duration.ofMinutes(5))
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    override fun cancelAll() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NOW)
        WorkManager.getInstance(context).cancelUniqueWork(WORK_PERIODIC)
    }

    private companion object {
        const val WORK_NOW = "hisabkora.sync.now"
        const val WORK_PERIODIC = "hisabkora.sync.periodic"
    }
}
