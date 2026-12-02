package com.hisabkora.app.domain.sms

import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.model.TransactionSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.UUID

class DuplicateMatchFinderTest {

    private val baseTime = Instant.parse("2026-02-15T10:00:00Z")

    @Test
    fun `matches SMS and OCR transactions with matching kind, amount, and close timestamp`() {
        val sms = tx(
            merchant = "Shwapno",
            amountMinor = 45_000L,
            source = TransactionSource.SMS,
            occurredAt = baseTime,
        )
        val ocr = tx(
            merchant = "SHWAPNO SUPER SHOP",
            amountMinor = 45_000L,
            source = TransactionSource.OCR,
            occurredAt = baseTime.plusSeconds(3_600),
            receiptPath = "/tmp/receipt.jpg",
        )

        val pairs = DuplicateMatchFinder.findPairs(listOf(sms, ocr))
        assertEquals(1, pairs.size)
        assertEquals(sms.id, pairs.first().smsTransaction.id)
        assertEquals(ocr.id, pairs.first().receiptTransaction.id)
    }

    @Test
    fun `skips already-merged SMS transactions and pairs more than 24h apart`() {
        val alreadyMergedSms = tx(
            merchant = "Shwapno",
            amountMinor = 45_000L,
            source = TransactionSource.SMS,
            occurredAt = baseTime,
            receiptPath = "/tmp/already.jpg",
        )
        val oldSms = tx(
            merchant = "Shwapno",
            amountMinor = 45_000L,
            source = TransactionSource.SMS,
            occurredAt = baseTime.minusSeconds(36 * 3600L),
        )
        val ocr = tx(
            merchant = "SHWAPNO",
            amountMinor = 45_000L,
            source = TransactionSource.OCR,
            occurredAt = baseTime,
        )

        val pairs = DuplicateMatchFinder.findPairs(listOf(alreadyMergedSms, oldSms, ocr))
        assertTrue(pairs.isEmpty())
    }

    private fun tx(
        merchant: String,
        amountMinor: Long,
        source: TransactionSource,
        occurredAt: Instant,
        receiptPath: String? = null,
    ): Transaction = Transaction(
        id = UUID.randomUUID(),
        kind = TransactionKind.EXPENSE,
        amountMinor = amountMinor,
        currency = "BDT",
        merchant = merchant,
        note = null,
        occurredAt = occurredAt,
        source = source,
        category = TransactionCategory.SHOPPING,
        accountTag = AccountTag.BKASH,
        receiptPath = receiptPath,
    )
}
