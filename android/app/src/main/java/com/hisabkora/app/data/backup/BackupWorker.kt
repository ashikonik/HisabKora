package com.hisabkora.app.data.backup

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.hisabkora.app.domain.backup.BackupRestoreUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@HiltWorker
class BackupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val backupRestore: BackupRestoreUseCase,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val res = backupRestore.backupNowToDrive()
        return if (res.isSuccess) Result.success() else Result.retry()
    }
}

@Singleton
class BackupScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun applySchedule(schedule: BackupSchedule, wifiOnly: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (schedule == BackupSchedule.OFF) {
            wm.cancelUniqueWork(UNIQUE_WORK_NAME)
            return
        }

        val intervalDays = when (schedule) {
            BackupSchedule.DAILY -> 1L
            BackupSchedule.WEEKLY -> 7L
            BackupSchedule.OFF -> return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

        val req = PeriodicWorkRequestBuilder<BackupWorker>(intervalDays, TimeUnit.DAYS)
            .setConstraints(constraints)
            .build()

        wm.enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            req,
        )
    }

    private companion object {
        const val UNIQUE_WORK_NAME = "hisabkora_drive_backup"
    }
}
