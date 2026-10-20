package com.hisabkora.app.presentation.util

import com.hisabkora.app.domain.model.TransactionKind
import org.junit.Assert.assertEquals
import org.junit.Test

class MoneyTest {

    @Test
    fun `formats positive minor units with symbol and grouping`() {
        assertEquals("৳1,234.56", Money.format(123_456L))
    }

    @Test
    fun `formats zero`() {
        assertEquals("৳0.00", Money.format(0L))
    }

    @Test
    fun `uses true minus sign for negative balance`() {
        // Avoid the ASCII hyphen — U+2212 is what users see in modern typefaces.
        assertEquals("−৳1,234.56", Money.format(-123_456L))
    }

    @Test
    fun `keeps two decimals even for whole amounts`() {
        assertEquals("৳5.00", Money.format(500L))
    }

    @Test
    fun `formatSignedByKind adds plus for income minus for expense`() {
        assertEquals(
            "+৳250.00",
            Money.formatSignedByKind(minor = 25_000L, kind = TransactionKind.INCOME),
        )
        assertEquals(
            "−৳250.00",
            Money.formatSignedByKind(minor = 25_000L, kind = TransactionKind.EXPENSE),
        )
    }

    @Test
    fun `formatSignedByKind ignores negative input — sign comes from kind`() {
        // Defensive: if a caller ever passed the signed amountMinor value,
        // we still render the magnitude with the explicit sign.
        assertEquals(
            "+৳50.00",
            Money.formatSignedByKind(minor = -5_000L, kind = TransactionKind.INCOME),
        )
    }
}