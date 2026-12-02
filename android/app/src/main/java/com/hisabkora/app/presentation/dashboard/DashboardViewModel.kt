package com.hisabkora.app.presentation.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisabkora.app.domain.repo.SyncRepository
import com.hisabkora.app.domain.repo.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Surfaces the transactions list + balance to the dashboard, along with
 * the auth state and the sync status the chip renders.
 *
 * Combines the repository's transaction flows with the auth and sync
 * flows into one state. `SharingStarted.WhileSubscribed(5_000)` keeps the
 * upstream Room queries alive across a short subscription gap (e.g.
 * configuration change) but tears them down if no one observes for 5 s,
 * which matters when the dashboard is one of several destinations in a
 * future back stack.
 */
@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val repo: TransactionRepository,
    private val syncRepo: SyncRepository,
) : ViewModel() {

    val state: StateFlow<DashboardUiState> =
        combine(
            repo.observeAll(),
            repo.observeBalance(),
            syncRepo.observeAuthState(),
            syncRepo.observeSyncState(),
        ) { rows, balance, auth, sync ->
            DashboardUiState(
                isLoading = false,
                transactions = rows,
                balanceMinor = balance,
                authState = auth,
                syncState = sync,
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
