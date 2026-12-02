package com.hisabkora.app.domain.export

import com.hisabkora.app.domain.analytics.MonthlyAnalyticsSummary
import com.hisabkora.app.domain.model.TransactionKind
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Generates an A4 multi-page PDF 1.4 monthly statement in pure Kotlin using
 * standard PDF Type1 fonts (Helvetica, Helvetica-Bold, Courier), with zero
 * external PDF libraries or native runtime dependencies.
 */
object PdfReportGenerator {

    fun generateBytes(
        summary: MonthlyAnalyticsSummary,
        zone: ZoneId = ZoneId.systemDefault(),
    ): ByteArray {
        val monthLabel = summary.month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US))
        val dateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)

        val pageStreams = mutableListOf<String>()
        var ops = mutableListOf<String>()
        var y = 795

        fun startPage(isContinuation: Boolean) {
            ops = mutableListOf()
            y = 795
            if (isContinuation) {
                ops += pdfLine(40, y, "F2", 12, "HisabKora Monthly Financial Statement ($monthLabel) — continued")
                y -= 24
            } else {
                ops += pdfLine(40, y, "F2", 17, "HisabKora Monthly Financial Statement")
                y -= 18
                ops += pdfLine(40, y, "F1", 10, "Period: $monthLabel | Transactions: ${summary.transactions.size}")
                y -= 14
                ops += "0.8 w 40 $y m 555 $y l S"
                y -= 20
                ops += pdfLine(40, y, "F2", 11, "Summary")
                y -= 16
                ops += pdfLine(
                    40,
                    y,
                    "F1",
                    10,
                    "Income: ${bdt(summary.totalIncomeMinor)}    Expense: ${bdt(summary.totalExpenseMinor)}    Net: ${bdt(summary.netMinor, signed = true)}",
                )
                y -= 24
            }
        }

        fun ensureSpace(needed: Int) {
            if (y - needed < 48) {
                pageStreams += ops.joinToString("\n")
                startPage(isContinuation = true)
            }
        }

        startPage(isContinuation = false)

        if (summary.categoryBreakdown.isNotEmpty()) {
            ensureSpace(32)
            ops += pdfLine(40, y, "F2", 11, "Expense Breakdown by Category")
            y -= 16
            for (item in summary.categoryBreakdown) {
                ensureSpace(16)
                val pct = String.format(Locale.US, "%.1f%%", item.share * 100f)
                val catText = "${item.category.label} (${item.count})".padEnd(28, ' ')
                ops += pdfLine(40, y, "F3", 9, "$catText ${bdt(item.amountMinor).padEnd(16, ' ')} $pct")
                y -= 14
            }
            y -= 10
        }

        ensureSpace(36)
        ops += pdfLine(40, y, "F2", 11, "Transactions")
        y -= 15
        ops += pdfLine(
            40,
            y,
            "F3",
            8,
            "Date             Merchant                 Category        Account     Amount",
        )
        y -= 8
        ops += "0.6 w 40 $y m 555 $y l S"
        y -= 14

        if (summary.transactions.isEmpty()) {
            ops += pdfLine(40, y, "F1", 10, "No transactions recorded in this month.")
        } else {
            for (tx in summary.transactions) {
                ensureSpace(16)
                val dateCol = tx.occurredAt.atZone(zone).format(dateFmt).padEnd(17, ' ')
                val merchCol = truncate(tx.merchant, 23).padEnd(24, ' ')
                val catCol = truncate(tx.category.label, 14).padEnd(15, ' ')
                val accCol = truncate(tx.accountTag.label, 11).padEnd(12, ' ')
                val signedMinor = if (tx.kind == TransactionKind.INCOME) tx.amountMinor else -tx.amountMinor
                val amtCol = bdt(signedMinor, signed = true)
                ops += pdfLine(40, y, "F3", 8, "$dateCol$merchCol $catCol $accCol$amtCol")
                y -= 14
            }
        }

        pageStreams += ops.joinToString("\n")
        return assemblePdfDocument(pageStreams)
    }

    private fun assemblePdfDocument(pageStreams: List<String>): ByteArray {
        val objects = mutableListOf<String>()
        val pageIds = pageStreams.indices.map { idx -> 6 + idx * 2 }

        objects += "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n"
        val kids = pageIds.joinToString(" ") { "$it 0 R" }
        objects += "2 0 obj\n<< /Type /Pages /Kids [$kids] /Count ${pageIds.size} >>\nendobj\n"
        objects += "3 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n"
        objects += "4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>\nendobj\n"
        objects += "5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Courier >>\nendobj\n"

        pageStreams.forEachIndexed { idx, stream ->
            val pageId = 6 + idx * 2
            val contentId = pageId + 1
            val streamBytes = stream.toByteArray(Charsets.US_ASCII)
            objects += "$pageId 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 3 0 R /F2 4 0 R /F3 5 0 R >> >> /Contents $contentId 0 R >>\nendobj\n"
            objects += "$contentId 0 obj\n<< /Length ${streamBytes.size} >>\nstream\n$stream\nendstream\nendobj\n"
        }

        val out = ByteArrayOutputStream()
        val header = "%PDF-1.4\n".toByteArray(Charsets.US_ASCII)
        out.write(header)
        var cursor = header.size
        val offsets = IntArray(objects.size + 1)

        objects.forEachIndexed { i, objStr ->
            offsets[i + 1] = cursor
            val objBytes = objStr.toByteArray(Charsets.US_ASCII)
            out.write(objBytes)
            cursor += objBytes.size
        }

        val xrefOffset = cursor
        val xref = StringBuilder()
        xref.append("xref\n0 ${objects.size + 1}\n")
        xref.append("0000000000 65535 f \n")
        for (i in 1..objects.size) {
            xref.append(String.format(Locale.US, "%010d 00000 n \n", offsets[i]))
        }
        xref.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
        out.write(xref.toString().toByteArray(Charsets.US_ASCII))
        return out.toByteArray()
    }

    private fun pdfLine(x: Int, y: Int, font: String, size: Int, text: String): String =
        "BT /$font $size Tf $x $y Td (${escapePdfText(text)}) Tj ET"

    private fun escapePdfText(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val safe = if (ch.code in 0x20..0x7E) ch else ' '
            when (safe) {
                '\\' -> sb.append("\\\\")
                '(' -> sb.append("\\(")
                ')' -> sb.append("\\)")
                else -> sb.append(safe)
            }
        }
        return sb.toString()
    }

    private fun bdt(minor: Long, signed: Boolean = false): String {
        val absStr = BigDecimal(kotlin.math.abs(minor)).movePointLeft(2).setScale(2).toPlainString()
        if (!signed) return "BDT $absStr"
        val sign = if (minor >= 0L) "+" else "-"
        return "${sign}BDT $absStr"
    }

    private fun truncate(s: String, max: Int): String =
        if (s.length <= max) s else s.take(max - 1) + "."
}
