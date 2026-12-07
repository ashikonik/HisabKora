package com.hisabkora.app.presentation.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisabkora.app.domain.accounts.AccountsBalanceCalculator
import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.repo.AuthState
import com.hisabkora.app.domain.repo.SyncRepository
import com.hisabkora.app.domain.repo.TransactionRepository
import com.hisabkora.app.domain.sync.SyncState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

private data class RawDashboardSnapshot(
    val rows: List<Transaction>,
    val balance: Long,
    val auth: AuthState,
    val sync: SyncState?,
    val recoveryCode: String?,
)

private data class LedgerFilter(
    val searchQuery: String = "",
    val selectedCategory: TransactionCategory? = null,
    val selectedAccount: AccountTag? = null,
    val onlyUncategorised: Boolean = false,
    val selectedMonth: YearMonth? = null,
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val repo: TransactionRepository,
    private val syncRepo: SyncRepository,
) : ViewModel() {

    private val filter = MutableStateFlow(LedgerFilter())

    val state: StateFlow<DashboardUiState> =
        combine(
            combine(
                repo.observeAll(),
                repo.observeBalance(),
                syncRepo.observeAuthState(),
                syncRepo.observeSyncState(),
                syncRepo.observeOneTimeRecoveryCode(),
            ) { rows, balance, auth, sync, rec ->
                RawDashboardSnapshot(rows, balance, auth, sync, rec)
            },
            filter,
        ) { snap, activeFilter ->
            val filteredRows = applyFilter(snap.rows, activeFilter)
            var income = 0L
            var expense = 0L
            for (tx in filteredRows) {
                val amt = if (tx.amountMinor == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(tx.amountMinor)
                val fee = tx.feeMinor.coerceAtLeast(0L)
                if (tx.kind == TransactionKind.INCOME) {
                    income += (amt - fee)
                } else {
                    expense += (amt + fee)
                }
            }
            val accountsSummary = AccountsBalanceCalculator.compute(snap.rows)
            val hasPeriodOrSearchFilter = activeFilter.selectedMonth != null ||
                activeFilter.selectedCategory != null ||
                activeFilter.onlyUncategorised ||
                activeFilter.searchQuery.isNotBlank()
            val heroBalance = when {
                hasPeriodOrSearchFilter -> income - expense
                activeFilter.selectedAccount != null ->
                    accountsSummary.accounts
                        .firstOrNull { it.accountTag == activeFilter.selectedAccount }
                        ?.balanceMinor ?: (income - expense)
                else -> accountsSummary.combinedBalanceMinor
            }
            DashboardUiState(
                isLoading = false,
                transactions = filteredRows,
                balanceMinor = heroBalance,
                visibleIncomeMinor = income,
                visibleExpenseMinor = expense,
                selectedMonth = activeFilter.selectedMonth,
                searchQuery = activeFilter.searchQuery,
                selectedCategory = activeFilter.selectedCategory,
                selectedAccount = activeFilter.selectedAccount,
                onlyUncategorised = activeFilter.onlyUncategorised,
                authState = snap.auth,
                syncState = snap.sync,
                oneTimeRecoveryCode = snap.recoveryCode,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = DashboardUiState(),
        )

    fun onSearchQueryChange(query: String) =
        filter.update { it.copy(searchQuery = query) }

    fun onSelectCategory(category: TransactionCategory?) =
        filter.update { it.copy(selectedCategory = category, onlyUncategorised = false) }

    fun onSelectAccount(accountTag: AccountTag?) =
        filter.update { it.copy(selectedAccount = accountTag) }

    fun onToggleUncategorisedOnly() =
        filter.update {
            val next = !it.onlyUncategorised
            it.copy(onlyUncategorised = next, selectedCategory = null)
        }

    fun previousMonth() =
        filter.update {
            val base = it.selectedMonth ?: YearMonth.now()
            it.copy(selectedMonth = base.minusMonths(1))
        }

    fun nextMonth() =
        filter.update {
            val base = it.selectedMonth ?: YearMonth.now()
            it.copy(selectedMonth = base.plusMonths(1))
        }

    fun clearMonthFilter() =
        filter.update { it.copy(selectedMonth = null) }

    fun clearFilters() {
        filter.value = LedgerFilter()
    }

    fun dismissRecoveryCode() = syncRepo.dismissOneTimeRecoveryCode()

    private fun applyFilter(rows: List<Transaction>, f: LedgerFilter): List<Transaction> {
        val q = f.searchQuery.trim().lowercase()
        val zone = ZoneId.systemDefault()
        return rows.filter { tx ->
            val matchesMonth = f.selectedMonth == null ||
                YearMonth.from(tx.occurredAt.atZone(zone)) == f.selectedMonth
            val matchesQuery = q.isEmpty() ||
                tx.merchant.lowercase().contains(q) ||
                (tx.note?.lowercase()?.contains(q) == true)
            val matchesCategory = when {
                f.onlyUncategorised -> tx.category == TransactionCategory.UNCATEGORISED
                f.selectedCategory != null -> tx.category == f.selectedCategory
                else -> true
            }
            val matchesAccount = f.selectedAccount == null || tx.accountTag == f.selectedAccount
            matchesMonth && matchesQuery && matchesCategory && matchesAccount
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
