package com.hisabkora.app.presentation.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.hisabkora.app.presentation.components.PrototypeCard
import com.hisabkora.app.presentation.components.PrototypeFieldCard
import com.hisabkora.app.presentation.components.PrototypePillChip
import com.hisabkora.app.presentation.components.PrototypeTabHeader
import com.hisabkora.app.presentation.theme.cardSurfaceColor
import com.hisabkora.app.presentation.theme.expenseTextColor
import com.hisabkora.app.presentation.theme.incomeTextColor
import com.hisabkora.app.presentation.util.Money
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
    val accountBadgeText = when (val auth = state.authState) {
        is AuthState.SignedIn -> auth.email
        AuthState.SignedOut -> stringResource(R.string.auth_action_sign_in)
    }

    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }
    val yesterday = remember(today) { today.minusDays(1) }
    val headerDateFormatter = remember { DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.getDefault()) }
    val grouped = remember(state.transactions, today) {
        state.transactions.groupBy { tx -> tx.occurredAt.atZone(zone).toLocalDate() }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            PrototypeTabHeader(
                title = stringResource(R.string.dashboard_title),
                trailingPillText = accountBadgeText,
                onTrailingClick = onAccountClick,
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                state.syncState?.let { sync ->
                    item(key = "sync-pill") {
                        SyncPillRow(
                            syncState = sync,
                            onTap = onSyncTap,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }

                item(key = "balance-hero") {
                    BalanceCard(
                        balanceMinor = state.balanceMinor,
                        incomeMinor = state.visibleIncomeMinor,
                        expenseMinor = state.visibleExpenseMinor,
                        selectedMonth = state.selectedMonth,
                        onPreviousMonth = onPreviousMonth,
                        onNextMonth = onNextMonth,
                        onClearMonth = onClearMonth,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }

                state.oneTimeRecoveryCode?.let { recoveryCode ->
                    item(key = "recovery-banner") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Save offline recovery code (shown once):",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                    Text(
                                        text = recoveryCode,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                                TextButton(onClick = onDismissRecoveryCode) {
                                    Text("I saved it")
                                }
                            }
                        }
                    }
                }

                item(key = "filters") {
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
                }

                item(key = "recent-header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Recent activity",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${state.transactions.size} entries",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (state.transactions.isEmpty() && !state.isLoading) {
                    item(key = "empty") {
                        PrototypeCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                            Text(
                                text = stringResource(R.string.dashboard_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 20.dp),
                            )
                        }
                    }
                } else {
                    grouped.forEach { (date, rows) ->
                        val dateText = date.format(headerDateFormatter)
                        val groupLabel = when (date) {
                            today -> "TODAY · $dateText"
                            yesterday -> "YESTERDAY · $dateText"
                            else -> dateText
                        }
                        item(key = "day-$date") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = groupLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                                PrototypeCard(
                                    cornerRadius = 16.dp,
                                    contentPadding = PaddingValues(0.dp),
                                ) {
                                    rows.forEachIndexed { idx, txn ->
                                        TransactionRow(
                                            txn = txn,
                                            onClick = { onTransactionClick(txn.id.toString()) },
                                        )
                                        if (idx < rows.lastIndex) {
                                            HorizontalDivider(
                                                thickness = 0.5.dp,
                                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                                modifier = Modifier.padding(horizontal = 14.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom floating dual pill action bar matching M1 & D1
            val addContentDescription = stringResource(R.string.fab_add_transaction)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onScanClick,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PhotoCamera,
                        contentDescription = stringResource(R.string.fab_scan_receipt),
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        text = stringResource(R.string.fab_scan_receipt),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = onAddClick,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1.1f)
                        .height(48.dp)
                        .semantics { contentDescription = addContentDescription },
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        text = stringResource(R.string.fab_add_transaction),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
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
    var searchExpanded by remember { mutableStateOf(searchQuery.isNotEmpty()) }
    LaunchedEffect(searchQuery) {
        if (searchQuery.isNotEmpty()) searchExpanded = true
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val hasFilter = selectedCategory != null || selectedAccount != null || onlyUncategorised
            PrototypePillChip(
                text = "Search",
                selected = searchExpanded || searchQuery.isNotEmpty(),
                onClick = {
                    if (searchExpanded && searchQuery.isEmpty()) {
                        searchExpanded = false
                    } else {
                        searchExpanded = true
                    }
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                },
            )
            PrototypePillChip(
                text = stringResource(R.string.filter_all),
                selected = !hasFilter,
                onClick = onClearFilters,
            )
            if (selectedAccount != null) {
                PrototypePillChip(
                    text = "${selectedAccount.label} ×",
                    selected = true,
                    onClick = { onSelectAccount(null) },
                )
            }
            PrototypePillChip(
                text = TransactionCategory.UNCATEGORISED.label,
                selected = onlyUncategorised,
                onClick = onToggleUncategorised,
            )
            listOf(
                TransactionCategory.FOOD,
                TransactionCategory.TRANSPORT,
                TransactionCategory.UTILITIES,
                TransactionCategory.SHOPPING,
                TransactionCategory.MOBILE_RECHARGE,
            ).forEach { cat ->
                PrototypePillChip(
                    text = cat.label,
                    selected = selectedCategory == cat,
                    onClick = { onSelectCategory(if (selectedCategory == cat) null else cat) },
                )
            }
        }

        AnimatedVisibility(visible = searchExpanded || searchQuery.isNotEmpty()) {
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PrototypeFieldCard(
                        label = stringResource(R.string.dashboard_search_hint),
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = "Type merchant or note…",
                        modifier = Modifier.weight(1f),
                    )
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_clear))
                        }
                    }
                }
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

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = cardSurfaceColor(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        IconButton(
                            onClick = onPreviousMonth,
                            modifier = Modifier.size(24.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = "Previous month",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Text(
                            text = periodLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable(enabled = selectedMonth != null, onClick = onClearMonth)
                                .padding(horizontal = 4.dp),
                        )
                        IconButton(
                            onClick = onNextMonth,
                            modifier = Modifier.size(24.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Next month",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
            Text(
                text = Money.format(balanceMinor),
                fontSize = 34.sp,
                lineHeight = 40.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                style = MaterialTheme.typography.displaySmall,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "↙ ${stringResource(R.string.analytics_income)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    )
                    Text(
                        text = "+ ${Money.format(incomeMinor)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "↗ ${stringResource(R.string.analytics_expense)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    )
                    Text(
                        text = "− ${Money.format(expenseMinor)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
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
    val amountColor = if (txn.kind == TransactionKind.INCOME) incomeTextColor() else expenseTextColor()
    val zone = remember { ZoneId.systemDefault() }
    val timeFormatter = remember { DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()) }
    val timeLabel = remember(txn.occurredAt) { txn.occurredAt.atZone(zone).format(timeFormatter) }
    val metaParts = buildList {
        add(timeLabel)
        add(txn.accountTag.label)
        add(txn.source.name)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryAvatar(category = txn.category, size = 40.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = txn.merchant,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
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
        Text(
            text = Money.formatSignedByKind(txn.amountMinor, txn.kind),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = amountColor,
        )
    }
}

@Composable
private fun SyncPillRow(
    syncState: SyncState,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (label, dotColor, isError) = when {
        syncState.failed > 0 -> Triple(stringResource(R.string.sync_state_failed), expenseTextColor(), true)
        syncState.inFlight -> Triple(stringResource(R.string.sync_state_in_flight), MaterialTheme.colorScheme.primary, false)
        syncState.pending > 0 -> Triple(stringResource(R.string.sync_state_pending, syncState.pending), MaterialTheme.colorScheme.secondary, false)
        syncState.connectivity == Connectivity.OFFLINE -> Triple(stringResource(R.string.sync_state_offline), MaterialTheme.colorScheme.onSurfaceVariant, false)
        else -> Triple(stringResource(R.string.sync_state_synced), incomeTextColor(), false)
    }

    Row(modifier = modifier.fillMaxWidth()) {
        Surface(
            onClick = onTap,
            shape = RoundedCornerShape(999.dp),
            color = if (isError) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (syncState.connectivity != Connectivity.OFFLINE && !isError && syncState.pending == 0 && !syncState.inFlight) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = dotColor,
                        modifier = Modifier.size(14.dp),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isError) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            }
        }
    }
}
