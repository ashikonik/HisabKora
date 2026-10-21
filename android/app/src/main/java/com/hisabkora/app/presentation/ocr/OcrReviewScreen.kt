package com.hisabkora.app.presentation.ocr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.hisabkora.app.domain.ocr.Confidence

/**
 * Review screen for a scanned receipt.
 *
 * Shaped like the manual Entry screen on purpose — the user is confirming the
 * same fields either way — with one addition: each field can carry a badge
 * telling them how much the OCR actually trusted its own guess.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrReviewScreen(
    rawText: String,
    onSaved: () -> Unit,
    onRetake: () -> Unit,
    onEnterManually: (OcrUiState) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OcrReviewViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()

    // One-shot: parse the captured text exactly once when the screen is
    // created, so a recomposition triggered by state changes never re-seeds
    // the form and overwrites user edits.
    LaunchedEffect(rawText) {
        if (rawText.isNotBlank()) {
            viewModel.parseAndPrefill(rawText)
        }
    }

    // One-shot navigation, guarded so the navigation itself cannot re-fire it.
    var handled by remember { mutableStateOf(false) }
    LaunchedEffect(event) {
        if (handled) return@LaunchedEffect
        when (event) {
            is OcrEvent.Saved -> { handled = true; viewModel.consumeEvent(); onSaved() }
            is OcrEvent.Retake -> { handled = true; viewModel.consumeEvent(); onRetake() }
            is OcrEvent.EnterManually -> {
                handled = true
                val seed = (event as OcrEvent.EnterManually).seed
                viewModel.consumeEvent()
                onEnterManually(seed)
            }
            null -> Unit
        }
    }

    OcrReviewContent(
        state = state,
        onKindChange = viewModel::onKindChange,
        onAmountChange = viewModel::onAmountChange,
        onMerchantChange = viewModel::onMerchantChange,
        onNoteChange = viewModel::onNoteChange,
        onToggleRawText = viewModel::toggleRawText,
        onSave = viewModel::onSave,
        onRetake = viewModel::onRetake,
        onEnterManually = viewModel::onEnterManually,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrReviewContent(
    state: OcrUiState,
    onKindChange: (OcrUiState.Kind) -> Unit,
    onAmountChange: (String) -> Unit,
    onMerchantChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onToggleRawText: () -> Unit,
    onSave: () -> Unit,
    onRetake: () -> Unit,
    onEnterManually: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.ocr_review_title)) }) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ScanSummaryBanner(state = state, onRetake = onRetake, onEnterManually = onEnterManually)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.kind == OcrUiState.Kind.EXPENSE,
                    onClick = { onKindChange(OcrUiState.Kind.EXPENSE) },
                    label = { Text(stringResource(R.string.entry_kind_expense)) },
                )
                FilterChip(
                    selected = state.kind == OcrUiState.Kind.INCOME,
                    onClick = { onKindChange(OcrUiState.Kind.INCOME) },
                    label = { Text(stringResource(R.string.entry_kind_income)) },
                )
            }

            OutlinedTextField(
                value = state.amountText,
                onValueChange = onAmountChange,
                label = { Text(stringResource(R.string.entry_label_amount)) },
                isError = OcrUiState.Errors.isActive(state.errors, OcrUiState.Errors.AMOUNT_REQUIRED) ||
                    OcrUiState.Errors.isActive(state.errors, OcrUiState.Errors.AMOUNT_INVALID),
                supportingText = {
                    val m = state.errors
                    when {
                        OcrUiState.Errors.isActive(m, OcrUiState.Errors.AMOUNT_REQUIRED) ->
                            Text(stringResource(R.string.entry_error_amount_required))
                        OcrUiState.Errors.isActive(m, OcrUiState.Errors.AMOUNT_INVALID) ->
                            Text(stringResource(R.string.entry_error_amount_invalid))
                        else -> ConfidenceBadge(state.displayedConfidence(OcrUiState.Field.AMOUNT))
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = state.merchant,
                onValueChange = onMerchantChange,
                label = { Text(stringResource(R.string.entry_label_merchant)) },
                isError = OcrUiState.Errors.isActive(state.errors, OcrUiState.Errors.MERCHANT_REQUIRED),
                supportingText = {
                    if (OcrUiState.Errors.isActive(state.errors, OcrUiState.Errors.MERCHANT_REQUIRED)) {
                        Text(stringResource(R.string.ocr_review_badge_none))
                    } else {
                        ConfidenceBadge(state.displayedConfidence(OcrUiState.Field.MERCHANT))
                    }
                },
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

            TextButton(onClick = onToggleRawText) {
                Text(
                    stringResource(
                        if (state.showRawText) R.string.ocr_review_hide_raw else R.string.ocr_review_show_raw,
                    ),
                )
            }
            if (state.showRawText) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = state.rawText.ifBlank { "—" },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedButton(onClick = onRetake, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.ocr_scan_action_recapture))
                }
                Button(
                    onClick = onSave,
                    enabled = !state.isSaving,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.entry_action_save))
                }
            }

            if (OcrUiState.Errors.isActive(state.errors, OcrUiState.Errors.SAVE_FAILED)) {
                Text(
                    text = stringResource(R.string.ocr_scan_status_capture_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/**
 * Tells the user in plain language what the scan managed to read.
 *
 * The fallback (Retake / Enter manually) appears only when nothing at all was
 * recognised — a partial read still shows the form with per-field badges, since
 * two good extractions are worth more than a "try again" prompt.
 */
@Composable
private fun ScanSummaryBanner(
    state: OcrUiState,
    onRetake: () -> Unit,
    onEnterManually: () -> Unit,
) {
    val confidence = state.confidence
    val isNone = confidence.overall == Confidence.NONE
    val isPartial = !isNone && confidence.overall != Confidence.HIGH

    when {
        isNone -> Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.ocr_review_banner_none),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onRetake) {
                        Text(stringResource(R.string.ocr_scan_action_recapture))
                    }
                    Button(onClick = onEnterManually) {
                        Text(stringResource(R.string.ocr_scan_action_manual))
                    }
                }
            }
        }

        isPartial -> Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.ocr_review_banner_partial, state.recognisedCount),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(12.dp),
            )
        }

        else -> Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.ocr_review_banner_high),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}

/**
 * Per-field warning. Renders nothing for HIGH confidence so a clean scan stays
 * visually quiet, and escalates the wording as trust drops.
 */
@Composable
private fun ConfidenceBadge(confidence: Confidence) {
    when (confidence) {
        Confidence.HIGH -> Unit
        Confidence.MEDIUM, Confidence.LOW -> Text(
            text = stringResource(R.string.ocr_review_badge_check),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.tertiary,
        )
        Confidence.NONE -> Text(
            text = stringResource(R.string.ocr_review_badge_none),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}