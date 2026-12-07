package com.hisabkora.app.domain.sms

import com.hisabkora.app.data.db.PendingSmsReviewDao
import com.hisabkora.app.data.db.PendingSmsReviewEntity
import com.hisabkora.app.domain.category.CategoryResolver
import com.hisabkora.app.domain.category.CategoryRuleRepository
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionSource
import com.hisabkora.app.domain.repo.TransactionRepository
import java.math.BigDecimal
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SmsIngestionResult {
    data class Ignored(val classification: SenderClassification) : SmsIngestionResult
    data class Imported(val transaction: Transaction) : SmsIngestionResult
    data object DuplicateSkipped : SmsIngestionResult
    data class QueuedForReview(val reviewId: String) : SmsIngestionResult
    data class Failed(val error: Throwable) : SmsIngestionResult
}

@Singleton
class SmsIngestionUseCase @Inject constructor(
    private val repo: TransactionRepository,
    private val categoryRules: CategoryRuleRepository,
    private val pendingReviewDao: PendingSmsReviewDao,
) {

    suspend fun ingest(
        sender: String,
        body: String,
        receivedAt: Instant,
    ): SmsIngestionResult {
        val classification = SenderFilter.classify(sender, body)
        if (classification != SenderClassification.ACCEPT_KNOWN_FINANCIAL &&
            classification != SenderClassification.ACCEPT_FINANCIAL_CANDIDATE
        ) {
            return SmsIngestionResult.Ignored(classification)
        }

        val parsed = SmsParserRegistry.parse(sender, body, receivedAt)
        if (parsed != null) {
            val cleanTxnId = parsed.txnId?.trim()?.takeIf { it.isNotEmpty() }
            // When bank/card SMS lacks a provider TrxID, derive a deterministic
            // fingerprint key so inbox rescans remain idempotent without
            // needing an extra DB column.
            val dedupTxnId = cleanTxnId ?: syntheticFingerprint(
                sender = sender,
                occurredAt = parsed.occurredAt,
                amountMinor = parsed.amountMinor,
                body = body,
            )
            if (repo.findByTxnId(dedupTxnId) != null) {
                return SmsIngestionResult.DuplicateSkipped
            }

            val learnedCategory = categoryRules.findCategory(parsed.merchant)
            val category = learnedCategory
                ?: parsed.suggestedCategory
                ?: CategoryResolver.infer(parsed.merchant, parsed.kind, parsed.note)
            val needsReview = category == TransactionCategory.UNCATEGORISED

            val amountDecimal = BigDecimal(parsed.amountMinor).movePointLeft(2)
            val addResult = repo.add(
                kind = parsed.kind,
                amount = amountDecimal,
                merchant = parsed.merchant,
                note = parsed.note,
                occurredAt = parsed.occurredAt,
                source = TransactionSource.SMS,
                category = category,
                accountTag = parsed.accountTag,
                txnId = dedupTxnId,
                feeMinor = parsed.feeMinor,
                reportedBalanceMinor = parsed.reportedBalanceMinor,
                needsReview = needsReview,
            )
            val saved = addResult.getOrElse { err ->
                if (repo.findByTxnId(dedupTxnId) != null) {
                    return SmsIngestionResult.DuplicateSkipped
                }
                return SmsIngestionResult.Failed(err)
            }

            return SmsIngestionResult.Imported(saved)
        }

        // Passed financial pre-filter but could not be parsed automatically -> queue for review.
        val deterministicId = UUID.nameUUIDFromBytes(
            "${sender.trim()}|${receivedAt.toEpochMilli()}|${body.trim()}".toByteArray(Charsets.UTF_8),
        ).toString()
        val existing = pendingReviewDao.getById(deterministicId)
        if (existing != null) {
            return SmsIngestionResult.DuplicateSkipped
        }
        pendingReviewDao.insertIfAbsent(
            PendingSmsReviewEntity(
                id = deterministicId,
                sender = sender.trim(),
                rawBody = body.trim(),
                receivedAtMillis = receivedAt.toEpochMilli(),
                status = "PENDING",
            ),
        )
        return SmsIngestionResult.QueuedForReview(deterministicId)
    }

    private fun syntheticFingerprint(
        sender: String,
        occurredAt: Instant,
        amountMinor: Long,
        body: String,
    ): String {
        val localDay = occurredAt.atZone(SmsAmountParser.DHAKA_ZONE).toLocalDate()
        val raw = "${SenderFilter.normalizeSender(sender)}|$localDay|$amountMinor|${body.trim()}"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }
        return "NOSIG-$digest"
    }
}
