package com.hisabkora.app.presentation.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import com.hisabkora.app.presentation.components.AmountTextField
import com.hisabkora.app.presentation.components.CategorySelectorSection
import com.hisabkora.app.presentation.components.DatePickerRow
import com.hisabkora.app.presentation.components.KindSelectorRow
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

@OptIn(ExperimentalMaterial3Api::class)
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

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (state.isEditMode) R.string.entry_title_edit else R.string.entry_title,
                        ),
                    )
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            KindSelectorRow(
                selected = state.toTransactionKind(),
                onSelect = onKindChange,
            )

            AmountTextField(
                value = state.amountText,
                onValueChange = onAmountChange,
                isError = EntryUiState.Errors.isActive(
                    errorMask,
                    EntryUiState.Errors.AMOUNT_REQUIRED,
                ) || EntryUiState.Errors.isActive(errorMask, EntryUiState.Errors.AMOUNT_INVALID),
                supportingText = {
                    when {
                        EntryUiState.Errors.isActive(errorMask, EntryUiState.Errors.AMOUNT_REQUIRED) ->
                            Text(stringResource(R.string.entry_error_amount_required))
                        EntryUiState.Errors.isActive(errorMask, EntryUiState.Errors.AMOUNT_INVALID) ->
                            Text(stringResource(R.string.entry_error_amount_invalid))
                        else -> {}
                    }
                },
            )

            OutlinedTextField(
                value = state.merchant,
                onValueChange = onMerchantChange,
                label = { Text(stringResource(R.string.entry_label_merchant)) },
                isError = EntryUiState.Errors.isActive(
                    errorMask,
                    EntryUiState.Errors.MERCHANT_REQUIRED,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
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

            OutlinedTextField(
                value = state.note,
                onValueChange = onNoteChange,
                label = { Text(stringResource(R.string.entry_label_note)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )

            state.receiptPath?.let { path ->
                ZoomableReceiptCard(path = path, maxPreviewHeight = 160.dp)
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.entry_action_cancel))
                }
                Button(
                    onClick = onSave,
                    enabled = !state.isSaving,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.entry_action_save))
                }
            }

            if (EntryUiState.Errors.isActive(errorMask, EntryUiState.Errors.SAVE_FAILED)) {
                Text(
                    text = stringResource(R.string.entry_error_save_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
