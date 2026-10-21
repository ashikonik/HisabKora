package com.hisabkora.app.presentation.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisabkora.app.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryScreen(
    onSaved: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    initialAmount: String? = null,
    initialMerchant: String? = null,
    initialOccurredAtMillis: Long? = null,
    viewModel: EntryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()

    // Seed from prefilled values once, when the screen first appears with
    // them. Recomposition does not re-trigger this because the LaunchedEffect
    // key is the combined string of the seed — only a different seed would.
    LaunchedEffect(initialAmount, initialMerchant, initialOccurredAtMillis) {
        if (initialAmount != null || initialMerchant != null || initialOccurredAtMillis != null) {
            viewModel.prefill(
                amountText = initialAmount.orEmpty(),
                merchant = initialMerchant.orEmpty(),
                occurredAtMillis = initialOccurredAtMillis,
            )
        }
    }

    // One-shot: navigate back exactly once per Saved event. Guarded so a
    // recomposition triggered by the navigation itself doesn't re-fire.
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
        onKindChange = viewModel::onKindChange,
        onAmountChange = viewModel::onAmountChange,
        onMerchantChange = viewModel::onMerchantChange,
        onNoteChange = viewModel::onNoteChange,
        onSave = viewModel::onSave,
        onCancel = onCancel,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryContent(
    state: EntryUiState,
    onKindChange: (EntryUiState.Kind) -> Unit,
    onAmountChange: (String) -> Unit,
    onMerchantChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val errorMask = state.errors

    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.entry_title)) }) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.kind == EntryUiState.Kind.EXPENSE,
                    onClick = { onKindChange(EntryUiState.Kind.EXPENSE) },
                    label = { Text(stringResource(R.string.entry_kind_expense)) },
                )
                FilterChip(
                    selected = state.kind == EntryUiState.Kind.INCOME,
                    onClick = { onKindChange(EntryUiState.Kind.INCOME) },
                    label = { Text(stringResource(R.string.entry_kind_income)) },
                )
            }

            OutlinedTextField(
                value = state.amountText,
                onValueChange = onAmountChange,
                label = { Text(stringResource(R.string.entry_label_amount)) },
                isError = EntryUiState.Errors.isActive(
                    errorMask,
                    EntryUiState.Errors.AMOUNT_REQUIRED,
                ) || EntryUiState.Errors.isActive(errorMask, EntryUiState.Errors.AMOUNT_INVALID),
                supportingText = {
                    val m = errorMask
                    when {
                        EntryUiState.Errors.isActive(m, EntryUiState.Errors.AMOUNT_REQUIRED) ->
                            Text(stringResource(R.string.entry_error_amount_required))
                        EntryUiState.Errors.isActive(m, EntryUiState.Errors.AMOUNT_INVALID) ->
                            Text(stringResource(R.string.entry_error_amount_invalid))
                        else -> {}
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Next,
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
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

            OutlinedTextField(
                value = state.note,
                onValueChange = onNoteChange,
                label = { Text(stringResource(R.string.entry_label_note)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )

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
                    text = "Could not save — please try again.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}