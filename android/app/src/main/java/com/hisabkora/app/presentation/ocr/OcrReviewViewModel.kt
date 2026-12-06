package com.hisabkora.app.presentation.ocr

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisabkora.app.domain.category.CategoryResolver
import com.hisabkora.app.domain.category.CategoryRuleRepository
import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionSource
import com.hisabkora.app.domain.ocr.ReceiptParser
import com.hisabkora.app.domain.repo.TransactionRepository
import com.hisabkora.app.sync.SyncScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import kotlin.math.abs

@HiltViewModel
class OcrReviewViewModel @Inject constructor(
    private val repo: TransactionRepository,
    private val parser: ReceiptParser,
    private val clock: Clock,
    private val syncScheduler: SyncScheduler,
    private val categoryRules: CategoryRuleRepository? = null,
    private val captureFileStore: CaptureFileStoreBase? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(OcrUiState())
    val state: StateFlow<OcrUiState> = _state.asStateFlow()

    private val _events = MutableStateFlow<OcrEvent?>(null)
    val events: StateFlow<OcrEvent?> = _events.asStateFlow()

    private var duplicateLookupJob: Job? = null

    fun parseAndPrefill(rawText: String, stagedReceiptPath: String? = null) {
        if (rawText.isBlank()) return
        val parsed = parser.parse(rawText, clock.instant())
        prefillFrom(parsed, stagedReceiptPath)
    }

    fun prefillFrom(
        parsed: com.hisabkora.app.domain.ocr.ParsedReceipt,
        stagedReceiptPath: String? = null,
    ) {
        _state.update { current ->
            if (current.merchant.isNotEmpty() || current.amountText.isNotEmpty()) {
                return@update current.copy(
                    stagedReceiptPath = stagedReceiptPath ?: current.stagedReceiptPath,
                )
            }
            val merchant = parsed.merchant.orEmpty()
            val inferredCategory = CategoryResolver.infer(merchant, parsed.kind)
            current.copy(
                kind = when (parsed.kind) {
                    com.hisabkora.app.domain.model.TransactionKind.INCOME -> OcrUiState.Kind.INCOME
                    else -> OcrUiState.Kind.EXPENSE
                },
                amountText = parsed.amountMinor?.let { minorToText(it) }.orEmpty(),
                merchant = merchant,
                occurredAtMillis = parsed.occurredAt?.toEpochMilli(),
                category = inferredCategory,
                stagedReceiptPath = stagedReceiptPath,
                confidence = parsed.confidence,
                rawText = parsed.rawText,
                errors = OcrUiState.Errors.none(),
            )
        }
        refreshDuplicateCandidate()
    }

    fun onKindChange(kind: OcrUiState.Kind) {
        _state.update { it.copy(kind = kind, errors = OcrUiState.Errors.none()) }
        refreshDuplicateCandidate()
    }

    fun onAmountChange(text: String) {
        markEdited(OcrUiState.Field.AMOUNT) {
            it.copy(amountText = text, errors = OcrUiState.Errors.none())
        }
        refreshDuplicateCandidate()
    }

    fun onMerchantChange(text: String) = markEdited(OcrUiState.Field.MERCHANT) { current ->
        val nextCategory = if (current.categoryExplicitlyChosen) {
            current.category
        } else {
            CategoryResolver.infer(text, current.toTransactionKind(), current.note)
        }
        current.copy(merchant = text, category = nextCategory, errors = OcrUiState.Errors.none())
    }

    fun onNoteChange(text: String) =
        _state.update { it.copy(note = text) }

    fun onDateChange(millis: Long) {
        markEdited(OcrUiState.Field.DATE) {
            it.copy(occurredAtMillis = millis, errors = OcrUiState.Errors.none())
        }
        refreshDuplicateCandidate()
    }

    fun onCategoryChange(category: TransactionCategory) =
        _state.update { it.copy(category = category, categoryExplicitlyChosen = true) }

    fun onAccountChange(accountTag: AccountTag) =
        _state.update { it.copy(accountTag = accountTag) }

    fun onRememberCategoryChange(remember: Boolean) =
        _state.update { it.copy(rememberCategory = remember) }

    fun toggleRawText() = _state.update { it.copy(showRawText = !it.showRawText) }

    fun dismissCandidateMatch() = _state.update { it.copy(candidateSmsMatch = null) }

    fun onRetake() {
        captureFileStore?.discardStaged(_state.value.stagedReceiptPath)
        _events.value = OcrEvent.Retake
    }

    fun onEnterManually() {
        captureFileStore?.discardStaged(_state.value.stagedReceiptPath)
        _events.value = OcrEvent.EnterManually(seed = _state.value)
    }

    fun onDiscard() {
        captureFileStore?.discardStaged(_state.value.stagedReceiptPath)
    }

    fun mergeWithMatchedSms() {
        val s = _state.value
        val match = s.candidateSmsMatch ?: return
        if (s.isSaving) return
        _state.update { it.copy(isSaving = true) }

        viewModelScope.launch {
            val savedPath = captureFileStore?.commitStaged(s.stagedReceiptPath, match.id.toString())
            val notePart = buildString {
                if (s.merchant.isNotBlank()) append("Receipt: ${s.merchant.trim()}")
                if (s.note.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(s.note.trim())
                }
            }.takeIf { it.isNotBlank() }

            val categoryOverride = s.category.takeIf { it != TransactionCategory.UNCATEGORISED }
            val result = repo.attachReceiptAndMerge(
                targetSmsTransactionId = match.id,
                receiptPath = savedPath,
                merchantOverride = s.merchant.trim().takeIf { it.isNotEmpty() },
                categoryOverride = categoryOverride,
                noteAddition = notePart,
                updatedAt = clock.instant(),
            )
            if (result.isSuccess && s.rememberCategory && categoryOverride != null && s.merchant.isNotBlank()) {
                categoryRules?.saveRule(s.merchant.trim(), categoryOverride)
            }
            _state.update { current ->
                result.fold(
                    onSuccess = { current.copy(isSaving = false, errors = OcrUiState.Errors.none()) },
                    onFailure = { current.copy(isSaving = false, errors = OcrUiState.Errors.of(OcrUiState.Errors.SAVE_FAILED)) },
                )
            }
            result.onSuccess {
                syncScheduler.enqueueNow()
                _events.value = OcrEvent.Saved
            }
        }
    }

    fun onSave() {
        val s = _state.value
        if (s.isSaving) return

        val amountText = s.amountText.trim()
        val merchant = s.merchant.trim()

        val errs = mutableListOf<OcrUiState.Errors>()
        if (amountText.isEmpty()) errs += OcrUiState.Errors.AMOUNT_REQUIRED
        val amount = runCatching { BigDecimal(amountText) }.getOrNull()
        if (amountText.isNotEmpty() && (amount == null || amount.signum() <= 0)) {
            errs += OcrUiState.Errors.AMOUNT_INVALID
        }
        if (merchant.isEmpty()) errs += OcrUiState.Errors.MERCHANT_REQUIRED

        if (errs.isNotEmpty()) {
            _state.update { it.copy(errors = OcrUiState.Errors.of(*errs.toTypedArray())) }
            return
        }
        requireNotNull(amount) { "amount validated above" }

        _state.update { it.copy(isSaving = true) }

        viewModelScope.launch {
            val savedPath = captureFileStore?.commitStaged(
                s.stagedReceiptPath,
                UUID.randomUUID().toString(),
            )
            val chosenCategory = if (s.categoryExplicitlyChosen || s.category != TransactionCategory.UNCATEGORISED) {
                s.category
            } else {
                categoryRules?.findCategory(merchant)
                    ?: CategoryResolver.infer(merchant, s.toTransactionKind(), s.note)
            }

            val result = repo.add(
                kind = s.toTransactionKind(),
                amount = amount,
                merchant = merchant,
                note = s.note.takeIf { it.isNotBlank() },
                occurredAt = s.occurredAtMillis?.let(Instant::ofEpochMilli) ?: clock.instant(),
                source = TransactionSource.OCR,
                category = chosenCategory,
                accountTag = s.accountTag,
                receiptPath = savedPath,
            )

            if (result.isSuccess && s.rememberCategory && chosenCategory != TransactionCategory.UNCATEGORISED) {
                categoryRules?.saveRule(merchant, chosenCategory)
            }

            _state.update { current ->
                result.fold(
                    onSuccess = { current.copy(isSaving = false, errors = OcrUiState.Errors.none()) },
                    onFailure = { current.copy(isSaving = false, errors = OcrUiState.Errors.of(OcrUiState.Errors.SAVE_FAILED)) },
                )
            }
            result.onSuccess {
                syncScheduler.enqueueNow()
                _events.value = OcrEvent.Saved
            }
        }
    }

    fun consumeEvent() { _events.value = null }

    private fun refreshDuplicateCandidate() {
        duplicateLookupJob?.cancel()
        val s = _state.value
        val amountMinor = runCatching {
            BigDecimal(s.amountText.trim()).movePointRight(2).longValueExact()
        }.getOrNull()
        if (amountMinor == null || amountMinor <= 0L) {
            _state.update { it.copy(candidateSmsMatch = null) }
            return
        }
        val occurredAt = s.occurredAtMillis?.let(Instant::ofEpochMilli) ?: clock.instant()

        duplicateLookupJob = viewModelScope.launch {
            val all = repo.observeAll().first()
            val candidate = all.firstOrNull { tx ->
                tx.source == TransactionSource.SMS &&
                    tx.receiptPath.isNullOrBlank() &&
                    tx.kind == s.toTransactionKind() &&
                    abs(tx.amountMinor - amountMinor) <= (amountMinor * 0.05).toLong().coerceAtLeast(100L) &&
                    abs(Duration.between(tx.occurredAt, occurredAt).toHours()) <= 48L
            }
            _state.update { it.copy(candidateSmsMatch = candidate) }
        }
    }

    private fun markEdited(
        field: OcrUiState.Field,
        transform: (OcrUiState) -> OcrUiState,
    ) {
        _state.update { current ->
            transform(current).copy(userEdited = current.userEdited + field)
        }
    }

    private fun minorToText(minor: Long): String =
        BigDecimal(minor)
            .movePointLeft(2)
            .setScale(2, RoundingMode.HALF_UP)
            .toPlainString()
}

sealed interface OcrEvent {
    data object Saved : OcrEvent
    data object Retake : OcrEvent
    data class EnterManually(val seed: OcrUiState) : OcrEvent
}
