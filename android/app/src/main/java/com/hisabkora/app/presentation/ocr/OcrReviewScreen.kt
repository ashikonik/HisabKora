package com.hisabkora.app.presentation.ocr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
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
import com.hisabkora.app.presentation.components.CategorySelectorSection
import com.hisabkora.app.presentation.components.DatePickerRow
import com.hisabkora.app.presentation.components.KindSelectorRow
import com.hisabkora.app.presentation.components.PrototypeBackHeader
import com.hisabkora.app.presentation.components.PrototypeCard
import com.hisabkora.app.presentation.components.PrototypeFieldCard
import com.hisabkora.app.presentation.components.PrototypePrimaryButton
import com.hisabkora.app.presentation.components.PrototypeSecondaryButton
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
    val amountConf = state.displayedConfidence(OcrUiState.Field.AMOUNT)
    val merchantConf = state.displayedConfidence(OcrUiState.Field.MERCHANT)
    val dateConf = state.displayedConfidence(OcrUiState.Field.DATE)
    val errors = state.errors

    val amountSupport = when {
        OcrUiState.Errors.isActive(errors, OcrUiState.Errors.AMOUNT_REQUIRED) ->
            stringResource(R.string.entry_error_amount_required)
        OcrUiState.Errors.isActive(errors, OcrUiState.Errors.AMOUNT_INVALID) ->
            stringResource(R.string.entry_error_amount_invalid)
        else -> null
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            PrototypeBackHeader(
                title = stringResource(R.string.ocr_review_title),
                onBack = onRetake,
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
                verticalArrangement = Arrangement.spacedBy(12.dp),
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

                PrototypeFieldCard(
                    label = "Amount (BDT)",
                    value = state.amountText,
                    onValueChange = onAmountChange,
                    placeholder = "0.00",
                    isError = amountSupport != null,
                    isWarning = amountSupport == null && amountConf != Confidence.HIGH,
                    warningBadgeText = badgeLabel(amountConf),
                    supportingText = amountSupport,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                    ),
                )

                PrototypeFieldCard(
                    label = stringResource(R.string.entry_label_merchant),
                    value = state.merchant,
                    onValueChange = onMerchantChange,
                    placeholder = "Merchant / Store",
                    isError = OcrUiState.Errors.isActive(errors, OcrUiState.Errors.MERCHANT_REQUIRED),
                    isWarning = !OcrUiState.Errors.isActive(errors, OcrUiState.Errors.MERCHANT_REQUIRED) &&
                        merchantConf != Confidence.HIGH,
                    warningBadgeText = badgeLabel(merchantConf),
                    supportingText = if (OcrUiState.Errors.isActive(errors, OcrUiState.Errors.MERCHANT_REQUIRED)) {
                        stringResource(R.string.ocr_review_badge_none)
                    } else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )

                DatePickerRow(
                    occurredAtMillis = state.occurredAtMillis,
                    onDateSelected = onDateChange,
                    isWarning = dateConf != Confidence.HIGH,
                    warningBadgeText = badgeLabel(dateConf),
                    supportingText = if (dateConf == Confidence.LOW || dateConf == Confidence.MEDIUM) {
                        stringResource(R.string.ocr_review_date_low)
                    } else if (dateConf == Confidence.NONE) {
                        stringResource(R.string.ocr_review_badge_none)
                    } else null,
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

                PrototypeFieldCard(
                    label = stringResource(R.string.entry_label_note),
                    value = state.note,
                    onValueChange = onNoteChange,
                    placeholder = "Add a note",
                    singleLine = false,
                    minLines = 2,
                )

                TextButton(onClick = onToggleRawText) {
                    Text(
                        stringResource(
                            if (state.showRawText) R.string.ocr_review_hide_raw else R.string.ocr_review_show_raw,
                        ),
                    )
                }
                if (state.showRawText) {
                    PrototypeCard(containerColor = MaterialTheme.colorScheme.surfaceVariant) {
                        Text(
                            text = state.rawText.ifBlank { "—" },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                if (OcrUiState.Errors.isActive(errors, OcrUiState.Errors.SAVE_FAILED)) {
                    Text(
                        text = stringResource(R.string.ocr_scan_status_capture_failed),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                PrototypeSecondaryButton(
                    text = stringResource(R.string.ocr_scan_action_recapture),
                    onClick = onRetake,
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

@Composable
private fun badgeLabel(confidence: Confidence): String? = when (confidence) {
    Confidence.HIGH -> null
    Confidence.MEDIUM, Confidence.LOW -> stringResource(R.string.ocr_review_badge_check)
    Confidence.NONE -> stringResource(R.string.ocr_review_badge_none)
}

@Composable
private fun SmsDuplicateMatchBanner(
    match: Transaction,
    onMerge: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = warningContainerColor(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Matches ${match.accountTag.label} SMS of ${Money.format(match.amountMinor)}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = warningContentColor(),
            )
            Text(
                text = "${match.merchant} · Merge instead of creating a duplicate?",
                style = MaterialTheme.typography.bodySmall,
                color = warningContentColor(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onMerge,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Text(stringResource(R.string.action_merge_with_sms))
                }
                TextButton(onClick = onDismiss) {
                    Text(
                        text = stringResource(R.string.action_keep_separate),
                        color = warningContentColor(),
                    )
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
        isNone -> Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.ocr_review_banner_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrototypeSecondaryButton(
                        text = stringResource(R.string.ocr_scan_action_recapture),
                        onClick = onRetake,
                        modifier = Modifier.weight(1f),
                    )
                    PrototypePrimaryButton(
                        text = stringResource(R.string.ocr_scan_action_manual),
                        onClick = onEnterManually,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        isPartial -> Surface(
            shape = RoundedCornerShape(16.dp),
            color = warningContainerColor(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.ocr_review_banner_partial, state.recognisedCount),
                style = MaterialTheme.typography.bodyMedium,
                color = warningContentColor(),
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(14.dp),
            )
        }

        else -> Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.ocr_review_banner_high),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(14.dp),
            )
        }
    }
}
