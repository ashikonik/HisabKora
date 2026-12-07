package com.hisabkora.app.presentation.util

import com.hisabkora.app.domain.model.TransactionKind
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Formats minor units (paisa) for display.
 *
 * Kept out of the data layer on purpose — this is presentation logic, and the
 * domain model should never depend on "how the UI shows money". Slice 5
 * localises this for Bengali numerals (৳০০০); the seam is here.
 */
object Money {

    /** BDT symbol. Bengali users read both "৳" and "Tk". */
    const val SYMBOL = "৳"

    private val groupingFormat: DecimalFormat
        get() = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))

    /**
     * Formats a signed minor-unit value for display.
     * e.g. 12345 → "৳123.45"; -12345 → "−৳123.45" (true minus, U+2212).
     */
    fun format(minor: Long): String {
        val magnitude = BigDecimal.valueOf(minor)
            .abs()
            .movePointLeft(2)
            .setScale(2, RoundingMode.HALF_UP)
        val prefix = if (minor < 0) "−" else ""
        return "$prefix$SYMBOL${groupingFormat.format(magnitude)}"
    }

    /**
     * Formats the magnitude with an explicit sign for list rows, so income
     * reads "+৳500.00" and expense "−৳250.00". The sign carries the meaning
     * faster than colour alone, which matters for accessibility and for
     * users who cannot rely on red/green.
     */
    fun formatSignedByKind(minor: Long, kind: TransactionKind): String {
        val sign = if (kind == TransactionKind.INCOME) "+" else "−"
        val magnitude = BigDecimal.valueOf(minor)
            .abs()
            .movePointLeft(2)
            .setScale(2, RoundingMode.HALF_UP)
        return "$sign$SYMBOL${groupingFormat.format(magnitude)}"
    }
}