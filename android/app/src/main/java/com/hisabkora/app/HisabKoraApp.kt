package com.hisabkora.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/**
 * Application entry point. @HiltAndroidApp triggers Hilt's code generation;
 * the generated component is the root of the DI graph and lives for the
 * process lifetime. Slice 1 holds the only Activities, but Slice 3 will
 * add a SyncWorker and this Application remains the single place
 * where app-wide initialisation happens.
 */
@HiltAndroidApp
class HisabKoraApp : Application()