package com.hisabkora.app.presentation.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisabkora.app.data.db.PendingSmsReviewDao
import com.hisabkora.app.data.db.PendingSmsReviewEntity
import com.hisabkora.app.domain.category.CategoryRuleRepository
import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.model.TransactionSource
import com.hisabkora.app.domain.repo.TransactionRepository
import com.hisabkora.app.domain.sms.DuplicateMatchFinder
import com.hisabkora.app.domain.sms.DuplicatePair
import com.hisabkora.app.domain.sms.InboxImportSummary
import com.hisabkora.app.domain.sms.SmsCaptureCapability
import com.hisabkora.app.sync.SyncScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.Instant
import javax.inject.Inject

data class NeedsReviewUiState(
    val smsSupported: Boolean = false,
    val supportsInboxImport: Boolean = false,
    val isScanningInbox: Boolean = false,
    val lastImportSummary: InboxImportSummary? = null,
    val importCardDismissed: Boolean = false,
    val pendingSms: List<PendingSmsReviewEntity> = emptyList(),
    val duplicatePairs: List<DuplicatePair> = emptyList(),
    val transactionsNeedingReview: List<Transaction> = emptyList(),
    val statusMessage: String? = null,
) {
    val totalActionableCount: Int
        get() = pendingSms.size + duplicatePairs.size + transactionsNeedingReview.size
}

private data class ReviewLocalUi(
    val isScanningInbox: Boolean = false,
    val lastImportSummary: InboxImportSummary? = null,
    val importCardDismissed: Boolean = false,
    val dismissedDuplicateKeys: Set<String> = emptySet(),
    val statusMessage: String? = null,
)

@HiltViewModel
class NeedsReviewViewModel @Inject constructor(
    private val repo: TransactionRepository,
    private val categoryRules: CategoryRuleRepository,
    private val pendingReviewDao: PendingSmsReviewDao,
    private val smsCapture: SmsCaptureCapability,
    private val syncScheduler: SyncScheduler,
) : ViewModel() {

    private val localUi = MutableStateFlow(ReviewLocalUi())

    val state: StateFlow<NeedsReviewUiState> = combine(
        repo.observeAll(),
        pendingReviewDao.observePending(),
        localUi,
    ) { transactions, pendingSms, ui ->
        val rawDuplicates = DuplicateMatchFinder.findPairs(transactions)
        val filteredDuplicates = rawDuplicates.filter { pair ->
            pairKey(pair) !in ui.dismissedDuplicateKeys
        }
        val uncategorisedOrFlagged = transactions.filter { tx ->
            tx.needsReview || tx.category == TransactionCategory.UNCATEGORISED
        }
        NeedsReviewUiState(
            smsSupported = smsCapture.isSmsCaptureSupported,
            supportsInboxImport = smsCapture.supportsInboxImport,
            isScanningInbox = ui.isScanningInbox,
            lastImportSummary = ui.lastImportSummary,
            importCardDismissed = ui.importCardDismissed,
            pendingSms = pendingSms,
            duplicatePairs = filteredDuplicates,
            transactionsNeedingReview = uncategorisedOrFlagged,
            statusMessage = ui.statusMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = NeedsReviewUiState(
            smsSupported = smsCapture.isSmsCaptureSupported,
            supportsInboxImport = smsCapture.supportsInboxImport,
        ),
    )

    fun scanInbox(sinceDays: Int = 30) {
        if (!smsCapture.supportsInboxImport || localUi.value.isScanningInbox) return
        localUi.update { it.copy(isScanningInbox = true, statusMessage = null) }
        viewModelScope.launch {
            val summary = smsCapture.scanInbox(sinceDays)
            val status = summary.errorMessage
                ?: "Scanned ${summary.scanned} SMS · Imported ${summary.imported}, queued ${summary.queuedForReview}, skipped ${summary.duplicatesSkipped} duplicates"
            localUi.update {
                it.copy(
                    isScanningInbox = false,
                    lastImportSummary = summary,
                    statusMessage = status,
                )
            }
        }
    }

    fun dismissImportCard() = localUi.update { it.copy(importCardDismissed = true) }

    fun clearStatusMessage() = localUi.update { it.copy(statusMessage = null) }

    fun dismissPendingSms(id: String) {
        viewModelScope.launch {
            pendingReviewDao.updateStatus(id, "DISMISSED")
        }
    }

    fun convertPendingSms(
        reviewId: String,
        kind: TransactionKind,
        amountText: String,
        merchant: String,
        category: TransactionCategory,
        accountTag: AccountTag,
        occurredAtMillis: Long,
        note: String?,
    ) {
        val amount = runCatching { BigDecimal(amountText.trim()) }.getOrNull()
        val trimmedMerchant = merchant.trim()
        if (amount == null || amount.signum() <= 0 || trimmedMerchant.isEmpty()) {
            localUi.update { it.copy(statusMessage = "Enter a valid positive amount and merchant") }
            return
        }
        viewModelScope.launch {
            val res = repo.add(
                kind = kind,
                amount = amount,
                merchant = trimmedMerchant,
                note = note,
                occurredAt = Instant.ofEpochMilli(occurredAtMillis),
                source = TransactionSource.SMS,
                category = category,
                accountTag = accountTag,
                needsReview = false,
            )
            res.onSuccess {
                pendingReviewDao.updateStatus(reviewId, "RESOLVED")
                syncScheduler.enqueueNow()
                localUi.update { it.copy(statusMessage = "Saved $trimmedMerchant") }
            }.onFailure {
                localUi.update { it.copy(statusMessage = "Could not save transaction") }
            }
        }
    }

    fun mergeDuplicate(pair: DuplicatePair) {
        viewModelScope.launch {
            val receipt = pair.receiptTransaction
            val notePart = buildString {
                if (receipt.merchant.isNotBlank()) append("Receipt: ${receipt.merchant}")
                if (!receipt.note.isNullOrBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(receipt.note)
                }
            }.takeIf { it.isNotBlank() }

            val res = repo.attachReceiptAndMerge(
                targetSmsTransactionId = pair.smsTransaction.id,
                receiptPath = receipt.receiptPath,
                merchantOverride = receipt.merchant.takeIf { it.isNotBlank() },
                categoryOverride = receipt.category.takeIf { it != TransactionCategory.UNCATEGORISED },
                noteAddition = notePart,
                duplicateTransactionIdToRemove = receipt.id,
            )
            res.onSuccess {
                syncScheduler.enqueueNow()
                localUi.update { it.copy(statusMessage = "Merged receipt with SMS transaction") }
            }.onFailure {
                localUi.update { it.copy(statusMessage = "Merge failed") }
            }
        }
    }

    fun dismissDuplicate(pair: DuplicatePair) {
        localUi.update {
            it.copy(dismissedDuplicateKeys = it.dismissedDuplicateKeys + pairKey(pair))
        }
    }

    fun assignCategory(
        transaction: Transaction,
        category: TransactionCategory,
        rememberForMerchant: Boolean,
    ) {
        viewModelScope.launch {
            val res = repo.update(
                id = transaction.id,
                kind = transaction.kind,
                amount = BigDecimal(transaction.amountMinor).movePointLeft(2),
                merchant = transaction.merchant,
                note = transaction.note,
                occurredAt = transaction.occurredAt,
                category = category,
                accountTag = transaction.accountTag,
                needsReview = false,
                receiptPath = transaction.receiptPath,
            )
            if (res.isSuccess) {
                if (rememberForMerchant && category != TransactionCategory.UNCATEGORISED) {
                    categoryRules.saveRule(transaction.merchant, category)
                }
                syncScheduler.enqueueNow()
                localUi.update { it.copy(statusMessage = "Categorised ${transaction.merchant} as ${category.label}") }
            }
        }
    }

    private fun pairKey(pair: DuplicatePair): String =
        "${pair.smsTransaction.id}|${pair.receiptTransaction.id}"
}
