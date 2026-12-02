package com.hisabkora.app.presentation.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisabkora.app.R
import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.repo.AuthState
import com.hisabkora.app.domain.sync.Connectivity
import com.hisabkora.app.domain.sync.SyncState
import com.hisabkora.app.presentation.theme.ExpenseRed
import com.hisabkora.app.presentation.theme.IncomeGreen
import com.hisabkora.app.presentation.util.Money
import com.hisabkora.app.presentation.util.TimestampFormat

@Composable
fun DashboardScreen(
    onAddClick: () -> Unit,
    onScanClick: () -> Unit,
    onAccountClick: () -> Unit,
    onSyncTap: () -> Unit,
    onTransactionClick: (String) -> Unit = {},
    initialAccountFilter: AccountTag? = null,
    modifier: Modifier = Modifier,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(initialAccountFilter) {
        if (initialAccountFilter != null) {
            viewModel.onSelectAccount(initialAccountFilter)
        }
    }

    DashboardContent(
        state = state,
        onAddClick = onAddClick,
        onScanClick = onScanClick,
        onAccountClick = onAccountClick,
        onSyncTap = onSyncTap,
        onTransactionClick = onTransactionClick,
        onSearchQueryChange = viewModel::onSearchQueryChange,
        onSelectCategory = viewModel::onSelectCategory,
        onSelectAccount = viewModel::onSelectAccount,
        onToggleUncategorised = viewModel::onToggleUncategorisedOnly,
        onClearFilters = viewModel::clearFilters,
        onDismissRecoveryCode = viewModel::dismissRecoveryCode,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardContent(
    state: DashboardUiState,
    onAddClick: () -> Unit,
    onScanClick: () -> Unit,
    onAccountClick: () -> Unit,
    onSyncTap: () -> Unit,
    onTransactionClick: (String) -> Unit = {},
    onSearchQueryChange: (String) -> Unit = {},
    onSelectCategory: (TransactionCategory?) -> Unit = {},
    onSelectAccount: (AccountTag?) -> Unit = {},
    onToggleUncategorised: () -> Unit = {},
    onClearFilters: () -> Unit = {},
    onDismissRecoveryCode: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.dashboard_title)) },
                actions = {
                    TextButton(onClick = onAccountClick) {
                        Text(
                            when (val auth = state.authState) {
                                is AuthState.SignedIn -> auth.email
                                AuthState.SignedOut -> stringResource(R.string.auth_action_sign_in)
                            },
                        )
                    }
                },
            )
        },
        floatingActionButton = {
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

            state.syncState?.let { sync ->
                SyncChip(syncState = sync, onTap = onSyncTap)
            }

            state.oneTimeRecoveryCode?.let { recoveryCode ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Save offline recovery code (shown once):",
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Text(
                                text = recoveryCode,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        TextButton(onClick = onDismissRecoveryCode) {
                            Text("I saved it")
                        }
                    }
                }
            }

            FilterControls(
                searchQuery = state.searchQuery,
                selectedCategory = state.selectedCategory,
                selectedAccount = state.selectedAccount,
                onlyUncategorised = state.onlyUncategorised,
                onSearchQueryChange = onSearchQueryChange,
                onSelectCategory = onSelectCategory,
                onSelectAccount = onSelectAccount,
                onToggleUncategorised = onToggleUncategorised,
                onClearFilters = onClearFilters,
            )

            if (state.transactions.isEmpty()) {
                if (!state.isLoading) {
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
                        TransactionRow(
                            txn = txn,
                            onClick = { onTransactionClick(txn.id.toString()) },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterControls(
    searchQuery: String,
    selectedCategory: TransactionCategory?,
    selectedAccount: AccountTag?,
    onlyUncategorised: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onSelectCategory: (TransactionCategory?) -> Unit,
    onSelectAccount: (AccountTag?) -> Unit,
    onToggleUncategorised: () -> Unit,
    onClearFilters: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = { Text(stringResource(R.string.dashboard_search_hint)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_clear))
                    }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val hasFilter = selectedCategory != null || selectedAccount != null || onlyUncategorised
            FilterChip(
                selected = !hasFilter,
                onClick = onClearFilters,
                label = { Text(stringResource(R.string.filter_all)) },
            )
            FilterChip(
                selected = onlyUncategorised,
                onClick = onToggleUncategorised,
                label = { Text(TransactionCategory.UNCATEGORISED.label) },
            )
            if (selectedAccount != null) {
                FilterChip(
                    selected = true,
                    onClick = { onSelectAccount(null) },
                    label = { Text("${selectedAccount.label} ×") },
                )
            }
            listOf(
                TransactionCategory.FOOD,
                TransactionCategory.TRANSPORT,
                TransactionCategory.UTILITIES,
                TransactionCategory.SHOPPING,
                TransactionCategory.MOBILE_RECHARGE,
            ).forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { onSelectCategory(if (selectedCategory == cat) null else cat) },
                    label = { Text(cat.label) },
                )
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
            .padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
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
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val amountColor = if (txn.kind == TransactionKind.INCOME) IncomeGreen else ExpenseRed
    val timestamp = remember(txn.occurredAt) { TimestampFormat.format(txn.occurredAt) }
    val metaParts = buildList {
        add(timestamp)
        add(txn.category.label)
        add(txn.accountTag.label)
        add(txn.source.name)
        txn.note?.takeIf { it.isNotBlank() }?.let { add(it) }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = txn.merchant,
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = metaParts.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = Money.formatSignedByKind(txn.amountMinor, txn.kind),
            style = MaterialTheme.typography.titleMedium,
            color = amountColor,
        )
    }
}

@Composable
private fun SyncChip(
    syncState: SyncState,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (label, isError) = when {
        syncState.failed > 0 -> stringResource(R.string.sync_state_failed) to true
        syncState.inFlight -> stringResource(R.string.sync_state_in_flight) to false
        syncState.pending > 0 -> stringResource(R.string.sync_state_pending, syncState.pending) to false
        syncState.connectivity == Connectivity.OFFLINE -> stringResource(R.string.sync_state_offline) to false
        else -> stringResource(R.string.sync_state_synced) to false
    }

    Card(
        onClick = onTap,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isError) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
        ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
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
