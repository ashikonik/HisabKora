package com.hisabkora.app.presentation.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.hisabkora.app.presentation.components.CategoryAvatar
import com.hisabkora.app.presentation.theme.ExpenseRed
import com.hisabkora.app.presentation.theme.IncomeGreen
import com.hisabkora.app.presentation.util.Money
import com.hisabkora.app.presentation.util.TimestampFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun DashboardScreen(
    onAddClick: () -> Unit,
    onScanClick: () -> Unit,
    onAccountClick: () -> Unit,
    onSyncTap: () -> Unit,
    onTransactionClick: (String) -> Unit = {},
    initialAccountFilter: AccountTag? = null,
    onConsumeAccountFilter: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(initialAccountFilter) {
        if (initialAccountFilter != null) {
            viewModel.onSelectAccount(initialAccountFilter)
            onConsumeAccountFilter()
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
        onPreviousMonth = viewModel::previousMonth,
        onNextMonth = viewModel::nextMonth,
        onClearMonth = viewModel::clearMonthFilter,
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
    onPreviousMonth: () -> Unit = {},
    onNextMonth: () -> Unit = {},
    onClearMonth: () -> Unit = {},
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
            BalanceCard(
                balanceMinor = state.balanceMinor,
                incomeMinor = state.visibleIncomeMinor,
                expenseMinor = state.visibleExpenseMinor,
                selectedMonth = state.selectedMonth,
                onPreviousMonth = onPreviousMonth,
                onNextMonth = onNextMonth,
                onClearMonth = onClearMonth,
            )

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
                val zone = remember { ZoneId.systemDefault() }
                val today = remember { LocalDate.now(zone) }
                val yesterday = remember(today) { today.minusDays(1) }
                val headerFormatter = remember { DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()) }
                val grouped = remember(state.transactions, today) {
                    state.transactions.groupBy { tx -> tx.occurredAt.atZone(zone).toLocalDate() }
                }

                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    grouped.forEach { (date, rows) ->
                        item(key = "header-$date") {
                            val headerLabel = when (date) {
                                today -> stringResource(R.string.dashboard_date_today)
                                yesterday -> stringResource(R.string.dashboard_date_yesterday)
                                else -> date.format(headerFormatter)
                            }
                            Text(
                                text = headerLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 8.dp),
                            )
                        }
                        items(
                            items = rows,
                            key = { it.id },
                        ) { txn ->
                            TransactionRow(
                                txn = txn,
                                onClick = { onTransactionClick(txn.id.toString()) },
                            )
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp))
                        }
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
    incomeMinor: Long = 0L,
    expenseMinor: Long = 0L,
    selectedMonth: YearMonth? = null,
    onPreviousMonth: () -> Unit = {},
    onNextMonth: () -> Unit = {},
    onClearMonth: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val monthFormatter = remember { DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault()) }
    val periodLabel = selectedMonth?.format(monthFormatter)
        ?: stringResource(R.string.dashboard_all_months)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.dashboard_balance_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onPreviousMonth,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Previous month",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Text(
                        text = periodLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .clickable(enabled = selectedMonth != null, onClick = onClearMonth)
                            .padding(horizontal = 4.dp),
                    )
                    IconButton(
                        onClick = onNextMonth,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Next month",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
            Text(
                text = Money.format(balanceMinor),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(
                            text = stringResource(R.string.analytics_income),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "+${Money.format(incomeMinor)}",
                            style = MaterialTheme.typography.titleSmall,
                            color = IncomeGreen,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(
                            text = stringResource(R.string.analytics_expense),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "−${Money.format(expenseMinor)}",
                            style = MaterialTheme.typography.titleSmall,
                            color = ExpenseRed,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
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
        add(txn.category.label)
        add(txn.accountTag.label)
        add(txn.source.name)
        add(timestamp)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryAvatar(category = txn.category, size = 40.dp)
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = txn.merchant,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!txn.receiptPath.isNullOrBlank()) {
                    Icon(
                        imageVector = Icons.Filled.AttachFile,
                        contentDescription = stringResource(R.string.label_saved_receipt),
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Text(
                text = metaParts.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            txn.note?.takeIf { it.isNotBlank() }?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.width(4.dp))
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
    val (label, dotColor, isError) = when {
        syncState.failed > 0 -> Triple(stringResource(R.string.sync_state_failed), ExpenseRed, true)
        syncState.inFlight -> Triple(stringResource(R.string.sync_state_in_flight), MaterialTheme.colorScheme.primary, false)
        syncState.pending > 0 -> Triple(stringResource(R.string.sync_state_pending, syncState.pending), MaterialTheme.colorScheme.secondary, false)
        syncState.connectivity == Connectivity.OFFLINE -> Triple(stringResource(R.string.sync_state_offline), MaterialTheme.colorScheme.onSurfaceVariant, false)
        else -> Triple(stringResource(R.string.sync_state_synced), IncomeGreen, false)
    }

    Card(
        onClick = onTap,
        shape = RoundedCornerShape(14.dp),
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
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isError) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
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
