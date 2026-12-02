package com.hisabkora.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/**
 * Application entry point. `@HiltAndroidApp` triggers Hilt's code
 * generation; the generated component is the root of the DI graph
 * and lives for the process lifetime.
 *
 * Slice 3 also makes this class a `Configuration.Provider` so
 * WorkManager builds its workers through the `HiltWorkerFactory`
 * rather than its default no-arg factory. Without this, `@HiltWorker`
 * on `SyncWorker` is silently ignored and the worker dies at
 * construction with "Cannot instantiate worker" — a failure that only
 * shows up once the work actually gets scheduled.
 *
 * Note: when an Application implements `Configuration.Provider`, the
 * default WorkManager initialiser must be removed from the manifest
 * (see the `androidx.startup` provider node in AndroidManifest.xml) or
 * the two initialisers race and WorkManager logs a duplicate-init
 * warning on every cold start.
 */
@HiltAndroidApp
class HisabKoraApp : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}