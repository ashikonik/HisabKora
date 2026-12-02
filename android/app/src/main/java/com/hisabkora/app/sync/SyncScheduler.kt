package com.hisabkora.app.sync

/**
 * Front door to WorkManager for sync. Keeps the work-request shape
 * (constraint, backoff, name) in one place so the rest of the app
 * talks in terms of "enqueue now", "schedule periodic", or "cancel".
 *
 * This is an interface rather than a concrete class so the callers can be
 * unit-tested on the JVM — `WorkManager.getInstance()` needs a real
 * Android context and a running worker factory, neither of which exists
 * in a plain JUnit test. That matches the project's other seams
 * (`SyncAnchorRepository`, `AuthTokenRepository`).
 *
 * Triggers this fan-out handles:
 *   - [enqueueNow] — called by the entry/scan VMs after a successful
 *     save; one-shot, runs immediately on NetworkType.CONNECTED.
 *   - [enqueuePeriodic] — called from the auth screen after a
 *     successful sign-in; every 6h, the safety net for "user never
 *     saves another row but the web dashboard has new ones".
 *   - [cancelAll] — called on sign-out and on clear-data.
 */
interface SyncScheduler {

    /** Runs one sync round-trip as soon as the device has a network. */
    fun enqueueNow()

    /** Schedules the recurring background sync. Idempotent. */
    fun enqueuePeriodic()

    /** Cancels every scheduled sync. Called on sign-out. */
    fun cancelAll()
}
