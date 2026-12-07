package com.hisabkora.app.domain.sms

import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.model.TransactionSource
import java.math.BigInteger
import java.time.Duration
import java.time.Instant
import kotlin.math.abs

data class DuplicatePair(
    val smsTransaction: Transaction,
    val receiptTransaction: Transaction,
)

/**
 * Finds likely duplicate pairs where an SMS entry and an OCR/receipt entry
 * share the same kind, closely matching amount, and close timestamp (<= 24h)
 * and haven't been merged with a receipt photo yet.
 */
object DuplicateMatchFinder {

    private val maxWindow: Duration = Duration.ofHours(24)

    fun findPairs(transactions: List<Transaction>): List<DuplicatePair> {
        val smsRows = transactions.filter {
            it.source == TransactionSource.SMS && it.receiptPath.isNullOrBlank()
        }
        val ocrRows = transactions.filter {
            it.source == TransactionSource.OCR
        }
        if (smsRows.isEmpty() || ocrRows.isEmpty()) return emptyList()

        val paired = mutableListOf<DuplicatePair>()
        val usedSmsIds = HashSet<java.util.UUID>()

        for (ocr in ocrRows) {
            val bestSms = smsRows
                .filter { sms ->
                    sms.id !in usedSmsIds &&
                        isDuplicateCandidate(
                            sms = sms,
                            targetKind = ocr.kind,
                            targetAmountMinor = ocr.amountMinor,
                            targetOccurredAt = ocr.occurredAt,
                        )
                }
                .minByOrNull { sms ->
                    abs(sms.amountMinor - ocr.amountMinor) * 1000L +
                        abs(Duration.between(sms.occurredAt, ocr.occurredAt).toMinutes())
                }
            if (bestSms != null) {
                usedSmsIds.add(bestSms.id)
                paired += DuplicatePair(smsTransaction = bestSms, receiptTransaction = ocr)
            }
        }
        return paired
    }

    fun findBestCandidate(
        transactions: List<Transaction>,
        targetKind: TransactionKind,
        targetAmountMinor: Long,
        targetOccurredAt: Instant,
    ): Transaction? = transactions
        .filter { sms ->
            sms.source == TransactionSource.SMS &&
                sms.receiptPath.isNullOrBlank() &&
                isDuplicateCandidate(sms, targetKind, targetAmountMinor, targetOccurredAt)
        }
        .minByOrNull { sms ->
            abs(sms.amountMinor - targetAmountMinor) * 1000L +
                abs(Duration.between(sms.occurredAt, targetOccurredAt).toMinutes())
        }

    internal fun isDuplicateCandidate(
        sms: Transaction,
        targetKind: TransactionKind,
        targetAmountMinor: Long,
        targetOccurredAt: Instant,
    ): Boolean {
        if (sms.kind != targetKind) return false
        if (!amountsClose(sms.amountMinor, targetAmountMinor)) return false
        val minutesDiff = abs(Duration.between(sms.occurredAt, targetOccurredAt).toMinutes())
        return minutesDiff <= maxWindow.toMinutes()
    }

    internal fun amountsClose(a: Long, b: Long): Boolean {
        if (a == b) return true
        val max = maxOf(a, b)
        if (max <= 0L) return false
        val diff = BigInteger.valueOf(a).subtract(BigInteger.valueOf(b)).abs()
        return diff.multiply(BigInteger.valueOf(100)) <= BigInteger.valueOf(max) // within 1%
    }
}
