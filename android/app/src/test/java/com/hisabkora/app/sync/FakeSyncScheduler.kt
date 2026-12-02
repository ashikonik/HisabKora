package com.hisabkora.app.sync

/**
 * A [SyncScheduler] that records what it was asked to do.
 *
 * Shared by the ViewModel and coordinator tests — the interface is small
 * and every caller wants the same three facts: was a one-shot
 * requested, was the periodic work scheduled, was everything cancelled.
 */
class FakeSyncScheduler : SyncScheduler {

    var enqueueNowCount = 0
        private set
    var enqueuePeriodicCount = 0
        private set
    var cancelAllCount = 0
        private set

    override fun enqueueNow() {
        enqueueNowCount++
    }

    override fun enqueuePeriodic() {
        enqueuePeriodicCount++
    }

    override fun cancelAll() {
        cancelAllCount++
    }

    /** Total actions taken — handy for asserting "nothing happened". */
    val totalActions: Int get() = enqueueNowCount + enqueuePeriodicCount + cancelAllCount
}
