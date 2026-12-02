package com.hisabkora.app.presentation.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisabkora.app.domain.accounts.AccountsBalanceCalculator
import com.hisabkora.app.domain.accounts.AccountsSummary
import com.hisabkora.app.domain.repo.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class AccountsViewModel @Inject constructor(
    repo: TransactionRepository,
) : ViewModel() {

    val state: StateFlow<AccountsSummary> = repo.observeAll()
        .map { AccountsBalanceCalculator.compute(it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = AccountsBalanceCalculator.compute(emptyList()),
        )
}
