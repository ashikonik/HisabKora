package com.hisabkora.app.domain.export

import com.hisabkora.app.domain.analytics.AnalyticsAggregator
import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.UUID

class PdfReportGeneratorTest {

    @Test
    fun `generates valid multi-page PDF 1_4 bytes with summary, categories, and rows`() {
        val txs = (1..60).map { idx ->
            Transaction(
                id = UUID.randomUUID(),
                kind = if (idx == 1) TransactionKind.INCOME else TransactionKind.EXPENSE,
                amountMinor = 10_000L + idx * 100L,
                currency = "BDT",
                merchant = "Merchant ($idx)",
                note = null,
                occurredAt = Instant.parse("2026-02-10T10:00:00Z").plusSeconds(idx * 60L),
                category = TransactionCategory.FOOD,
                accountTag = AccountTag.CASH,
            )
        }
        val summary = AnalyticsAggregator.aggregate(txs, YearMonth.of(2026, 2), ZoneOffset.UTC)
        val bytes = PdfReportGenerator.generateBytes(summary, ZoneOffset.UTC)
        val content = bytes.toString(Charsets.US_ASCII)

        assertTrue(content.startsWith("%PDF-1.4\n"))
        assertTrue(content.contains("HisabKora Monthly Financial Statement"))
        assertTrue(content.contains("Expense Breakdown by Category"))
        assertTrue(content.contains("Merchant \\(1\\)"))
        assertTrue(content.contains("/Count 2"))
        assertTrue(content.trimEnd().endsWith("%%EOF"))
    }
}
