package com.hisabkora.app.presentation

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.hisabkora.app.presentation.navigation.HisabKoraNavHost
import com.hisabkora.app.presentation.theme.HisabKoraTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * Single-Activity host. Slice 1 has one Activity; Slice 5 adds more
 * destinations (still within this Activity, via the NavHost) but keeps
 * this pattern.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            HisabKoraTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    HisabKoraNavHost()
                }
            }
        }
    }
}