package com.hisabkora.app.presentation.review

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisabkora.app.R
import com.hisabkora.app.data.db.PendingSmsReviewEntity
import com.hisabkora.app.domain.category.CategoryResolver
import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.sms.DuplicatePair
import com.hisabkora.app.presentation.util.Money
import com.hisabkora.app.presentation.util.TimestampFormat
import java.time.Instant

private enum class ReviewTab { ALL, SMS, UNCATEGORISED, DUPLICATES }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NeedsReviewScreen(
    onOpenTransaction: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NeedsReviewViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var convertingSms by remember { mutableStateOf<PendingSmsReviewEntity?>(null) }
    var categorisingTx by remember { mutableStateOf<Transaction?>(null) }
    var activeTab by remember { mutableStateOf(ReviewTab.ALL) }
    var smsPermissionDenied by remember { mutableStateOf(false) }

    val smsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        if (grants[Manifest.permission.READ_SMS] == true) {
            smsPermissionDenied = false
            viewModel.scanInbox()
        } else {
            smsPermissionDenied = true
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.review_title)) },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Spacer(modifier = Modifier.height(4.dp)) }

            state.statusMessage?.let { msg ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = viewModel::clearStatusMessage) {
                                Text(stringResource(R.string.action_ok))
                            }
                        }
                    }
                }
            }

            if (state.supportsInboxImport && !state.importCardDismissed) {
                item {
                    SmsInboxImportCard(
                        isScanning = state.isScanningInbox,
                        permissionDenied = smsPermissionDenied,
                        onImportClick = {
                            val hasRead = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.READ_SMS,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasRead) {
                                smsPermissionDenied = false
                                viewModel.scanInbox()
                            } else {
                                smsPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.READ_SMS,
                                        Manifest.permission.RECEIVE_SMS,
                                    ),
                                )
                            }
                        },
                        onOpenSettings = {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null),
                                ),
                            )
                        },
                        onSkipClick = viewModel::dismissImportCard,
                    )
                }
            } else if (!state.smsSupported) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.review_standard_build_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }

            if (state.totalActionableCount > 0) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = activeTab == ReviewTab.ALL,
                            onClick = { activeTab = ReviewTab.ALL },
                            label = { Text("${stringResource(R.string.filter_all)} (${state.totalActionableCount})") },
                        )
                        FilterChip(
                            selected = activeTab == ReviewTab.SMS,
                            onClick = { activeTab = ReviewTab.SMS },
                            label = { Text(stringResource(R.string.review_tab_sms, state.pendingSms.size)) },
                        )
                        FilterChip(
                            selected = activeTab == ReviewTab.UNCATEGORISED,
                            onClick = { activeTab = ReviewTab.UNCATEGORISED },
                            label = { Text(stringResource(R.string.review_tab_uncategorised, state.transactionsNeedingReview.size)) },
                        )
                        FilterChip(
                            selected = activeTab == ReviewTab.DUPLICATES,
                            onClick = { activeTab = ReviewTab.DUPLICATES },
                            label = { Text(stringResource(R.string.review_tab_duplicates, state.duplicatePairs.size)) },
                        )
                    }
                }
            }

            val visibleEmpty = when (activeTab) {
                ReviewTab.ALL -> state.totalActionableCount == 0
                ReviewTab.SMS -> state.pendingSms.isEmpty()
                ReviewTab.UNCATEGORISED -> state.transactionsNeedingReview.isEmpty()
                ReviewTab.DUPLICATES -> state.duplicatePairs.isEmpty()
            }

            if (visibleEmpty) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.review_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }

            if ((activeTab == ReviewTab.ALL || activeTab == ReviewTab.DUPLICATES) &&
                state.duplicatePairs.isNotEmpty()
            ) {
                item {
                    Text(
                        text = stringResource(R.string.review_section_duplicates),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                items(
                    items = state.duplicatePairs,
                    key = { "${it.smsTransaction.id}|${it.receiptTransaction.id}" },
                ) { pair ->
                    DuplicatePairCard(
                        pair = pair,
                        onMerge = { viewModel.mergeDuplicate(pair) },
                        onDismiss = { viewModel.dismissDuplicate(pair) },
                    )
                }
            }

            if ((activeTab == ReviewTab.ALL || activeTab == ReviewTab.SMS) &&
                state.pendingSms.isNotEmpty()
            ) {
                item {
                    Text(
                        text = stringResource(R.string.review_section_unparsed_sms),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                items(items = state.pendingSms, key = { it.id }) { sms ->
                    PendingSmsCard(
                        sms = sms,
                        onConvert = { convertingSms = sms },
                        onDismiss = { viewModel.dismissPendingSms(sms.id) },
                    )
                }
            }

            if ((activeTab == ReviewTab.ALL || activeTab == ReviewTab.UNCATEGORISED) &&
                state.transactionsNeedingReview.isNotEmpty()
            ) {
                item {
                    Text(
                        text = stringResource(R.string.review_section_uncategorised),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                items(items = state.transactionsNeedingReview, key = { it.id }) { tx ->
                    UncategorisedTxCard(
                        tx = tx,
                        onCategorise = { categorisingTx = tx },
                        onOpen = { onOpenTransaction(tx.id.toString()) },
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    convertingSms?.let { pending ->
        ConvertPendingSmsDialog(
            sms = pending,
            onDismiss = { convertingSms = null },
            onSave = { kind, amountText, merchant, category, account, note ->
                viewModel.convertPendingSms(
                    reviewId = pending.id,
                    kind = kind,
                    amountText = amountText,
                    merchant = merchant,
                    category = category,
                    accountTag = account,
                    occurredAtMillis = pending.receivedAtMillis,
                    note = note,
                )
                convertingSms = null
            },
        )
    }

    categorisingTx?.let { tx ->
        QuickCategoriseDialog(
            tx = tx,
            onDismiss = { categorisingTx = null },
            onConfirm = { category, rememberRule ->
                viewModel.assignCategory(tx, category, rememberRule)
                categorisingTx = null
            },
        )
    }
}

@Composable
private fun SmsInboxImportCard(
    isScanning: Boolean,
    permissionDenied: Boolean,
    onImportClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onSkipClick: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.review_sms_import_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = if (permissionDenied) {
                    stringResource(R.string.review_sms_permission_denied)
                } else {
                    stringResource(R.string.review_sms_import_desc)
                },
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onImportClick, enabled = !isScanning) {
                    Text(
                        if (isScanning) {
                            stringResource(R.string.review_sms_scanning)
                        } else {
                            stringResource(R.string.review_sms_import_action)
                        },
                    )
                }
                if (permissionDenied) {
                    OutlinedButton(onClick = onOpenSettings) {
                        Text(stringResource(R.string.ocr_scan_action_settings))
                    }
                } else {
                    TextButton(onClick = onSkipClick, enabled = !isScanning) {
                        Text(stringResource(R.string.action_skip))
                    }
                }
            }
        }
    }
}

@Composable
private fun DuplicatePairCard(
    pair: DuplicatePair,
    onMerge: () -> Unit,
    onDismiss: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "SMS: ${pair.smsTransaction.merchant} · ${Money.format(pair.smsTransaction.amountMinor)}",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = "Receipt: ${pair.receiptTransaction.merchant} · ${Money.format(pair.receiptTransaction.amountMinor)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
private fun PendingSmsCard(
    sms: PendingSmsReviewEntity,
    onConvert: () -> Unit,
    onDismiss: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = sms.sender, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = TimestampFormat.format(Instant.ofEpochMilli(sms.receivedAtMillis)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = sms.rawBody,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onConvert) {
                    Text(stringResource(R.string.review_action_convert))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.review_action_dismiss))
                }
            }
        }
    }
}

@Composable
private fun UncategorisedTxCard(
    tx: Transaction,
    onCategorise: () -> Unit,
    onOpen: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = tx.merchant, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "${tx.accountTag.label} · ${Money.format(tx.amountMinor)} · ${TimestampFormat.format(tx.occurredAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = onCategorise) {
                    Text(stringResource(R.string.review_action_categorise))
                }
                TextButton(onClick = onOpen) {
                    Text(stringResource(R.string.action_edit))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConvertPendingSmsDialog(
    sms: PendingSmsReviewEntity,
    onDismiss: () -> Unit,
    onSave: (TransactionKind, String, String, TransactionCategory, AccountTag, String?) -> Unit,
) {
    val guessedAmount = remember(sms.id) {
        Regex("(?:Tk\\.?|BDT)\\s*([0-9,]+(?:\\.[0-9]{1,2})?)", RegexOption.IGNORE_CASE)
            .find(sms.rawBody)?.groupValues?.get(1)?.replace(",", "").orEmpty()
    }
    val initialCategory = remember(sms.id) {
        CategoryResolver.infer(sms.sender, TransactionKind.EXPENSE, sms.rawBody)
            .takeIf { it != TransactionCategory.UNCATEGORISED }
            ?: TransactionCategory.OTHER
    }
    var kind by remember(sms.id) { mutableStateOf(TransactionKind.EXPENSE) }
    var amountText by remember(sms.id) { mutableStateOf(guessedAmount) }
    var merchant by remember(sms.id) { mutableStateOf(sms.sender) }
    var category by remember(sms.id) { mutableStateOf(initialCategory) }
    var account by remember(sms.id) { mutableStateOf(AccountTag.BANK) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.review_action_convert)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransactionKind.entries.forEach { k ->
                        FilterChip(
                            selected = kind == k,
                            onClick = { kind = k },
                            label = { Text(k.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text(stringResource(R.string.entry_label_amount)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = merchant,
                    onValueChange = { merchant = it },
                    label = { Text(stringResource(R.string.entry_label_merchant)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.label_account),
                    style = MaterialTheme.typography.labelMedium,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AccountTag.entries.forEach { tag ->
                        FilterChip(
                            selected = account == tag,
                            onClick = { account = tag },
                            label = { Text(tag.label) },
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.label_category),
                    style = MaterialTheme.typography.labelMedium,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TransactionCategory.entries
                        .filter { it != TransactionCategory.UNCATEGORISED }
                        .forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat.label) },
                            )
                        }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(kind, amountText, merchant, category, account, sms.rawBody.take(160))
                },
            ) {
                Text(stringResource(R.string.entry_action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.entry_action_cancel))
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickCategoriseDialog(
    tx: Transaction,
    onDismiss: () -> Unit,
    onConfirm: (TransactionCategory, Boolean) -> Unit,
) {
    val defaultCategory = remember(tx.id) {
        CategoryResolver.infer(tx.merchant, tx.kind, tx.note)
            .takeIf { it != TransactionCategory.UNCATEGORISED }
            ?: TransactionCategory.FOOD
    }
    var selected by remember(tx.id) { mutableStateOf(defaultCategory) }
    var rememberRule by remember(tx.id) { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tx.merchant) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TransactionCategory.entries
                        .filter { it != TransactionCategory.UNCATEGORISED }
                        .forEach { cat ->
                            FilterChip(
                                selected = selected == cat,
                                onClick = { selected = cat },
                                label = { Text(cat.label) },
                            )
                        }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Checkbox(checked = rememberRule, onCheckedChange = { rememberRule = it })
                    Text(
                        text = stringResource(R.string.remember_category_for_merchant, tx.merchant),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(selected, rememberRule) }) {
                Text(stringResource(R.string.entry_action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.entry_action_cancel))
            }
        },
    )
}
