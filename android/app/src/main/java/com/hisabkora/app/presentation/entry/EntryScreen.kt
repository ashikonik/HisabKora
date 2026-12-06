package com.hisabkora.app.presentation.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisabkora.app.R
import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.presentation.components.AccountSelectorSection
import com.hisabkora.app.presentation.components.CategorySelectorSection
import com.hisabkora.app.presentation.components.DatePickerRow
import com.hisabkora.app.presentation.components.KindSelectorRow
import com.hisabkora.app.presentation.components.MintAmountHeroCard
import com.hisabkora.app.presentation.components.PrototypeBackHeader
import com.hisabkora.app.presentation.components.PrototypeFieldCard
import com.hisabkora.app.presentation.components.PrototypePrimaryButton
import com.hisabkora.app.presentation.components.PrototypeSecondaryButton
import com.hisabkora.app.presentation.components.RememberCategoryRow
import com.hisabkora.app.presentation.components.ZoomableReceiptCard

@Composable
fun EntryScreen(
    onSaved: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    editTransactionId: String? = null,
    initialAmount: String? = null,
    initialMerchant: String? = null,
    initialOccurredAtMillis: Long? = null,
    viewModel: EntryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()

    LaunchedEffect(editTransactionId) {
        if (!editTransactionId.isNullOrBlank()) {
            viewModel.loadForEdit(editTransactionId)
        }
    }

    LaunchedEffect(initialAmount, initialMerchant, initialOccurredAtMillis) {
        if (editTransactionId == null &&
            (initialAmount != null || initialMerchant != null || initialOccurredAtMillis != null)
        ) {
            viewModel.prefill(
                amountText = initialAmount.orEmpty(),
                merchant = initialMerchant.orEmpty(),
                occurredAtMillis = initialOccurredAtMillis,
            )
        }
    }

    var handled by remember { mutableStateOf(false) }
    LaunchedEffect(event) {
        if (event is EntryEvent.Saved && !handled) {
            handled = true
            viewModel.consumeEvent()
            onSaved()
        }
    }

    EntryContent(
        state = state,
        onKindChange = { kind ->
            viewModel.onKindChange(
                if (kind == TransactionKind.INCOME) EntryUiState.Kind.INCOME else EntryUiState.Kind.EXPENSE,
            )
        },
        onAmountChange = viewModel::onAmountChange,
        onMerchantChange = viewModel::onMerchantChange,
        onCategoryChange = viewModel::onCategoryChange,
        onAccountChange = viewModel::onAccountChange,
        onDateChange = viewModel::onDateChange,
        onNoteChange = viewModel::onNoteChange,
        onRememberCategoryChange = viewModel::onRememberCategoryChange,
        onSave = viewModel::onSave,
        onCancel = onCancel,
        modifier = modifier,
    )
}

@Composable
fun EntryContent(
    state: EntryUiState,
    onKindChange: (TransactionKind) -> Unit,
    onAmountChange: (String) -> Unit,
    onMerchantChange: (String) -> Unit,
    onCategoryChange: (TransactionCategory) -> Unit,
    onAccountChange: (AccountTag) -> Unit,
    onDateChange: (Long) -> Unit,
    onNoteChange: (String) -> Unit,
    onRememberCategoryChange: (Boolean) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val errorMask = state.errors
    val titleRes = if (state.isEditMode) R.string.entry_title_edit else R.string.entry_title
    val amountErrorText = when {
        EntryUiState.Errors.isActive(errorMask, EntryUiState.Errors.AMOUNT_REQUIRED) ->
            stringResource(R.string.entry_error_amount_required)
        EntryUiState.Errors.isActive(errorMask, EntryUiState.Errors.AMOUNT_INVALID) ->
            stringResource(R.string.entry_error_amount_invalid)
        else -> null
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            PrototypeBackHeader(
                title = stringResource(titleRes),
                onBack = onCancel,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                KindSelectorRow(
                    selected = state.toTransactionKind(),
                    onSelect = onKindChange,
                )

                MintAmountHeroCard(
                    value = state.amountText,
                    onValueChange = onAmountChange,
                    isError = amountErrorText != null,
                    errorText = amountErrorText,
                )

                PrototypeFieldCard(
                    label = stringResource(R.string.entry_label_merchant),
                    value = state.merchant,
                    onValueChange = onMerchantChange,
                    placeholder = "e.g. Rickshaw / Shwapno",
                    isError = EntryUiState.Errors.isActive(errorMask, EntryUiState.Errors.MERCHANT_REQUIRED),
                    supportingText = if (EntryUiState.Errors.isActive(errorMask, EntryUiState.Errors.MERCHANT_REQUIRED)) {
                        "Enter a merchant or source"
                    } else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )

                CategorySelectorSection(
                    selected = state.category,
                    onSelect = onCategoryChange,
                )

                if (state.category != TransactionCategory.UNCATEGORISED) {
                    RememberCategoryRow(
                        checked = state.rememberCategory,
                        merchant = state.merchant,
                        onCheckedChange = onRememberCategoryChange,
                    )
                }

                AccountSelectorSection(
                    selected = state.accountTag,
                    onSelect = onAccountChange,
                )

                state.occurredAtMillis?.let { millis ->
                    DatePickerRow(
                        occurredAtMillis = millis,
                        onDateSelected = onDateChange,
                    )
                }

                PrototypeFieldCard(
                    label = stringResource(R.string.entry_label_note),
                    value = state.note,
                    onValueChange = onNoteChange,
                    placeholder = "Add a note",
                    singleLine = false,
                    minLines = 2,
                )

                state.receiptPath?.let { path ->
                    ZoomableReceiptCard(path = path, maxPreviewHeight = 160.dp)
                }

                Text(
                    text = "Saved on this device first. Syncs when online.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (EntryUiState.Errors.isActive(errorMask, EntryUiState.Errors.SAVE_FAILED)) {
                    Text(
                        text = stringResource(R.string.entry_error_save_failed),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                PrototypeSecondaryButton(
                    text = stringResource(R.string.entry_action_cancel),
                    onClick = onCancel,
                    modifier = Modifier.weight(1f),
                )
                PrototypePrimaryButton(
                    text = stringResource(R.string.entry_action_save),
                    onClick = onSave,
                    enabled = !state.isSaving,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
