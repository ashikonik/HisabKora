package com.hisabkora.app.presentation.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisabkora.app.R
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.presentation.components.PrototypeBackHeader
import com.hisabkora.app.presentation.components.PrototypePillChip
import com.hisabkora.app.presentation.components.PrototypeSecondaryButton
import com.hisabkora.app.presentation.components.ZoomableReceiptCard
import com.hisabkora.app.presentation.theme.cardSurfaceColor
import com.hisabkora.app.presentation.theme.expenseTextColor
import com.hisabkora.app.presentation.theme.incomeTextColor
import com.hisabkora.app.presentation.util.Money
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val detailDateFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd/MM/yyyy · HH:mm", Locale.getDefault())

@Composable
fun TransactionDetailScreen(
    transactionId: String,
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TransactionDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()

    LaunchedEffect(transactionId) {
        viewModel.load(transactionId)
    }

    var handled by remember { mutableStateOf(false) }
    LaunchedEffect(event) {
        if (event is DetailEvent.Deleted && !handled) {
            handled = true
            viewModel.consumeEvent()
            onBack()
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            PrototypeBackHeader(
                title = stringResource(R.string.detail_title),
                onBack = onBack,
            )
        },
    ) { padding ->
        val tx = state.transaction
        when {
            state.isLoading -> Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }

            tx == null -> Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.detail_not_found))
            }

            else -> TransactionDetailBody(
                tx = tx,
                onEdit = { onEdit(tx.id.toString()) },
                onDelete = viewModel::requestDelete,
                modifier = Modifier.padding(padding),
            )
        }
    }

    if (state.showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDelete,
            title = { Text(stringResource(R.string.detail_delete_title)) },
            text = { Text(stringResource(R.string.detail_delete_message)) },
            confirmButton = {
                Button(
                    onClick = viewModel::confirmDelete,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissDelete) {
                    Text(stringResource(R.string.entry_action_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransactionDetailBody(
    tx: Transaction,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isIncome = tx.kind == TransactionKind.INCOME
    val badgeColor = if (isIncome) incomeTextColor() else expenseTextColor()
    val kindLabel = stringResource(if (isIncome) R.string.entry_kind_income else R.string.entry_kind_expense)
    val formattedDate = remember(tx.occurredAt) {
        tx.occurredAt.atZone(ZoneId.systemDefault()).format(detailDateFormatter)
    }
    val sourceLabel = if (!tx.receiptPath.isNullOrBlank() && tx.source.name == "SMS") {
        "SMS + OCR"
    } else {
        tx.source.name
    }

    Column(
        modifier = modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Mint Hero Card matching M5
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = cardSurfaceColor(),
                    ) {
                        Text(
                            text = kindLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    Text(
                        text = Money.formatSignedByKind(tx.amountMinor, tx.kind),
                        fontSize = 34.sp,
                        lineHeight = 40.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.displaySmall,
                    )
                    Text(
                        text = tx.merchant,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            // Pill strip below hero: Category, Account, Source
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PrototypePillChip(text = tx.category.label, selected = true, onClick = {})
                PrototypePillChip(text = tx.accountTag.label, selected = false, onClick = {})
                PrototypePillChip(text = sourceLabel, selected = false, onClick = {})
            }

            // Borderless key-value details directly on surface matching M5
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                DetailRow("Date / Time", formattedDate)
                if (!tx.note.isNullOrBlank()) {
                    DetailRow(stringResource(R.string.entry_label_note), tx.note)
                }
                if (!tx.txnId.isNullOrBlank()) {
                    DetailRow("SMS ${stringResource(R.string.label_txn_id)}", tx.txnId)
                }
                if (tx.feeMinor > 0L) {
                    DetailRow(
                        "Fee breakdown",
                        "Amount ${Money.format(tx.amountMinor)} · Fee ${Money.format(tx.feeMinor)}",
                    )
                }
                if (tx.reportedBalanceMinor != null) {
                    DetailRow(
                        stringResource(R.string.label_sms_balance),
                        Money.format(tx.reportedBalanceMinor),
                    )
                }
            }

            tx.receiptPath?.let { path ->
                ZoomableReceiptCard(path = path, maxPreviewHeight = 260.dp)
            }
        }

        // Bottom 50/50 pills matching M5
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PrototypeSecondaryButton(
                text = stringResource(R.string.action_edit),
                onClick = onEdit,
                modifier = Modifier.weight(1f),
            )
            PrototypeSecondaryButton(
                text = stringResource(R.string.action_delete),
                onClick = onDelete,
                contentColor = expenseTextColor(),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
