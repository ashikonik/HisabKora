package com.hisabkora.app.domain.analytics

import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.UUID

class AnalyticsAggregatorTest {

    @Test
    fun `aggregates income, expense, net, category breakdown, daily points, and previous month`() {
        val txs = listOf(
            tx(TransactionKind.INCOME, 500_000L, "Salary", TransactionCategory.SALARY, "2026-02-01T08:00:00Z"),
            tx(TransactionKind.EXPENSE, 60_000L, "Shwapno", TransactionCategory.SHOPPING, "2026-02-05T10:00:00Z"),
            tx(TransactionKind.EXPENSE, 40_000L, "Foodpanda", TransactionCategory.FOOD, "2026-02-05T19:00:00Z"),
            tx(TransactionKind.EXPENSE, 20_000L, "Star Kabab", TransactionCategory.FOOD, "2026-02-12T13:00:00Z"),
            tx(TransactionKind.EXPENSE, 30_000L, "Old Shop", TransactionCategory.SHOPPING, "2026-01-20T12:00:00Z"),
        )

        val summary = AnalyticsAggregator.aggregate(
            allTransactions = txs,
            month = YearMonth.of(2026, 2),
            zone = ZoneOffset.UTC,
        )

        assertEquals(500_000L, summary.totalIncomeMinor)
        assertEquals(120_000L, summary.totalExpenseMinor)
        assertEquals(380_000L, summary.netMinor)
        assertEquals(30_000L, summary.prevExpenseMinor)
        assertEquals(4, summary.transactions.size)

        // Category breakdown sorted descending: FOOD (60k) and SHOPPING (60k)
        assertEquals(2, summary.categoryBreakdown.size)
        assertEquals(60_000L, summary.categoryBreakdown[0].amountMinor)
        assertEquals(0.5f, summary.categoryBreakdown[0].share, 0.001f)

        // Day 5 has 60k + 40k = 100k expense
        assertEquals(28, summary.dailyPoints.size)
        val day5 = summary.dailyPoints.first { it.dayOfMonth == 5 }
        assertEquals(100_000L, day5.expenseMinor)
    }

    private fun tx(
        kind: TransactionKind,
        amountMinor: Long,
        merchant: String,
        category: TransactionCategory,
        isoTime: String,
    ) = Transaction(
        id = UUID.randomUUID(),
        kind = kind,
        amountMinor = amountMinor,
        currency = "BDT",
        merchant = merchant,
        note = null,
        occurredAt = Instant.parse(isoTime),
        category = category,
        accountTag = AccountTag.BKASH,
    )
}
