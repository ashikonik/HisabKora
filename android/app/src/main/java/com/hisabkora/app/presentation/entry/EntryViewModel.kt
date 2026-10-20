package com.hisabkora.app.presentation.entry

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.repo.TransactionRepository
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
 * Drives the manual-entry form. Pure UI state — no Compose types here so
 * this class can be unit-tested on the JVM without instrumentation.
 *
 * Slice 1 is offline-only, so a successful save simply returns to the
 * dashboard. Slice 3 will turn the save into an enqueue + syncStatus toggle.
 */
@HiltViewModel
class EntryViewModel @Inject constructor(
    private val repo: TransactionRepository,
    private val clock: Clock,
) : ViewModel() {

    private val _state = MutableStateFlow(EntryUiState())
    val state: StateFlow<EntryUiState> = _state.asStateFlow()

    private val _events = MutableStateFlow<EntryEvent?>(null)
    val events: StateFlow<EntryEvent?> = _events.asStateFlow()

    fun onKindChange(kind: EntryUiState.Kind) =
        _state.update { it.copy(kind = kind, errors = EntryUiState.Errors.none()) }

    fun onAmountChange(text: String) =
        _state.update { it.copy(amountText = text, errors = EntryUiState.Errors.none()) }

    fun onMerchantChange(text: String) =
        _state.update { it.copy(merchant = text, errors = EntryUiState.Errors.none()) }

    fun onNoteChange(text: String) =
        _state.update { it.copy(note = text) }

    fun onSave() {
        val s = _state.value
        if (s.isSaving) return

        val amountText = s.amountText.trim()
        val merchant = s.merchant.trim()

        val errs = mutableListOf<EntryUiState.Errors>()
        if (amountText.isEmpty()) errs += EntryUiState.Errors.AMOUNT_REQUIRED
        val amount = runCatching { BigDecimal(amountText) }.getOrNull()
        if (amountText.isNotEmpty() && (amount == null || amount.signum() <= 0)) {
            errs += EntryUiState.Errors.AMOUNT_INVALID
        }
        if (merchant.isEmpty()) errs += EntryUiState.Errors.MERCHANT_REQUIRED

        if (errs.isNotEmpty()) {
            _state.update { it.copy(errors = EntryUiState.Errors.of(*errs.toTypedArray())) }
            return
        }
        requireNotNull(amount) { "amount validated above" }

        _state.update { it.copy(isSaving = true) }

        viewModelScope.launch {
            val result = repo.add(
                kind = if (s.kind == EntryUiState.Kind.INCOME) TransactionKind.INCOME else TransactionKind.EXPENSE,
                amount = amount,
                merchant = merchant,
                note = s.note.takeIf { it.isNotBlank() },
                occurredAt = clock.instant(),
            )
            _state.update { current ->
                result.fold(
                    onSuccess = { current.copy(isSaving = false, errors = EntryUiState.Errors.none()) },
                    onFailure = { current.copy(isSaving = false, errors = EntryUiState.Errors.of(EntryUiState.Errors.SAVE_FAILED)) },
                )
            }
            result.onSuccess { _events.value = EntryEvent.Saved }
        }
    }

    fun consumeEvent() { _events.value = null }
}

/**
 * One-shot signals to the screen (vs. the form's persistent state).
 */
sealed interface EntryEvent {
    data object Saved : EntryEvent
}