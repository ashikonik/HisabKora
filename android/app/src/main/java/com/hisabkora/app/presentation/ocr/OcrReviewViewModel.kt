package com.hisabkora.app.presentation.ocr

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisabkora.app.domain.model.TransactionSource
import com.hisabkora.app.domain.ocr.ReceiptParser
import com.hisabkora.app.domain.repo.TransactionRepository
import com.hisabkora.app.sync.SyncScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.Clock
import javax.inject.Inject

/**
 * Drives the OCR review screen: a manual-entry form pre-filled from a parsed
 * receipt, plus the honest-uncertainty affordances around it.
 *
 * Deliberately never auto-saves. Even a perfect parse waits for the user to
 * press Save — a silently-written wrong amount costs real money, and the cost
 * of one extra tap is trivial by comparison.
 */
@HiltViewModel
class OcrReviewViewModel @Inject constructor(
    private val repo: TransactionRepository,
    private val parser: ReceiptParser,
    private val clock: Clock,
    private val syncScheduler: SyncScheduler,
) : ViewModel() {

    private val _state = MutableStateFlow(OcrUiState())
    val state: StateFlow<OcrUiState> = _state.asStateFlow()

    private val _events = MutableStateFlow<OcrEvent?>(null)
    val events: StateFlow<OcrEvent?> = _events.asStateFlow()

    /**
     * Parses the OCR text and seeds the form from the result.
     *
     * Called once by the screen when it first composes. The parse is performed
     * in-memory (no dispatcher hop needed — [ReceiptParser] is a pure function
     * over a String) and the seeded state is applied via [update] so a
     * recomposition that re-fires this after the user has edited something
     * does not clobber their input.
     */
    fun parseAndPrefill(rawText: String) {
        if (rawText.isBlank()) return
        val parsed = parser.parse(rawText, clock.instant())
        prefillFrom(parsed)
    }

    /**
     * Seeds the form from an already-parsed receipt.
     *
     * Only fields the parser actually recognised are pre-filled — an unreadable
     * field is left empty rather than filled with a placeholder, so the user
     * cannot accidentally save the placeholder. If the form already holds
     * content (a recomposition racing ahead of us, or a genuine second call
     * after edits) the existing user input is preserved and only the raw text
     * and confidence are refreshed.
     */
    fun prefillFrom(parsed: com.hisabkora.app.domain.ocr.ParsedReceipt) {
        _state.update { current ->
            if (current.merchant.isNotEmpty() || current.amountText.isNotEmpty()) {
                // Already seeded or edited — don't clobber user input.
                return@update current
            }
            current.copy(
                kind = when (parsed.kind) {
                    com.hisabkora.app.domain.model.TransactionKind.INCOME -> OcrUiState.Kind.INCOME
                    else -> OcrUiState.Kind.EXPENSE
                },
                amountText = parsed.amountMinor?.let { minorToText(it) }.orEmpty(),
                merchant = parsed.merchant.orEmpty(),
                occurredAtMillis = parsed.occurredAt?.toEpochMilli(),
                confidence = parsed.confidence,
                rawText = parsed.rawText,
                errors = OcrUiState.Errors.none(),
            )
        }
    }

    fun onKindChange(kind: OcrUiState.Kind) =
        _state.update { it.copy(kind = kind, errors = OcrUiState.Errors.none()) }

    fun onAmountChange(text: String) = markEdited(OcrUiState.Field.AMOUNT) {
        it.copy(amountText = text, errors = OcrUiState.Errors.none())
    }

    fun onMerchantChange(text: String) = markEdited(OcrUiState.Field.MERCHANT) {
        it.copy(merchant = text, errors = OcrUiState.Errors.none())
    }

    fun onNoteChange(text: String) =
        _state.update { it.copy(note = text) }

    fun onDateChange(millis: Long) = markEdited(OcrUiState.Field.DATE) {
        it.copy(occurredAtMillis = millis, errors = OcrUiState.Errors.none())
    }

    fun toggleRawText() = _state.update { it.copy(showRawText = !it.showRawText) }

    fun onRetake() {
        _events.value = OcrEvent.Retake
    }

    fun onEnterManually() {
        _events.value = OcrEvent.EnterManually(seed = _state.value)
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
            val result = repo.add(
                kind = s.toTransactionKind(),
                amount = amount,
                merchant = merchant,
                note = s.note.takeIf { it.isNotBlank() },
                occurredAt = s.occurredAtMillis?.let { java.time.Instant.ofEpochMilli(it) }
                    ?: clock.instant(),
                source = TransactionSource.OCR,
            )
            _state.update { current ->
                result.fold(
                    onSuccess = { current.copy(isSaving = false, errors = OcrUiState.Errors.none()) },
                    onFailure = { current.copy(isSaving = false, errors = OcrUiState.Errors.of(OcrUiState.Errors.SAVE_FAILED)) },
                )
            }
            result.onSuccess {
                // Same contract as the manual-entry screen: the row is
                // local and PENDING, so ask the worker to push it.
                syncScheduler.enqueueNow()
                _events.value = OcrEvent.Saved
            }
        }
    }

    fun consumeEvent() { _events.value = null }

    /**
     * Applies an edit and records that the user touched this field.
     *
     * Once a user has corrected a field we stop showing its "check this" badge —
     * nagging about something they just fixed is noise.
     */
    private fun markEdited(
        field: OcrUiState.Field,
        transform: (OcrUiState) -> OcrUiState,
    ) {
        _state.update { current ->
            transform(current).copy(userEdited = current.userEdited + field)
        }
    }

    private fun minorToText(minor: Long): String =
        java.math.BigDecimal(minor)
            .movePointLeft(2)
            .setScale(2, java.math.RoundingMode.HALF_UP)
            .toPlainString()
}

/** One-shot signals from the review screen. */
sealed interface OcrEvent {
    data object Saved : OcrEvent
    data object Retake : OcrEvent
    data class EnterManually(val seed: OcrUiState) : OcrEvent
}