package com.hisabkora.app.domain.export

import com.hisabkora.app.domain.analytics.AnalyticsAggregator
import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.model.TransactionSource
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.UUID
import java.util.zip.ZipInputStream

class XlsxExportGeneratorTest {

    @Test
    fun `generates valid zip OOXML workbook with summary, transactions, and XML escaping`() {
        val txs = listOf(
            Transaction(
                id = UUID.randomUUID(),
                kind = TransactionKind.INCOME,
                amountMinor = 250_000L,
                currency = "BDT",
                merchant = "Salary",
                note = "Monthly payroll",
                occurredAt = Instant.parse("2026-02-01T09:00:00Z"),
                source = TransactionSource.SMS,
                category = TransactionCategory.SALARY,
                accountTag = AccountTag.BANK,
            ),
            Transaction(
                id = UUID.randomUUID(),
                kind = TransactionKind.EXPENSE,
                amountMinor = 45_050L,
                currency = "BDT",
                merchant = "Books & Coffee <Dhaka>",
                note = "Test \"quote\" & 'amp'",
                occurredAt = Instant.parse("2026-02-10T15:30:00Z"),
                source = TransactionSource.MANUAL,
                category = TransactionCategory.FOOD,
                accountTag = AccountTag.BKASH,
                txnId = "TXN998877",
                feeMinor = 500L,
            ),
        )
        val summary = AnalyticsAggregator.aggregate(txs, YearMonth.of(2026, 2), ZoneOffset.UTC)
        val bytes = XlsxExportGenerator.generateBytes(summary, ZoneOffset.UTC)

        // Standard ZIP header "PK\u0003\u0004"
        assertTrue(bytes.size > 200)
        assertTrue(bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte())

        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                entry = zis.nextEntry
            }
        }

        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("xl/workbook.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet1.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet2.xml"))

        val sheet1 = entries.getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheet1.contains("HisabKora Monthly Report"))
        assertTrue(sheet1.contains("2500.00"))
        assertTrue(sheet1.contains("450.50"))

        val sheet2 = entries.getValue("xl/worksheets/sheet2.xml")
        assertTrue(sheet2.contains("Books &amp; Coffee &lt;Dhaka&gt;"))
        assertTrue(sheet2.contains("TXN998877"))
    }
}
