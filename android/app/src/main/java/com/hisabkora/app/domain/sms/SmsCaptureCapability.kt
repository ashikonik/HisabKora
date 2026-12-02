package com.hisabkora.app.domain.sms

/**
 * Flavor-level capability boundary for SMS capture.
 *
 * The `standard` (Play-safe) flavor binds a no-op implementation with zero
 * SMS permissions in its merged manifest. The `sideload` flavor binds a
 * real receiver + inbox importer gated by runtime permissions.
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
)
