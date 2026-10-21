package com.hisabkora.app.presentation.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisabkora.app.R
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.presentation.theme.ExpenseRed
import com.hisabkora.app.presentation.theme.HisabKoraTheme
import com.hisabkora.app.presentation.theme.IncomeGreen
import com.hisabkora.app.presentation.util.Money
import com.hisabkora.app.presentation.util.TimestampFormat
import java.time.Instant
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    onAddClick: () -> Unit,
    onScanClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    DashboardContent(
        state = state,
        onAddClick = onAddClick,
        onScanClick = onScanClick,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardContent(
    state: DashboardUiState,
    onAddClick: () -> Unit,
    onScanClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.dashboard_title)) },
            )
        },
        floatingActionButton = {
            // Two entry points, both first-class: typing a transaction and
            // scanning a receipt are equally normal ways to record money.
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FloatingActionButton(onClick = onScanClick) {
                    Icon(
                        imageVector = Icons.Filled.PhotoCamera,
                        contentDescription = stringResource(R.string.fab_scan_receipt),
                    )
                }
                FloatingActionButton(onClick = onAddClick) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = stringResource(R.string.fab_add_transaction),
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            BalanceCard(balanceMinor = state.balanceMinor)

            if (state.transactions.isEmpty()) {
                if (state.isLoading) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) { /* Slice 1: no spinner yet; a later slice adds one. */ }
                } else {
                    EmptyState(
                        message = stringResource(R.string.dashboard_empty),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(
                        items = state.transactions,
                        key = { it.id },
                    ) { txn ->
                        TransactionRow(txn)
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun BalanceCard(
    balanceMinor: Long,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = stringResource(R.string.dashboard_balance_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                text = Money.format(balanceMinor),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun TransactionRow(
    txn: Transaction,
    modifier: Modifier = Modifier,
) {
    val amountColor = if (txn.kind == TransactionKind.INCOME) IncomeGreen else ExpenseRed
    val timestamp = remember(txn.occurredAt) { TimestampFormat.format(txn.occurredAt) }
    val subtitle = txn.note?.takeIf { it.isNotBlank() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = txn.merchant,
                style = MaterialTheme.typography.titleMedium,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = timestamp,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (subtitle != null) {
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Text(
            text = Money.formatSignedByKind(txn.amountMinor, txn.kind),
            style = MaterialTheme.typography.titleMedium,
            color = amountColor,
        )
    }
}

@Composable
private fun EmptyState(
    message: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(32.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun DashboardPreview() {
    HisabKoraTheme {
        DashboardContent(
            state = DashboardUiState(
                isLoading = false,
                balanceMinor = 12_345L,
                transactions = listOf(
                    Transaction(
                        id = UUID.randomUUID(),
                        kind = TransactionKind.INCOME,
                        amountMinor = 25_000L,
                        currency = "BDT",
                        merchant = "Freelance payment",
                        note = "March invoice",
                        occurredAt = Instant.now(),
                    ),
                    Transaction(
                        id = UUID.randomUUID(),
                        kind = TransactionKind.EXPENSE,
                        amountMinor = 1_250L,
                        currency = "BDT",
                        merchant = "bKash — groceries",
                        note = null,
                        occurredAt = Instant.now(),
                    ),
                ),
            ),
            onAddClick = {},
            onScanClick = {},
        )
    }
}