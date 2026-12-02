package com.hisabkora.app.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.hisabkora.app.domain.sms.SmsIngestionResult
import com.hisabkora.app.domain.sms.SmsIngestionUseCase
import com.hisabkora.app.sync.SyncScheduler
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

@AndroidEntryPoint
class SmsBroadcastReceiver : BroadcastReceiver() {

    @Inject lateinit var ingestionUseCase: SmsIngestionUseCase
    @Inject lateinit var syncScheduler: SyncScheduler

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isEmpty()) return

        val grouped = messages
            .groupBy { msg -> (msg.originatingAddress ?: "") to msg.timestampMillis }
            .map { (key, parts) ->
                Triple(
                    key.first,
                    parts.joinToString(separator = "") { it.displayMessageBody.orEmpty() },
                    Instant.ofEpochMilli(key.second),
                )
            }

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                var importedAny = false
                for ((sender, body, ts) in grouped) {
                    if (ingestionUseCase.ingest(sender, body, ts) is SmsIngestionResult.Imported) {
                        importedAny = true
                    }
                }
                if (importedAny) {
                    syncScheduler.enqueueNow()
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
