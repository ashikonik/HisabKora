package com.hisabkora.app.presentation

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.hisabkora.app.data.backup.OAuthPendingCodeStore
import com.hisabkora.app.presentation.navigation.HisabKoraNavHost
import com.hisabkora.app.presentation.theme.HisabKoraTheme
import com.hisabkora.app.sync.SyncCoordinator
import com.hisabkora.app.sync.SyncScheduler
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Single-Activity host. Slice 1 has one Activity; Slice 5 adds more
 * destinations (still within this Activity, via the NavHost) but keeps
 * this pattern.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var syncCoordinator: SyncCoordinator

    @Inject
    lateinit var syncScheduler: SyncScheduler

    @Inject
    lateinit var oauthPendingCodeStore: OAuthPendingCodeStore

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        oauthPendingCodeStore.submitRedirectUri(intent?.data)

        // Start observing the auth state. From here on the periodic
        // worker is scheduled whenever the user is signed in and
        // cancelled whenever they are not — including after a 401,
        // which is what stops the app from hammering a dead token.
        syncCoordinator.start(lifecycleScope)

        setContent {
            HisabKoraTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    HisabKoraNavHost(
                        // "Tap to retry" on the sync chip has to actually
                        // do something — this is the manual nudge the
                        // periodic worker cannot give.
                        onSyncTap = { syncScheduler.enqueueNow() },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        oauthPendingCodeStore.submitRedirectUri(intent.data)
    }
}
