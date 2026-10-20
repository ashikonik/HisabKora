package com.hisabkora.app.presentation.dashboard

import com.hisabkora.app.domain.model.Transaction

/**
 * What the dashboard renders. Kept as a single stateful object so Compose
 * can recompose once, atomically, rather than juggling three separate
 * flows in the UI layer.
 */
data class DashboardUiState(
    val isLoading: Boolean = true,
    val transactions: List<Transaction> = emptyList(),
    val balanceMinor: Long = 0L,
)