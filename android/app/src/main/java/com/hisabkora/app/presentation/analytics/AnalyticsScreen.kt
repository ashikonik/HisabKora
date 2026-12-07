package com.hisabkora.app.presentation.analytics

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisabkora.app.R
import com.hisabkora.app.domain.analytics.CategoryBreakdownItem
import com.hisabkora.app.domain.analytics.DailySpendPoint
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.presentation.components.PrototypeCard
import com.hisabkora.app.presentation.components.PrototypePillChip
import com.hisabkora.app.presentation.components.PrototypeSecondaryButton
import com.hisabkora.app.presentation.components.PrototypeTabHeader
import com.hisabkora.app.presentation.theme.expenseTextColor
import com.hisabkora.app.presentation.theme.incomeTextColor
import com.hisabkora.app.presentation.util.Money
import com.hisabkora.app.presentation.util.TimestampFormat
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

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
        contentWindowInsets = WindowInsets(0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { PrototypeTabHeader(title = stringResource(R.string.analytics_title)) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "month-pill") {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            IconButton(
                                onClick = viewModel::previousMonth,
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = "Previous month",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Text(
                                text = state.month.format(monthFormatter),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                            IconButton(
                                onClick = viewModel::nextMonth,
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Next month",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (state.summary.transactions.isEmpty()) {
                item(key = "empty-month") {
                    PrototypeCard {
                        Text(
                            text = stringResource(R.string.analytics_empty_month),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                item(key = "month-glance") {
                    MonthAtGlanceCard(
                        incomeMinor = state.summary.totalIncomeMinor,
                        expenseMinor = state.summary.totalExpenseMinor,
                        netMinor = state.summary.netMinor,
                    )
                }

                if (state.summary.categoryBreakdown.isNotEmpty()) {
                    item(key = "category-bars") {
                        WhereMoneyWentCard(
                            breakdown = state.summary.categoryBreakdown,
                            selectedCategory = state.selectedCategory,
                            onSelectCategory = viewModel::toggleCategoryFilter,
                        )
                    }
                }

                item(key = "daily-spending") {
                    DailySpendingCard(points = state.summary.dailyPoints)
                }

                item(key = "export-pills") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PrototypeSecondaryButton(
                            text = stringResource(R.string.analytics_export_pdf),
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
                        )
                        PrototypeSecondaryButton(
                            text = "Excel (.xlsx)",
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
                        )
                    }
                }

                exportError?.let { err ->
                    item(key = "export-err") {
                        Text(
                            text = err,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                item(key = "tx-header") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = state.selectedCategory?.label ?: stringResource(R.string.analytics_all_categories),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (state.selectedCategory != null) {
                            PrototypePillChip(
                                text = "${stringResource(R.string.action_clear)} ×",
                                selected = true,
                                onClick = viewModel::clearCategoryFilter,
                            )
                        }
                    }
                }

                item(key = "tx-card") {
                    PrototypeCard(contentPadding = PaddingValues(0.dp)) {
                        state.visibleTransactions.forEachIndexed { idx, tx ->
                            AnalyticsTxRow(
                                tx = tx,
                                onClick = { onTransactionClick(tx.id.toString()) },
                            )
                            if (idx < state.visibleTransactions.lastIndex) {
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

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun MonthAtGlanceCard(
    incomeMinor: Long,
    expenseMinor: Long,
    netMinor: Long,
) {
    val scaleMax = maxOf(incomeMinor, expenseMinor, 1L).toFloat()
    val incomeFrac = (incomeMinor.toFloat() / scaleMax).coerceIn(0f, 1f)
    val expenseFrac = (expenseMinor.toFloat() / scaleMax).coerceIn(0f, 1f)

    PrototypeCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Your month at a glance",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (incomeMinor > 0L) {
                    val savingsPct = ((netMinor.toDouble() / incomeMinor.toDouble()) * 100.0).roundToInt()
                    val label = if (savingsPct >= 0) "$savingsPct% saved" else "${-savingsPct}% deficit"
                    val labelColor = if (savingsPct >= 0) MaterialTheme.colorScheme.primary else expenseTextColor()
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = labelColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.analytics_income),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "+ ${Money.format(incomeMinor)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = incomeTextColor(),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(incomeFrac.coerceAtLeast(if (incomeMinor > 0) 0.04f else 0f))
                            .clip(RoundedCornerShape(999.dp))
                            .background(incomeTextColor()),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.analytics_expense),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "− ${Money.format(expenseMinor)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = expenseTextColor(),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(expenseFrac.coerceAtLeast(if (expenseMinor > 0) 0.04f else 0f))
                            .clip(RoundedCornerShape(999.dp))
                            .background(expenseTextColor()),
                    )
                }
            }
        }
    }
}

@Composable
private fun WhereMoneyWentCard(
    breakdown: List<CategoryBreakdownItem>,
    selectedCategory: TransactionCategory?,
    onSelectCategory: (TransactionCategory) -> Unit,
) {
    PrototypeCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Where your money went",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            breakdown.forEach { item ->
                val selected = selectedCategory == item.category
                val pct = (item.share * 100f).roundToInt()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelectCategory(item.category) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = item.category.label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(0.42f),
                    )
                    Box(
                        modifier = Modifier
                            .weight(0.43f)
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(item.share.coerceIn(0.03f, 1f))
                                .clip(RoundedCornerShape(999.dp))
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                    Text(
                        text = "$pct%",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(0.15f),
                    )
                }
            }
        }
    }
}

@Composable
private fun DailySpendingCard(points: List<DailySpendPoint>) {
    val maxExpense = remember(points) { points.maxOfOrNull { it.expenseMinor }?.coerceAtLeast(1L) ?: 1L }
    val barColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)

    PrototypeCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Daily spending",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Peak ${Money.format(maxExpense)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp),
            ) {
                if (points.isEmpty()) return@Canvas
                val slotWidth = size.width / points.size.toFloat()
                val barWidth = (slotWidth * 0.65f).coerceAtLeast(3f)
                val rad = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                points.forEachIndexed { index, pt ->
                    val x = index * slotWidth + (slotWidth - barWidth) / 2f
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(x, 0f),
                        size = Size(barWidth, size.height),
                        cornerRadius = rad,
                    )
                    if (pt.expenseMinor > 0L) {
                        val ratio = pt.expenseMinor.toFloat() / maxExpense.toFloat()
                        val barH = (size.height * ratio).coerceAtLeast(6f)
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(x, size.height - barH),
                            size = Size(barWidth, barH),
                            cornerRadius = rad,
                        )
                    }
                }
            }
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
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = tx.merchant,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "${tx.category.label} · ${tx.accountTag.label} · ${TimestampFormat.format(tx.occurredAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val isIncome = tx.kind == TransactionKind.INCOME
        Text(
            text = Money.formatSignedByKind(tx.amountMinor, tx.kind),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = if (isIncome) incomeTextColor() else expenseTextColor(),
        )
    }
}
