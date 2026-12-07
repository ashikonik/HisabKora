package com.hisabkora.app.presentation.analytics

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisabkora.app.domain.analytics.AnalyticsAggregator
import com.hisabkora.app.domain.analytics.MonthlyAnalyticsSummary
import com.hisabkora.app.domain.export.PdfReportGenerator
import com.hisabkora.app.domain.export.XlsxExportGenerator
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.repo.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

data class AnalyticsUiState(
    val month: YearMonth = YearMonth.now(),
    val summary: MonthlyAnalyticsSummary = AnalyticsAggregator.aggregate(emptyList(), YearMonth.now()),
    val selectedCategory: TransactionCategory? = null,
    val visibleTransactions: List<Transaction> = emptyList(),
)

@HiltViewModel
class AnalyticsViewModel @Inject constructor(
    repo: TransactionRepository,
) : ViewModel() {

    private val selectedMonth = MutableStateFlow(YearMonth.now())
    private val selectedCategory = MutableStateFlow<TransactionCategory?>(null)

    val state: StateFlow<AnalyticsUiState> = combine(
        repo.observeAll(),
        selectedMonth,
        selectedCategory,
    ) { transactions, month, catFilter ->
        val summary = AnalyticsAggregator.aggregate(transactions, month, ZoneId.systemDefault())
        val visible = if (catFilter == null) {
            summary.transactions
        } else {
            summary.transactions.filter {
                it.category == catFilter && it.kind == TransactionKind.EXPENSE
            }
        }
        AnalyticsUiState(
            month = month,
            summary = summary,
            selectedCategory = catFilter,
            visibleTransactions = visible,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AnalyticsUiState(),
    )

    fun previousMonth() {
        selectedMonth.update { it.minusMonths(1) }
        selectedCategory.value = null
    }

    fun nextMonth() {
        selectedMonth.update { it.plusMonths(1) }
        selectedCategory.value = null
    }

    fun toggleCategoryFilter(category: TransactionCategory) {
        selectedCategory.update { current -> if (current == category) null else category }
    }

    fun clearCategoryFilter() {
        selectedCategory.value = null
    }

    suspend fun exportPdfUri(context: Context): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val summary = state.value.summary
            val bytes = PdfReportGenerator.generateBytes(summary, ZoneId.systemDefault())
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(dir, "hisabkora-${summary.month}.pdf")
            file.writeBytes(bytes)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
    }

    suspend fun exportXlsxUri(context: Context): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val summary = state.value.summary
            val bytes = XlsxExportGenerator.generateBytes(summary, ZoneId.systemDefault())
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(dir, "hisabkora-${summary.month}.xlsx")
            file.writeBytes(bytes)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
    }
}
