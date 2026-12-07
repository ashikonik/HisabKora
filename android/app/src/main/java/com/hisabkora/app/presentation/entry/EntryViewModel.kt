package com.hisabkora.app.presentation.entry

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisabkora.app.data.mapper.toPositiveMinorOrNull
import com.hisabkora.app.domain.category.CategoryResolver
import com.hisabkora.app.domain.category.CategoryRuleRepository
import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.repo.TransactionRepository
import com.hisabkora.app.sync.SyncScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Clock
import java.time.Instant
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class EntryViewModel @Inject constructor(
    private val repo: TransactionRepository,
    private val clock: Clock,
    private val syncScheduler: SyncScheduler,
    private val categoryRules: CategoryRuleRepository? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(EntryUiState(occurredAtMillis = clock.instant().toEpochMilli()))
    val state: StateFlow<EntryUiState> = _state.asStateFlow()

    private val _events = MutableStateFlow<EntryEvent?>(null)
    val events: StateFlow<EntryEvent?> = _events.asStateFlow()

    fun prefill(
        amountText: String,
        merchant: String,
        occurredAtMillis: Long?,
    ) {
        val s = _state.value
        if (s.amountText.isNotEmpty() || s.merchant.isNotEmpty() || s.isEditMode) return
        val kind = s.toTransactionKind()
        val inferred = CategoryResolver.infer(merchant, kind)
        _state.update {
            it.copy(
                amountText = amountText,
                merchant = merchant,
                note = "",
                occurredAtMillis = occurredAtMillis ?: it.occurredAtMillis ?: clock.instant().toEpochMilli(),
                category = inferred,
                errors = EntryUiState.Errors.none(),
            )
        }
    }

    fun loadForEdit(transactionId: String) {
        if (_state.value.editTransactionId == transactionId) return
        val uuid = runCatching { UUID.fromString(transactionId) }.getOrNull() ?: return
        viewModelScope.launch {
            val tx = repo.getById(uuid) ?: return@launch
            val amountString = BigDecimal(tx.amountMinor)
                .movePointLeft(2)
                .setScale(2, RoundingMode.HALF_UP)
                .toPlainString()
            _state.update {
                it.copy(
                    editTransactionId = tx.id.toString(),
                    kind = if (tx.kind == TransactionKind.INCOME) {
                        EntryUiState.Kind.INCOME
                    } else {
                        EntryUiState.Kind.EXPENSE
                    },
                    amountText = amountString,
                    merchant = tx.merchant,
                    note = tx.note.orEmpty(),
                    category = tx.category,
                    categoryExplicitlyChosen = tx.category != TransactionCategory.UNCATEGORISED,
                    accountTag = tx.accountTag,
                    occurredAtMillis = tx.occurredAt.toEpochMilli(),
                    receiptPath = tx.receiptPath,
                    errors = EntryUiState.Errors.none(),
                )
            }
        }
    }

    fun onKindChange(kind: EntryUiState.Kind) {
        _state.update { current ->
            val domainKind = if (kind == EntryUiState.Kind.INCOME) {
                TransactionKind.INCOME
            } else {
                TransactionKind.EXPENSE
            }
            val nextCategory = if (current.categoryExplicitlyChosen) {
                current.category
            } else {
                CategoryResolver.infer(current.merchant, domainKind, current.note)
            }
            current.copy(kind = kind, category = nextCategory, errors = EntryUiState.Errors.none())
        }
    }

    fun onAmountChange(text: String) =
        _state.update { it.copy(amountText = text, errors = EntryUiState.Errors.none()) }

    fun onMerchantChange(text: String) {
        _state.update { current ->
            val nextCategory = if (current.categoryExplicitlyChosen) {
                current.category
            } else {
                CategoryResolver.infer(text, current.toTransactionKind(), current.note)
            }
            current.copy(
                merchant = text,
                category = nextCategory,
                errors = EntryUiState.Errors.none(),
            )
        }
    }

    fun onNoteChange(text: String) =
        _state.update { it.copy(note = text) }

    fun onCategoryChange(category: TransactionCategory) =
        _state.update {
            it.copy(
                category = category,
                categoryExplicitlyChosen = true,
                rememberCategory = it.isEditMode && category != TransactionCategory.UNCATEGORISED,
            )
        }

    fun onAccountChange(accountTag: AccountTag) =
        _state.update { it.copy(accountTag = accountTag) }

    fun onDateChange(millis: Long) =
        _state.update { it.copy(occurredAtMillis = millis) }

    fun onRememberCategoryChange(remember: Boolean) =
        _state.update { it.copy(rememberCategory = remember) }

    fun onSave() {
        val s = _state.value
        if (s.isSaving) return

        val amountText = s.amountText.trim()
        val merchant = s.merchant.trim()

        val errs = mutableListOf<EntryUiState.Errors>()
        if (amountText.isEmpty()) errs += EntryUiState.Errors.AMOUNT_REQUIRED
        val amount = runCatching { BigDecimal(amountText) }.getOrNull()
        val validMinor = amount?.let(::toPositiveMinorOrNull)
        if (amountText.isNotEmpty() && (amount == null || validMinor == null)) {
            errs += EntryUiState.Errors.AMOUNT_INVALID
        }
        if (merchant.isEmpty()) errs += EntryUiState.Errors.MERCHANT_REQUIRED

        if (errs.isNotEmpty()) {
            _state.update { it.copy(errors = EntryUiState.Errors.of(*errs.toTypedArray())) }
            return
        }
        requireNotNull(amount) { "amount validated above" }

        _state.update { it.copy(isSaving = true) }
        val occurredAt = s.occurredAtMillis?.let(Instant::ofEpochMilli) ?: clock.instant()
        val cleanNote = s.note.takeIf { it.isNotBlank() }

        viewModelScope.launch {
            val chosenCategory = if (s.categoryExplicitlyChosen) {
                s.category
            } else {
                categoryRules?.findCategory(merchant)
                    ?: CategoryResolver.infer(merchant, s.toTransactionKind(), cleanNote)
            }

            val editId = s.editTransactionId?.let { runCatching { UUID.fromString(it) }.getOrNull() }
            val result = if (editId != null) {
                repo.update(
                    id = editId,
                    kind = s.toTransactionKind(),
                    amount = amount,
                    merchant = merchant,
                    note = cleanNote,
                    occurredAt = occurredAt,
                    category = chosenCategory,
                    accountTag = s.accountTag,
                    needsReview = false,
                    updatedAt = clock.instant(),
                )
            } else {
                repo.add(
                    kind = s.toTransactionKind(),
                    amount = amount,
                    merchant = merchant,
                    note = cleanNote,
                    occurredAt = occurredAt,
                    category = chosenCategory,
                    accountTag = s.accountTag,
                )
            }

            if (result.isSuccess && s.rememberCategory && chosenCategory != TransactionCategory.UNCATEGORISED) {
                categoryRules?.saveRule(merchant, chosenCategory)
            }

            _state.update { current ->
                result.fold(
                    onSuccess = { current.copy(isSaving = false, errors = EntryUiState.Errors.none()) },
                    onFailure = { current.copy(isSaving = false, errors = EntryUiState.Errors.of(EntryUiState.Errors.SAVE_FAILED)) },
                )
            }
            result.onSuccess {
                syncScheduler.enqueueNow()
                _events.value = EntryEvent.Saved
            }
        }
    }

    fun consumeEvent() { _events.value = null }
}

sealed interface EntryEvent {
    data object Saved : EntryEvent
}
