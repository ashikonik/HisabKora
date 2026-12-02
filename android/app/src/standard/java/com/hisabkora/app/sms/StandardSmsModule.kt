package com.hisabkora.app.sms

import com.hisabkora.app.domain.sms.InboxImportSummary
import com.hisabkora.app.domain.sms.SmsCaptureCapability
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StandardSmsCaptureCapability @Inject constructor() : SmsCaptureCapability {
    override val isSmsCaptureSupported: Boolean = false
    override val supportsInboxImport: Boolean = false

    override suspend fun scanInbox(sinceDays: Int): InboxImportSummary =
        InboxImportSummary(scanned = 0, imported = 0, duplicatesSkipped = 0, queuedForReview = 0)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class StandardSmsModule {

    @Binds
    @Singleton
    abstract fun bindSmsCaptureCapability(
        impl: StandardSmsCaptureCapability,
    ): SmsCaptureCapability
}
