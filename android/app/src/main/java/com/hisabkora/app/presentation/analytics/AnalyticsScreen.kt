package com.hisabkora.app.presentation.analytics

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisabkora.app.R
import com.hisabkora.app.domain.analytics.CategoryBreakdownItem
import com.hisabkora.app.domain.analytics.DailySpendPoint
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.presentation.theme.ExpenseRed
import com.hisabkora.app.presentation.theme.IncomeGreen
import com.hisabkora.app.presentation.util.Money
import com.hisabkora.app.presentation.util.TimestampFormat
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ChartPalette = listOf(
    Color(0xFF0F766E),
    Color(0xFF0369A1),
    Color(0xFFD97706),
    Color(0xFFDC2626),
    Color(0xFF7C3AED),
    Color(0xFF059669),
    Color(0xFFDB2777),
    Color(0xFF4B5563),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyticsScreen(
    onTransactionClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AnalyticsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var exportError by remember { mutableStateOf<String?>(null) }
    val monthFormatter = remember { DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US) }

    fun shareFile(uri: Uri, mimeType: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.analytics_title)) })
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = viewModel::previousMonth) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month")
                    }
                    Text(
                        text = state.month.format(monthFormatter),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    IconButton(onClick = viewModel::nextMonth) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month")
                    }
                }
            }

            item {
                SummaryMetricsRow(
                    incomeMinor = state.summary.totalIncomeMinor,
                    expenseMinor = state.summary.totalExpenseMinor,
                    netMinor = state.summary.netMinor,
                )
                if (state.summary.totalIncomeMinor > 0L) {
                    val savingsPct = ((state.summary.netMinor.toDouble() /
                        state.summary.totalIncomeMinor.toDouble()) * 100.0).toInt()
                    Text(
                        text = "Monthly savings rate: $savingsPct%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            exportError = null
                            scope.launch {
                                viewModel.exportPdfUri(context).fold(
                                    onSuccess = { uri ->
                                        shareFile(uri, "application/pdf", "Share PDF Statement")
                                    },
                                    onFailure = { exportError = it.message ?: "PDF export failed" },
                                )
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.analytics_export_pdf))
                    }
                    OutlinedButton(
                        onClick = {
                            exportError = null
                            scope.launch {
                                viewModel.exportXlsxUri(context).fold(
                                    onSuccess = { uri ->
                                        shareFile(
                                            uri,
                                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                            "Share Excel Export",
                                        )
                                    },
                                    onFailure = { exportError = it.message ?: "Excel export failed" },
                                )
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.analytics_export_xlsx))
                    }
                }
            }

            exportError?.let { err ->
                item {
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            if (state.summary.transactions.isEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.analytics_empty_month),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            } else {
                if (state.summary.categoryBreakdown.isNotEmpty()) {
                    item {
                        CategoryDonutCard(
                            breakdown = state.summary.categoryBreakdown,
                            selectedCategory = state.selectedCategory,
                            onSelectCategory = viewModel::toggleCategoryFilter,
                        )
                    }
                }

                item {
                    DailyTrendCard(points = state.summary.dailyPoints)
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = state.selectedCategory?.label ?: stringResource(R.string.analytics_all_categories),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (state.selectedCategory != null) {
                            FilterChip(
                                selected = true,
                                onClick = viewModel::clearCategoryFilter,
                                label = { Text(stringResource(R.string.action_clear)) },
                            )
                        }
                    }
                }

                items(items = state.visibleTransactions, key = { it.id }) { tx ->
                    AnalyticsTxRow(
                        tx = tx,
                        onClick = { onTransactionClick(tx.id.toString()) },
                    )
                    HorizontalDivider()
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SummaryMetricsRow(
    incomeMinor: Long,
    expenseMinor: Long,
    netMinor: Long,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MetricCard(
            label = stringResource(R.string.analytics_income),
            value = Money.format(incomeMinor),
            color = IncomeGreen,
            modifier = Modifier.weight(1f),
        )
        MetricCard(
            label = stringResource(R.string.analytics_expense),
            value = Money.format(expenseMinor),
            color = ExpenseRed,
            modifier = Modifier.weight(1f),
        )
        MetricCard(
            label = stringResource(R.string.analytics_net),
            value = Money.format(netMinor),
            color = if (netMinor >= 0) IncomeGreen else ExpenseRed,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun MetricCard(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(text = label, style = MaterialTheme.typography.labelSmall)
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                color = color,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun CategoryDonutCard(
    breakdown: List<CategoryBreakdownItem>,
    selectedCategory: TransactionCategory?,
    onSelectCategory: (TransactionCategory) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.analytics_category_breakdown),
                style = MaterialTheme.typography.titleSmall,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Canvas(modifier = Modifier.size(124.dp)) {
                    val stroke = 26.dp.toPx()
                    val diameter = size.minDimension - stroke
                    val topLeft = Offset(stroke / 2f, stroke / 2f)
                    val arcSize = Size(diameter, diameter)
                    var startAngle = -90f
                    breakdown.forEachIndexed { idx, item ->
                        val sweep = (item.share * 360f).coerceAtLeast(2f)
                        val color = ChartPalette[idx % ChartPalette.size]
                        drawArc(
                            color = color,
                            startAngle = startAngle,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = stroke),
                        )
                        startAngle += sweep
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    breakdown.forEachIndexed { idx, item ->
                        val color = ChartPalette[idx % ChartPalette.size]
                        val selected = selectedCategory == item.category
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectCategory(item.category) }
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .background(color, CircleShape),
                                )
                                Text(
                                    text = item.category.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                )
                            }
                            Text(
                                text = Money.format(item.amountMinor),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyTrendCard(points: List<DailySpendPoint>) {
    val maxExpense = remember(points) { points.maxOfOrNull { it.expenseMinor }?.coerceAtLeast(1L) ?: 1L }
    val barColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.analytics_daily_trend),
                style = MaterialTheme.typography.titleSmall,
            )
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp),
            ) {
                if (points.isEmpty()) return@Canvas
                val slotWidth = size.width / points.size.toFloat()
                val barWidth = (slotWidth * 0.68f).coerceAtLeast(2f)
                points.forEachIndexed { index, pt ->
                    val x = index * slotWidth + (slotWidth - barWidth) / 2f
                    drawRect(
                        color = trackColor,
                        topLeft = Offset(x, 0f),
                        size = Size(barWidth, size.height),
                    )
                    if (pt.expenseMinor > 0L) {
                        val ratio = pt.expenseMinor.toFloat() / maxExpense.toFloat()
                        val barH = (size.height * ratio).coerceAtLeast(4f)
                        drawRect(
                            color = barColor,
                            topLeft = Offset(x, size.height - barH),
                            size = Size(barWidth, barH),
                        )
                    }
                }
            }
            Text(
                text = "Peak day spend: ${Money.format(maxExpense)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AnalyticsTxRow(
    tx: Transaction,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = tx.merchant, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = "${tx.category.label} · ${tx.accountTag.label} · ${TimestampFormat.format(tx.occurredAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val isIncome = tx.kind == TransactionKind.INCOME
        Text(
            text = if (isIncome) "+${Money.format(tx.amountMinor)}" else "-${Money.format(tx.amountMinor)}",
            style = MaterialTheme.typography.bodyMedium,
            color = if (isIncome) IncomeGreen else ExpenseRed,
        )
    }
}
