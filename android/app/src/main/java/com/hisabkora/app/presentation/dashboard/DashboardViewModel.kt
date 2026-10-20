package com.hisabkora.app.presentation.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisabkora.app.domain.repo.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Surfaces the transactions list + balance to the dashboard.
 *
 * Combines two repository flows into one state. `SharingStarted.WhileSubscribed(5_000)`
 * keeps the upstream Room queries alive across a short subscription gap
 * (e.g. configuration change) but tears them down if no one observes for 5 s,
 * which matters when the dashboard is one of several destinations in a
 * future back stack.
 */
@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val repo: TransactionRepository,
) : ViewModel() {

    val state: StateFlow<DashboardUiState> =
        combine(repo.observeAll(), repo.observeBalance()) { rows, balance ->
            DashboardUiState(
                isLoading = false,
                transactions = rows,
                balanceMinor = balance,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = DashboardUiState(),
        )

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}