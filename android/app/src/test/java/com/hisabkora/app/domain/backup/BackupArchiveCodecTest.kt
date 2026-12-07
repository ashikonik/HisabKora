package com.hisabkora.app.domain.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupArchiveCodecTest {

    @Test
    fun `seals and opens end-to-end encrypted archive roundtrip without leaking plaintext`() {
        val secretPhrase = "dhaka-ledger-99"
        val payload = BackupPayload(
            exportedAtMillis = 1_760_000_000_000L,
            transactions = listOf(
                BackupTransactionDto(
                    id = "11111111-1111-1111-1111-111111111111",
                    kind = "EXPENSE",
                    amountMinor = 45_000L,
                    currency = "BDT",
                    merchant = "Shwapno Gulshan",
                    note = "Groceries",
                    occurredAtMillis = 1_759_999_000_000L,
                    source = "SMS",
                    category = "SHOPPING",
                    accountTag = "BKASH",
                    txnId = "9AB12CD34E",
                    feeMinor = 500L,
                    reportedBalanceMinor = 250_000L,
                    needsReview = false,
                    receiptPath = null,
                    updatedAtMillis = 1_759_999_000_000L,
                ),
            ),
            categoryRules = listOf(
                BackupRuleDto(
                    merchantKey = "shwapno gulshan",
                    displayMerchant = "Shwapno Gulshan",
                    category = "SHOPPING",
                    updatedAtMillis = 1_759_999_000_000L,
                ),
            ),
        )

        val sealed = BackupArchiveCodec.seal(payload, secretPhrase, iterations = 2_000)
        assertTrue(sealed.isSuccess)
        val archiveBytes = sealed.getOrThrow()
        val archiveText = archiveBytes.toString(Charsets.UTF_8)

        // Envelope metadata is readable, but transaction contents must be encrypted.
        assertTrue(archiveText.contains(EncryptedBackupEnvelope.FORMAT_V1))
        assertFalse(archiveText.contains("Shwapno Gulshan"))
        assertFalse(archiveText.contains("9AB12CD34E"))

        val opened = BackupArchiveCodec.open(archiveBytes, secretPhrase)
        assertTrue(opened.isSuccess)
        assertEquals(payload, opened.getOrThrow())
    }

    @Test
    fun `rejects wrong passphrase and short passphrases`() {
        val payload = BackupPayload(
            exportedAtMillis = 1_760_000_000_000L,
            transactions = emptyList(),
            categoryRules = emptyList(),
        )
        assertTrue(BackupArchiveCodec.seal(payload, "short", iterations = 2_000).isFailure)

        val archiveBytes = BackupArchiveCodec.seal(payload, "correct-phrase-123", iterations = 2_000).getOrThrow()
        val wrongOpen = BackupArchiveCodec.open(archiveBytes, "wrong-phrase-456")
        assertTrue(wrongOpen.isFailure)

        // Reject unsupported KDF / out-of-range iterations
        val tamperedKdf = archiveBytes.toString(Charsets.UTF_8)
            .replace("PBKDF2WithHmacSHA256", "WeakKDF")
            .toByteArray(Charsets.UTF_8)
        assertTrue(BackupArchiveCodec.open(tamperedKdf, "correct-phrase-123").isFailure)
    }
}
