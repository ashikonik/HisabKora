package com.hisabkora.app.domain.export

import com.hisabkora.app.domain.analytics.MonthlyAnalyticsSummary
import com.hisabkora.app.domain.model.TransactionKind
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Generates a pure OpenXML (.xlsx) workbook in memory using only the JDK
 * [ZipOutputStream] so zero external spreadsheet dependencies are needed.
 */
object XlsxExportGenerator {

    private sealed interface CellVal {
        data class Text(val value: String) : CellVal
        data class Num(val value: String) : CellVal
    }

    fun generateBytes(
        summary: MonthlyAnalyticsSummary,
        zone: ZoneId = ZoneId.systemDefault(),
    ): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            writeEntry(zip, "[Content_Types].xml", contentTypesXml())
            writeEntry(zip, "_rels/.rels", rootRelsXml())
            writeEntry(zip, "xl/workbook.xml", workbookXml())
            writeEntry(zip, "xl/_rels/workbook.xml.rels", workbookRelsXml())
            writeEntry(zip, "xl/styles.xml", stylesXml())
            writeEntry(zip, "xl/worksheets/sheet1.xml", summarySheetXml(summary))
            writeEntry(zip, "xl/worksheets/sheet2.xml", transactionsSheetXml(summary, zone))
        }
        return out.toByteArray()
    }

    private fun writeEntry(zip: ZipOutputStream, name: String, xml: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(xml.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun summarySheetXml(summary: MonthlyAnalyticsSummary): String {
        val monthLabel = summary.month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US))
        val rows = mutableListOf<List<CellVal>>()
        rows += listOf(CellVal.Text("HisabKora Monthly Report"), CellVal.Text(monthLabel))
        rows += listOf(CellVal.Text("Metric"), CellVal.Text("Amount (BDT)"))
        rows += listOf(CellVal.Text("Total Income"), CellVal.Num(minorToDecimalString(summary.totalIncomeMinor)))
        rows += listOf(CellVal.Text("Total Expense"), CellVal.Num(minorToDecimalString(summary.totalExpenseMinor)))
        rows += listOf(CellVal.Text("Net Balance"), CellVal.Num(minorToDecimalString(summary.netMinor)))
        rows.add(emptyList())
        rows += listOf(
            CellVal.Text("Category"),
            CellVal.Text("Expense (BDT)"),
            CellVal.Text("Transactions"),
            CellVal.Text("Share (%)"),
        )
        for (item in summary.categoryBreakdown) {
            rows += listOf(
                CellVal.Text(item.category.label),
                CellVal.Num(minorToDecimalString(item.amountMinor)),
                CellVal.Num(item.count.toString()),
                CellVal.Num(String.format(Locale.US, "%.1f", item.share * 100f)),
            )
        }
        return buildSheetXml(rows, boldRowIndices = setOf(1, 2, 7))
    }

    private fun transactionsSheetXml(
        summary: MonthlyAnalyticsSummary,
        zone: ZoneId,
    ): String {
        val dateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)
        val rows = mutableListOf<List<CellVal>>()
        rows += listOf(
            CellVal.Text("Date"),
            CellVal.Text("Kind"),
            CellVal.Text("Category"),
            CellVal.Text("Account"),
            CellVal.Text("Merchant"),
            CellVal.Text("Amount (BDT)"),
            CellVal.Text("Fee (BDT)"),
            CellVal.Text("TxnID"),
            CellVal.Text("Source"),
            CellVal.Text("Note"),
        )
        for (tx in summary.transactions) {
            val signedMinor = if (tx.kind == TransactionKind.INCOME) tx.amountMinor else -tx.amountMinor
            rows += listOf(
                CellVal.Text(tx.occurredAt.atZone(zone).format(dateFmt)),
                CellVal.Text(tx.kind.name),
                CellVal.Text(tx.category.label),
                CellVal.Text(tx.accountTag.label),
                CellVal.Text(tx.merchant),
                CellVal.Num(minorToDecimalString(signedMinor)),
                CellVal.Num(minorToDecimalString(tx.feeMinor)),
                CellVal.Text(tx.txnId.orEmpty()),
                CellVal.Text(tx.source.name),
                CellVal.Text(tx.note.orEmpty()),
            )
        }
        return buildSheetXml(rows, boldRowIndices = setOf(1))
    }

    private fun buildSheetXml(
        rows: List<List<CellVal>>,
        boldRowIndices: Set<Int>,
    ): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.append("<sheetData>")
        rows.forEachIndexed { idx, row ->
            val rowNum = idx + 1
            if (row.isEmpty()) {
                sb.append("<row r=\"").append(rowNum).append("\"/>")
            } else {
                sb.append("<row r=\"").append(rowNum).append("\">")
                val style = if (rowNum in boldRowIndices) " s=\"1\"" else ""
                row.forEachIndexed { colIdx, cell ->
                    val ref = "${colLetter(colIdx)}$rowNum"
                    when (cell) {
                        is CellVal.Text -> sb.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"")
                            .append(style).append("><is><t>")
                            .append(escapeXml(cell.value))
                            .append("</t></is></c>")
                        is CellVal.Num -> sb.append("<c r=\"").append(ref).append("\"")
                            .append(style).append("><v>")
                            .append(cell.value)
                            .append("</v></c>")
                    }
                }
                sb.append("</row>")
            }
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    private fun colLetter(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.append(('A'.code + (n % 26)).toChar())
            n = (n / 26) - 1
        }
        return sb.reverse().toString()
    }

    private fun minorToDecimalString(minor: Long): String =
        BigDecimal(minor).movePointLeft(2).toPlainString()

    private fun escapeXml(input: String): String {
        val cleaned = buildString(input.length) {
            for (ch in input) {
                val code = ch.code
                val valid = code == 0x09 || code == 0x0A || code == 0x0D || code >= 0x20
                if (valid) append(ch)
            }
        }
        return cleaned
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }

    private fun contentTypesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
</Types>"""

    private fun rootRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

    private fun workbookXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="Summary" sheetId="1" r:id="rId1"/>
    <sheet name="Transactions" sheetId="2" r:id="rId2"/>
  </sheets>
</workbook>"""

    private fun workbookRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
  <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

    private fun stylesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="2">
    <font><sz val="11"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><name val="Calibri"/></font>
  </fonts>
  <fills count="2">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
  </fills>
  <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="2">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>
  </cellXfs>
</styleSheet>"""
}
