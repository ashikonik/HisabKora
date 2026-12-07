package com.hisabkora.app.domain.accounts

import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.model.TransactionSource
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.util.UUID

class AccountsBalanceCalculatorTest {

    @Test
    fun `derives wallet balance from latest SMS reportedBalanceMinor plus newer manual entries`() {
        val txns = listOf(
            Transaction(
                id = UUID.randomUUID(),
                kind = TransactionKind.EXPENSE,
                amountMinor = 50_000L,
                currency = "BDT",
                merchant = "bKash Payment",
                note = null,
                occurredAt = Instant.parse("2026-10-10T10:00:00Z"),
                source = TransactionSource.SMS,
                accountTag = AccountTag.BKASH,
                reportedBalanceMinor = 500_000L,
            ),
            Transaction(
                id = UUID.randomUUID(),
                kind = TransactionKind.EXPENSE,
                amountMinor = 10_000L,
                currency = "BDT",
                merchant = "Older SMS",
                note = null,
                occurredAt = Instant.parse("2026-10-09T10:00:00Z"),
                source = TransactionSource.SMS,
                accountTag = AccountTag.BKASH,
                reportedBalanceMinor = 900_000L,
            ),
            Transaction(
                id = UUID.randomUUID(),
                kind = TransactionKind.EXPENSE,
                amountMinor = 25_000L,
                currency = "BDT",
                merchant = "Manual bKash adjustment",
                note = null,
                occurredAt = Instant.parse("2026-10-10T12:00:00Z"),
                source = TransactionSource.MANUAL,
                accountTag = AccountTag.BKASH,
            ),
            Transaction(
                id = UUID.randomUUID(),
                kind = TransactionKind.INCOME,
                amountMinor = 100_000L,
                currency = "BDT",
                merchant = "Cash In Hand",
                note = null,
                occurredAt = Instant.parse("2026-10-10T09:00:00Z"),
                source = TransactionSource.MANUAL,
                accountTag = AccountTag.CASH,
            ),
        )

        val summary = AccountsBalanceCalculator.compute(txns)
        val bkash = summary.accounts.first { it.accountTag == AccountTag.BKASH }
        val cash = summary.accounts.first { it.accountTag == AccountTag.CASH }

        assertEquals(475_000L, bkash.balanceMinor)
        assertEquals(100_000L, cash.balanceMinor)
        assertEquals(575_000L, summary.combinedBalanceMinor)
    }

    @Test
    fun `includes post-anchor SMS without balance, exact timestamp deltas, and fee deductions`() {
        val anchorTime = Instant.parse("2026-10-10T10:00:00Z")
        val txns = listOf(
            Transaction(
                id = UUID.randomUUID(),
                kind = TransactionKind.EXPENSE,
                amountMinor = 50_000L,
                currency = "BDT",
                merchant = "bKash Anchor",
                note = null,
                occurredAt = anchorTime,
                source = TransactionSource.SMS,
                accountTag = AccountTag.BKASH,
                reportedBalanceMinor = 500_000L,
            ),
            // Newer SMS lacking reportedBalanceMinor must still be deducted along with feeMinor
            Transaction(
                id = UUID.randomUUID(),
                kind = TransactionKind.EXPENSE,
                amountMinor = 20_000L,
                feeMinor = 500L,
                currency = "BDT",
                merchant = "bKash Fee SMS",
                note = null,
                occurredAt = anchorTime.plusSeconds(3600),
                source = TransactionSource.SMS,
                accountTag = AccountTag.BKASH,
                reportedBalanceMinor = null,
            ),
            // Manual entry at the exact same timestamp as anchor must also be counted
            Transaction(
                id = UUID.randomUUID(),
                kind = TransactionKind.EXPENSE,
                amountMinor = 10_000L,
                currency = "BDT",
                merchant = "Same instant fee",
                note = null,
                occurredAt = anchorTime,
                source = TransactionSource.MANUAL,
                accountTag = AccountTag.BKASH,
            ),
        )

        val bkash = AccountsBalanceCalculator.compute(txns).accounts.first { it.accountTag == AccountTag.BKASH }
        // 500,000 - (20,000 + 500) - 10,000 = 469,500
        assertEquals(469_500L, bkash.balanceMinor)
        assertEquals(anchorTime.plusSeconds(3600), bkash.updatedAt)
    }
}
