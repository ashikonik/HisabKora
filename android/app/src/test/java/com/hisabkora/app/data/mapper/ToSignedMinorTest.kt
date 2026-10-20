package com.hisabkora.app.data.mapper

import com.hisabkora.app.domain.model.TransactionKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal

class ToSignedMinorTest {

    @Test
    fun `income is positive minor, expense is negative`() {
        val amount = BigDecimal("100.00")
        assertEquals(10_000L, toSignedMinor(amount, TransactionKind.INCOME))
        assertEquals(-10_000L, toSignedMinor(amount, TransactionKind.EXPENSE))
    }

    @Test
    fun `rounds half up not truncate`() {
        // 12.345 taka must round to 12.35, not drop to 12.34.
        val result = toSignedMinor(BigDecimal("12.345"), TransactionKind.EXPENSE)
        assertEquals(-1_235L, result)
    }

    @Test
    fun `sub-paisa precision rounds to nearest paisa`() {
        // amountMinor is in PAISA: 1 taka = 100 paisa, so 1 paisa = 1 minor unit.
        // 0.005 taka = 0.5 paisa → HALF_UP rounds to 1 paisa.
        // 0.004 taka = 0.4 paisa → rounds down to 0 paisa.
        assertEquals(1L, toSignedMinor(BigDecimal("0.005"), TransactionKind.INCOME))
        assertEquals(0L, toSignedMinor(BigDecimal("0.004"), TransactionKind.INCOME))
    }
}