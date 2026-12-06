package com.hisabkora.app.domain.sms

/**
 * Capability boundary for SMS capture & historical inbox scanning so ViewModels
 * stay unit-testable in plain JVM tests without Android telephony APIs.
 */
interface SmsCaptureCapability {
    val isSmsCaptureSupported: Boolean
    val supportsInboxImport: Boolean

    suspend fun scanInbox(sinceDays: Int = 30): InboxImportSummary
}

data class InboxImportSummary(
    val scanned: Int,
    val imported: Int,
    val duplicatesSkipped: Int,
    val queuedForReview: Int,
    val errorMessage: String? = null,
)
