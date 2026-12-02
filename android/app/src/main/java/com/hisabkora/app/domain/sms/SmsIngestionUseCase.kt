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
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SmsIngestionResult {
    data class Ignored(val classification: SenderClassification) : SmsIngestionResult
    data class Imported(val transaction: Transaction) : SmsIngestionResult
    data object DuplicateSkipped : SmsIngestionResult
    data class QueuedForReview(val reviewId: String) : SmsIngestionResult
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
            if (cleanTxnId != null && repo.findByTxnId(cleanTxnId) != null) {
                return SmsIngestionResult.DuplicateSkipped
            }

            val learnedCategory = categoryRules.findCategory(parsed.merchant)
            val category = learnedCategory
                ?: parsed.suggestedCategory
                ?: CategoryResolver.infer(parsed.merchant, parsed.kind, parsed.note)
            val needsReview = category == TransactionCategory.UNCATEGORISED

            val amountDecimal = BigDecimal(parsed.amountMinor).movePointLeft(2)
            val saved = repo.add(
                kind = parsed.kind,
                amount = amountDecimal,
                merchant = parsed.merchant,
                note = parsed.note,
                occurredAt = parsed.occurredAt,
                source = TransactionSource.SMS,
                category = category,
                accountTag = parsed.accountTag,
                txnId = cleanTxnId,
                feeMinor = parsed.feeMinor,
                reportedBalanceMinor = parsed.reportedBalanceMinor,
                needsReview = needsReview,
            ).getOrNull() ?: return SmsIngestionResult.DuplicateSkipped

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
}
