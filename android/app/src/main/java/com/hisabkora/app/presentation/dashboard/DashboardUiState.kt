package com.hisabkora.app.presentation.dashboard

import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.repo.AuthState
import com.hisabkora.app.domain.sync.SyncState
import java.time.YearMonth

data class DashboardUiState(
    val isLoading: Boolean = true,
    val transactions: List<Transaction> = emptyList(),
    val balanceMinor: Long = 0L,
    val visibleIncomeMinor: Long = 0L,
    val visibleExpenseMinor: Long = 0L,
    val selectedMonth: YearMonth? = null,
    val searchQuery: String = "",
    val selectedCategory: TransactionCategory? = null,
    val selectedAccount: AccountTag? = null,
    val onlyUncategorised: Boolean = false,
    val authState: AuthState = AuthState.SignedOut,
    val syncState: SyncState? = null,
    val oneTimeRecoveryCode: String? = null,
)
