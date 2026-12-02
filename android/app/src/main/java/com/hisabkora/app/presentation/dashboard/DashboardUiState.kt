package com.hisabkora.app.presentation.dashboard

import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.repo.AuthState
import com.hisabkora.app.domain.sync.SyncState

/**
 * What the dashboard renders. Kept as a single stateful object so Compose
 * can recompose once, atomically, rather than juggling three separate
 * flows in the UI layer.
 */
data class DashboardUiState(
    val isLoading: Boolean = true,
    val transactions: List<Transaction> = emptyList(),
    val balanceMinor: Long = 0L,
    /**
     * Whether the device has an account. The dashboard renders a different
     * account button depending on this — "Sign in" when signed out,
     * the user's address when signed in.
     */
    val authState: AuthState = AuthState.SignedOut,
    /**
     * The device-wide sync status, for the chip. Null until the first
     * emission arrives — the chip shows nothing rather than claiming
     * "Synced" before it knows.
     */
    val syncState: SyncState? = null,
)
