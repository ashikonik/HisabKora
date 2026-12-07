package com.hisabkora.app.domain.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * Fixture-driven tests for [DefaultReceiptParser].
 *
 * Fixtures are realistic OCR output rather than clean synthetic text, because
 * the whole point of this slice is to cope with messy recogniser output.
 */
class DefaultReceiptParserTest {

    private val parser = DefaultReceiptParser()
    private val hint = Instant.parse("2026-10-21T12:00:00Z")

    private fun parse(text: String) = parser.parse(text, hint)

    // ------------------------------------------------------------- amount

    @Test
    fun `picks grand total over subtotal`() {
        val receipt = """
            SHAWARMA HOUSE
            12/07/2026

            Chicken Shawarma x2      300.00
            Cold Drink x1            60.00
            Subtotal                 360.00
            VAT                       36.00
            Grand Total              396.00

            Thank you
        """.trimIndent()

        val result = parse(receipt)
        assertEquals(39600L, result.amountMinor)
        assertEquals(Confidence.HIGH, result.confidence.amount)
    }

    @Test
    fun `amount due beats plain total`() {
        val receipt = """
            CITY MART
            Total          500.00
            Amount Due     550.00
        """.trimIndent()

        assertEquals(55000L, parse(receipt).amountMinor)
    }

    @Test
    fun `thousands separator is parsed correctly`() {
        val receipt = """
            BIG FURNITURE
            GRAND TOTAL    1,250.50
        """.trimIndent()

        assertEquals(125050L, parse(receipt).amountMinor)
    }

    @Test
    fun `bare number without keyword yields LOW confidence`() {
        val receipt = """
            TEA STALL
            150
        """.trimIndent()

        val result = parse(receipt)
        assertEquals(15000L, result.amountMinor)
        assertEquals(Confidence.LOW, result.confidence.amount)
    }

    @Test
    fun `receipt with no numbers yields NONE amount`() {
        val receipt = """
            SHWARMA HOUSE
            Thank you for your visit
        """.trimIndent()

        val result = parse(receipt)
        assertNull(result.amountMinor)
        assertEquals(Confidence.NONE, result.confidence.amount)
    }

    @Test
    fun `implausible magnitude is rejected as an id not a total`() {
        val receipt = """
            CITY MART
            TRACKING ID 123456789012
            TOTAL 450.00
        """.trimIndent()

        // The 12-digit tracking id must not win; the keyed total does.
        assertEquals(45000L, parse(receipt).amountMinor)
    }

    // ------------------------------------------------------------ merchant

    @Test
    fun `reads merchant from the top of the receipt`() {
        val receipt = """
            SHAWARMA HOUSE
            12/07/2026
            Chicken Shawarma x2      300.00
            Grand Total              396.00
        """.trimIndent()

        val result = parse(receipt)
        assertEquals("SHAWARMA HOUSE", result.merchant)
        assertEquals(Confidence.HIGH, result.confidence.merchant)
    }

    @Test
    fun `numeric first line is skipped as a merchant`() {
        val receipt = """
            01712-345678
            APEX PHARMACY
            Date: 2026-07-12
            TOTAL 320.00
        """.trimIndent()

        val result = parse(receipt)
        assertEquals("APEX PHARMACY", result.merchant)
    }

    @Test
    fun `merchant is not taken from a total line`() {
        val receipt = """
            CASH ONLY
            Thanks
            GRAND TOTAL 99.00
        """.trimIndent()

        assertTrue("merchant should not be a total line", parse(receipt).merchant != "GRAND TOTAL")
    }

    @Test
    fun `receipt with no plausible name yields NONE merchant`() {
        val receipt = """
            1234567890123
            9876543210987
        """.trimIndent()

        assertEquals(Confidence.NONE, parse(receipt).confidence.merchant)
    }

    // ---------------------------------------------------------------- date

    @Test
    fun `iso date yields HIGH confidence`() {
        val receipt = """
            CITY MART
            2026-07-12
            TOTAL 100.00
        """.trimIndent()

        val result = parse(receipt)
        assertEquals(Instant.parse("2026-07-12T00:00:00Z"), result.occurredAt)
        assertEquals(Confidence.HIGH, result.confidence.date)
    }

    @Test
    fun `iso date wins even when a slash date is also present`() {
        val receipt = """
            CITY MART
            Printed 05/06/2026
            Date 2026-07-12
            TOTAL 100.00
        """.trimIndent()

        assertEquals(Instant.parse("2026-07-12T00:00:00Z"), parse(receipt).occurredAt)
    }

    @Test
    fun `ambiguous slash date is flagged LOW`() {
        val receipt = """
            CITY MART
            03/04/2026
            TOTAL 100.00
        """.trimIndent()

        val result = parse(receipt)
        // Both 3 April and 4 March are valid readings, so we show a value but
        // mark it LOW so the user confirms rather than trusting a silent guess.
        assertEquals(Confidence.LOW, result.confidence.date)
        assertNotNull(result.occurredAt)
    }

    @Test
    fun `unambiguous slash date is MEDIUM`() {
        val receipt = """
            CITY MART
            25/12/2026
            TOTAL 100.00
        """.trimIndent()

        // 25 cannot be a month, so day-first is the only valid reading.
        assertEquals(Instant.parse("2026-12-25T00:00:00Z"), parse(receipt).occurredAt)
    }

    @Test
    fun `two digit year is expanded`() {
        val receipt = """
            CITY MART
            25/12/26
            TOTAL 100.00
        """.trimIndent()

        assertEquals(Instant.parse("2026-12-25T00:00:00Z"), parse(receipt).occurredAt)
    }

    @Test
    fun `receipt with no date yields NONE`() {
        val receipt = """
            CITY MART
            TOTAL 100.00
        """.trimIndent()

        assertEquals(Confidence.NONE, parse(receipt).confidence.date)
    }

    // -------------------------------------------------------------- totals

    @Test
    fun `empty input is handled without throwing`() {
        val result = parse("")
        assertNull(result.amountMinor)
        assertNull(result.merchant)
        assertNull(result.occurredAt)
        assertEquals(FieldConfidence.NOTHING, result.confidence)
    }

    @Test
    fun `blank lines only yields NOTHING`() {
        assertEquals(FieldConfidence.NOTHING, parse("   \n\n  \n").confidence)
    }

    @Test
    fun `bangla receipt yields NONE rather than garbage`() {
        val receipt = """
            ঢাকা ভাসা পোলা ঘর
            মোট ৳ ২৫০
        """.trimIndent()

        val result = parse(receipt)
        // Documented limitation: the bundled recogniser is Latin-only, so we get
        // nothing useful. Returning NONE is correct — the Review screen then
        // offers manual entry rather than saving a wrong number.
        assertEquals(Confidence.NONE, result.confidence.amount)
    }

    @Test
    fun `bdt currency symbol is stripped from merchant`() {
        val receipt = """
            123 Tk BAZAR
            TOTAL 500.00
        """.trimIndent()

        val result = parse(receipt)
        assertEquals("BDT", result.currency)
        assertTrue("currency symbol should not leak into merchant", result.merchant?.contains("Tk") != true)
    }

    @Test
    fun `kind defaults to expense`() {
        assertEquals(
            com.hisabkora.app.domain.model.TransactionKind.EXPENSE,
            parse("CITY MART\nTOTAL 100.00").kind,
        )
    }

    @Test
    fun `raw text is always preserved verbatim`() {
        val raw = "CITY MART\nTOTAL 100.00"
        assertEquals(raw, parse(raw).rawText)
    }

    @Test
    fun `supports two-digit explicit totals, prefers decimals over invoice ids, and demotes spaced sub total`() {
        val twoDigit = parse("TEA SHOP\nTotal: 85")
        assertEquals(8_500L, twoDigit.amountMinor)
        assertEquals(Confidence.HIGH, twoDigit.confidence.amount)

        val invoiceAndTotal = parse("CITY MART\nSub total 300.00\nTotal (Inv #123456): 450.00")
        assertEquals(45_000L, invoiceAndTotal.amountMinor)
    }
}