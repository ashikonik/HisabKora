package com.hisabkora.app.presentation.ocr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisabkora.app.R
import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.ocr.Confidence
import com.hisabkora.app.presentation.components.AccountSelectorSection
import com.hisabkora.app.presentation.components.AmountTextField
import com.hisabkora.app.presentation.components.CategorySelectorSection
import com.hisabkora.app.presentation.components.DatePickerRow
import com.hisabkora.app.presentation.components.KindSelectorRow
import com.hisabkora.app.presentation.components.RememberCategoryRow
import com.hisabkora.app.presentation.components.ZoomableReceiptCard
import com.hisabkora.app.presentation.theme.warningContainerColor
import com.hisabkora.app.presentation.theme.warningContentColor
import com.hisabkora.app.presentation.util.Money

@Composable
fun OcrReviewScreen(
    rawText: String,
    stagedReceiptPath: String? = null,
    onSaved: () -> Unit,
    onRetake: () -> Unit,
    onEnterManually: (OcrUiState) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OcrReviewViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()

    LaunchedEffect(rawText, stagedReceiptPath) {
        if (rawText.isNotBlank()) {
            viewModel.parseAndPrefill(rawText, stagedReceiptPath)
        }
    }

    var handled by remember { mutableStateOf(false) }
    LaunchedEffect(event) {
        if (handled) return@LaunchedEffect
        when (val currentEvent = event) {
            is OcrEvent.Saved -> { handled = true; viewModel.consumeEvent(); onSaved() }
            is OcrEvent.Retake -> { handled = true; viewModel.consumeEvent(); onRetake() }
            is OcrEvent.EnterManually -> {
                handled = true
                viewModel.consumeEvent()
                onEnterManually(currentEvent.seed)
            }
            null -> Unit
        }
    }

    OcrReviewContent(
        state = state,
        onKindChange = { kind ->
            viewModel.onKindChange(
                if (kind == TransactionKind.INCOME) OcrUiState.Kind.INCOME else OcrUiState.Kind.EXPENSE,
            )
        },
        onAmountChange = viewModel::onAmountChange,
        onMerchantChange = viewModel::onMerchantChange,
        onDateChange = viewModel::onDateChange,
        onCategoryChange = viewModel::onCategoryChange,
        onAccountChange = viewModel::onAccountChange,
        onRememberCategoryChange = viewModel::onRememberCategoryChange,
        onNoteChange = viewModel::onNoteChange,
        onToggleRawText = viewModel::toggleRawText,
        onMergeWithSms = viewModel::mergeWithMatchedSms,
        onDismissMatch = viewModel::dismissCandidateMatch,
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
    onKindChange: (TransactionKind) -> Unit,
    onAmountChange: (String) -> Unit,
    onMerchantChange: (String) -> Unit,
    onDateChange: (Long) -> Unit,
    onCategoryChange: (TransactionCategory) -> Unit,
    onAccountChange: (AccountTag) -> Unit,
    onRememberCategoryChange: (Boolean) -> Unit,
    onNoteChange: (String) -> Unit,
    onToggleRawText: () -> Unit,
    onMergeWithSms: () -> Unit,
    onDismissMatch: () -> Unit,
    onSave: () -> Unit,
    onRetake: () -> Unit,
    onEnterManually: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ocr_review_title)) },
                navigationIcon = {
                    IconButton(onClick = onRetake) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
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
            ScanSummaryBanner(state = state, onRetake = onRetake, onEnterManually = onEnterManually)

            state.candidateSmsMatch?.let { match ->
                SmsDuplicateMatchBanner(
                    match = match,
                    onMerge = onMergeWithSms,
                    onDismiss = onDismissMatch,
                )
            }

            state.stagedReceiptPath?.let { path ->
                ZoomableReceiptCard(path = path, maxPreviewHeight = 160.dp)
            }

            KindSelectorRow(
                selected = state.toTransactionKind(),
                onSelect = onKindChange,
            )

            AmountTextField(
                value = state.amountText,
                onValueChange = onAmountChange,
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

            DatePickerRow(
                occurredAtMillis = state.occurredAtMillis,
                onDateSelected = onDateChange,
                supportingContent = {
                    ConfidenceBadge(state.displayedConfidence(OcrUiState.Field.DATE))
                },
            )

            CategorySelectorSection(selected = state.category, onSelect = onCategoryChange)

            if (state.category != TransactionCategory.UNCATEGORISED) {
                RememberCategoryRow(
                    checked = state.rememberCategory,
                    merchant = state.merchant,
                    onCheckedChange = onRememberCategoryChange,
                )
            }

            AccountSelectorSection(selected = state.accountTag, onSelect = onAccountChange)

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

@Composable
private fun SmsDuplicateMatchBanner(
    match: Transaction,
    onMerge: () -> Unit,
    onDismiss: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(
                    R.string.ocr_sms_match_banner,
                    match.accountTag.label,
                    Money.format(match.amountMinor),
                    match.merchant,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onMerge) {
                    Text(stringResource(R.string.action_merge_with_sms))
                }
                OutlinedButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_keep_separate))
                }
            }
        }
    }
}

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
            colors = CardDefaults.cardColors(
                containerColor = warningContainerColor(),
                contentColor = warningContentColor(),
            ),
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

@Composable
private fun ConfidenceBadge(confidence: Confidence) {
    when (confidence) {
        Confidence.HIGH -> Unit
        Confidence.MEDIUM, Confidence.LOW -> Text(
            text = stringResource(R.string.ocr_review_badge_check),
            style = MaterialTheme.typography.bodySmall,
            color = warningContentColor(),
        )
        Confidence.NONE -> Text(
            text = stringResource(R.string.ocr_review_badge_none),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}
