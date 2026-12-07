package com.hisabkora.app.domain.analytics

import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import java.time.YearMonth
import java.time.ZoneId

data class CategoryBreakdownItem(
    val category: TransactionCategory,
    val amountMinor: Long,
    val count: Int,
    val share: Float,
)

data class DailySpendPoint(
    val dayOfMonth: Int,
    val expenseMinor: Long,
    val incomeMinor: Long,
)

data class MonthlyAnalyticsSummary(
    val month: YearMonth,
    val totalIncomeMinor: Long,
    val totalExpenseMinor: Long,
    val netMinor: Long,
    val prevIncomeMinor: Long,
    val prevExpenseMinor: Long,
    val categoryBreakdown: List<CategoryBreakdownItem>,
    val dailyPoints: List<DailySpendPoint>,
    val transactions: List<Transaction>,
)

object AnalyticsAggregator {

    fun aggregate(
        allTransactions: List<Transaction>,
        month: YearMonth,
        zone: ZoneId = ZoneId.systemDefault(),
    ): MonthlyAnalyticsSummary {
        val monthTxs = allTransactions
            .filter { YearMonth.from(it.occurredAt.atZone(zone)) == month }
            .sortedByDescending { it.occurredAt }

        val prevMonth = month.minusMonths(1)
        val prevTxs = allTransactions.filter { YearMonth.from(it.occurredAt.atZone(zone)) == prevMonth }

        val totalIncome = monthTxs.filter { it.kind == TransactionKind.INCOME }.sumOf { safeAbs(it.amountMinor) }
        val totalExpense = monthTxs.filter { it.kind == TransactionKind.EXPENSE }.sumOf { safeAbs(it.amountMinor) }
        val prevIncome = prevTxs.filter { it.kind == TransactionKind.INCOME }.sumOf { safeAbs(it.amountMinor) }
        val prevExpense = prevTxs.filter { it.kind == TransactionKind.EXPENSE }.sumOf { safeAbs(it.amountMinor) }

        val expenseGroups = monthTxs
            .filter { it.kind == TransactionKind.EXPENSE }
            .groupBy { it.category }

        val breakdown = expenseGroups.entries
            .map { (cat, rows) ->
                val sum = rows.sumOf { safeAbs(it.amountMinor) }
                val share = if (totalExpense > 0L) (sum.toDouble() / totalExpense.toDouble()).toFloat() else 0f
                CategoryBreakdownItem(
                    category = cat,
                    amountMinor = sum,
                    count = rows.size,
                    share = share,
                )
            }
            .sortedByDescending { it.amountMinor }

        val daysInMonth = month.lengthOfMonth()
        val dailyIncome = LongArray(daysInMonth + 1)
        val dailyExpense = LongArray(daysInMonth + 1)
        for (tx in monthTxs) {
            val day = tx.occurredAt.atZone(zone).dayOfMonth
            if (day in 1..daysInMonth) {
                val amt = safeAbs(tx.amountMinor)
                if (tx.kind == TransactionKind.INCOME) {
                    dailyIncome[day] += amt
                } else {
                    dailyExpense[day] += amt
                }
            }
        }
        val dailyPoints = (1..daysInMonth).map { day ->
            DailySpendPoint(
                dayOfMonth = day,
                expenseMinor = dailyExpense[day],
                incomeMinor = dailyIncome[day],
            )
        }

        return MonthlyAnalyticsSummary(
            month = month,
            totalIncomeMinor = totalIncome,
            totalExpenseMinor = totalExpense,
            netMinor = totalIncome - totalExpense,
            prevIncomeMinor = prevIncome,
            prevExpenseMinor = prevExpense,
            categoryBreakdown = breakdown,
            dailyPoints = dailyPoints,
            transactions = monthTxs,
        )
    }

    private fun safeAbs(v: Long): Long = if (v == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(v)
}
