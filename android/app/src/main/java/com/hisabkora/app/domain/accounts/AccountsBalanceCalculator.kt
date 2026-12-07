package com.hisabkora.app.domain.accounts

import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.model.TransactionSource
import java.time.Instant

data class AccountBalance(
    val accountTag: AccountTag,
    val balanceMinor: Long,
    val sourceLabel: String,
    val updatedAt: Instant?,
    val transactionCount: Int,
)

data class AccountsSummary(
    val accounts: List<AccountBalance>,
    val combinedBalanceMinor: Long,
)

/**
 * Derives per-wallet/card balances from the latest SMS `reportedBalanceMinor`
 * (plus any newer ledger deltas for that account), and pocket cash strictly
 * from manual/OCR ledger entries (WBS 3.5).
 */
object AccountsBalanceCalculator {

    private val displayOrder = listOf(
        AccountTag.BKASH,
        AccountTag.NAGAD,
        AccountTag.ROCKET,
        AccountTag.UPAY,
        AccountTag.BANK,
        AccountTag.CASH,
    )

    fun compute(transactions: List<Transaction>): AccountsSummary {
        val grouped = transactions.groupBy { it.accountTag }
        val balances = mutableListOf<AccountBalance>()

        for (tag in displayOrder) {
            balances += computeSingle(tag, grouped[tag].orEmpty())
        }
        val otherTxns = grouped[AccountTag.OTHER].orEmpty()
        if (otherTxns.isNotEmpty()) {
            balances += computeSingle(AccountTag.OTHER, otherTxns)
        }

        return AccountsSummary(
            accounts = balances,
            combinedBalanceMinor = balances.sumOf { it.balanceMinor },
        )
    }

    private fun computeSingle(tag: AccountTag, rows: List<Transaction>): AccountBalance {
        if (rows.isEmpty()) {
            return AccountBalance(
                accountTag = tag,
                balanceMinor = 0L,
                sourceLabel = if (tag == AccountTag.CASH) "From manual entries" else "No activity yet",
                updatedAt = null,
                transactionCount = 0,
            )
        }

        if (tag == AccountTag.CASH) {
            val cashLabel = if (rows.all { it.source == TransactionSource.MANUAL }) {
                "From manual entries"
            } else {
                "From cash ledger"
            }
            return AccountBalance(
                accountTag = tag,
                balanceMinor = rows.sumOf { signedNetOfFeeMinor(it) },
                sourceLabel = cashLabel,
                updatedAt = rows.maxOf { it.occurredAt },
                transactionCount = rows.size,
            )
        }

        val latestSmsWithBalance = rows
            .filter { it.source == TransactionSource.SMS && it.reportedBalanceMinor != null }
            .maxWithOrNull(compareBy<Transaction> { it.occurredAt }.thenBy { it.updatedAt })

        if (latestSmsWithBalance != null) {
            val anchorTime = latestSmsWithBalance.occurredAt
            val postAnchorRows = rows.filter { row ->
                row.id != latestSmsWithBalance.id &&
                    !row.occurredAt.isBefore(anchorTime) &&
                    when {
                        row.source != TransactionSource.SMS -> true
                        row.reportedBalanceMinor == null && row.occurredAt.isAfter(anchorTime) -> true
                        row.reportedBalanceMinor == null && row.occurredAt == anchorTime ->
                            row.updatedAt.isAfter(latestSmsWithBalance.updatedAt)
                        else -> false
                    }
            }
            val newerDelta = postAnchorRows.sumOf { signedNetOfFeeMinor(it) }
            val latestActivity = (listOf(anchorTime) + postAnchorRows.map { it.occurredAt }).max()
            return AccountBalance(
                accountTag = tag,
                balanceMinor = latestSmsWithBalance.reportedBalanceMinor!! + newerDelta,
                sourceLabel = "From latest SMS",
                updatedAt = latestActivity,
                transactionCount = rows.size,
            )
        }

        return AccountBalance(
            accountTag = tag,
            balanceMinor = rows.sumOf { signedNetOfFeeMinor(it) },
            sourceLabel = "From ledger entries",
            updatedAt = rows.maxOf { it.occurredAt },
            transactionCount = rows.size,
        )
    }

    internal fun signedNetOfFeeMinor(tx: Transaction): Long {
        val magnitude = if (tx.amountMinor == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(tx.amountMinor)
        val fee = tx.feeMinor.coerceAtLeast(0L)
        return if (tx.kind == TransactionKind.INCOME) magnitude - fee else -(magnitude + fee)
    }
}
