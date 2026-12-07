package com.hisabkora.app.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.hisabkora.app.domain.sms.InboxImportSummary
import com.hisabkora.app.domain.sms.SmsCaptureCapability
import com.hisabkora.app.domain.sms.SmsIngestionResult
import com.hisabkora.app.domain.sms.SmsIngestionUseCase
import com.hisabkora.app.sync.SyncScheduler
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DeviceSmsCaptureCapability @Inject constructor(
    @ApplicationContext private val context: Context,
    private val ingestionUseCase: SmsIngestionUseCase,
    private val syncScheduler: SyncScheduler,
    private val io: CoroutineDispatcher,
) : SmsCaptureCapability {

    override val isSmsCaptureSupported: Boolean = true
    override val supportsInboxImport: Boolean = true

    override suspend fun scanInbox(sinceDays: Int): InboxImportSummary = withContext(io) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return@withContext InboxImportSummary(0, 0, 0, 0)
        }

        val cutoffMillis = Instant.now().minus(sinceDays.toLong(), ChronoUnit.DAYS).toEpochMilli()
        var scanned = 0
        var imported = 0
        var duplicates = 0
        var queued = 0
        var failureMessage: String? = null

        val queryOutcome = runCatching {
            val cursor = context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(
                    Telephony.Sms.ADDRESS,
                    Telephony.Sms.BODY,
                    Telephony.Sms.DATE,
                ),
                "${Telephony.Sms.DATE} >= ?",
                arrayOf(cutoffMillis.toString()),
                "${Telephony.Sms.DATE} ASC",
            )
            cursor?.use { c ->
                val addrIdx = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIdx = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIdx = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
                while (c.moveToNext()) {
                    scanned++
                    val address = c.getString(addrIdx).orEmpty()
                    val body = c.getString(bodyIdx).orEmpty()
                    val dateMillis = c.getLong(dateIdx)
                    when (ingestionUseCase.ingest(address, body, Instant.ofEpochMilli(dateMillis))) {
                        is SmsIngestionResult.Imported -> imported++
                        SmsIngestionResult.DuplicateSkipped -> duplicates++
                        is SmsIngestionResult.QueuedForReview -> queued++
                        is SmsIngestionResult.Ignored, is SmsIngestionResult.Failed -> Unit
                    }
                }
            }
        }
        queryOutcome.onFailure { err ->
            failureMessage = err.message ?: "Unable to read SMS inbox"
        }

        if (imported > 0) {
            syncScheduler.enqueueNow()
        }

        InboxImportSummary(
            scanned = scanned,
            imported = imported,
            duplicatesSkipped = duplicates,
            queuedForReview = queued,
            errorMessage = failureMessage,
        )
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DeviceSmsModule {

    @Binds
    @Singleton
    abstract fun bindSmsCaptureCapability(
        impl: DeviceSmsCaptureCapability,
    ): SmsCaptureCapability
}
