package com.hisabkora.app.presentation.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.hisabkora.app.R
import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.presentation.accounts.AccountsScreen
import com.hisabkora.app.presentation.analytics.AnalyticsScreen
import com.hisabkora.app.presentation.auth.AuthScreen
import com.hisabkora.app.presentation.backup.BackupScreen
import com.hisabkora.app.presentation.category.CategoryRulesScreen
import com.hisabkora.app.presentation.dashboard.DashboardScreen
import com.hisabkora.app.presentation.detail.TransactionDetailScreen
import com.hisabkora.app.presentation.entry.EntryScreen
import com.hisabkora.app.presentation.ocr.OcrReviewScreen
import com.hisabkora.app.presentation.ocr.OcrScanScreen
import com.hisabkora.app.presentation.review.NeedsReviewScreen
import com.hisabkora.app.presentation.theme.cardSurfaceColor
import java.net.URLDecoder
import java.net.URLEncoder

object Routes {
    const val DASHBOARD = "dashboard"
    const val ACCOUNTS = "accounts"
    const val ANALYTICS = "analytics"
    const val ENTRY = "entry"
    const val ENTRY_EDIT = "entry/edit/{id}"
    const val DETAIL = "transaction/{id}"
    const val CATEGORY_RULES = "category-rules"
    const val NEEDS_REVIEW = "needs-review"
    const val BACKUP = "backup"
    const val OCR_SCAN = "ocr/scan"
    const val AUTH = "auth"
    const val OCR_REVIEW = "ocr/review?raw={raw}&staged={staged}"
    const val ENTRY_SEEDED = "entry?amount={amount}&merchant={merchant}&date={date}"

    fun detail(id: String): String = "transaction/$id"

    fun entryEdit(id: String): String = "entry/edit/$id"

    fun ocrReview(rawText: String, stagedPath: String?): String {
        val r = URLEncoder.encode(rawText, "UTF-8")
        val s = URLEncoder.encode(stagedPath.orEmpty(), "UTF-8")
        return "ocr/review?raw=$r&staged=$s"
    }

    fun entrySeeded(amount: String, merchant: String, dateMillis: Long?): String {
        val a = URLEncoder.encode(amount, "UTF-8")
        val m = URLEncoder.encode(merchant, "UTF-8")
        val d = dateMillis?.toString() ?: ""
        return "entry?amount=$a&merchant=$m&date=$d"
    }
}

@Composable
fun HisabKoraNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    onSyncTap: () -> Unit = {},
    navBadgeViewModel: NavBadgeViewModel = hiltViewModel(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    var selectedAccountFilter by remember { mutableStateOf<AccountTag?>(null) }
    val reviewCount by navBadgeViewModel.reviewActionableCount.collectAsStateWithLifecycle()

    val showBottomBar = currentRoute == Routes.DASHBOARD ||
        currentRoute == Routes.ACCOUNTS ||
        currentRoute == Routes.ANALYTICS ||
        currentRoute == Routes.NEEDS_REVIEW

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                val navItemColors = NavigationBarItemDefaults.colors(
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                    )
                    NavigationBar(
                        containerColor = cardSurfaceColor(),
                        tonalElevation = 0.dp,
                    ) {
                        NavigationBarItem(
                            selected = currentRoute == Routes.DASHBOARD,
                            colors = navItemColors,
                            onClick = {
                                navController.navigate(Routes.DASHBOARD) {
                                    popUpTo(Routes.DASHBOARD) { inclusive = true }
                                    launchSingleTop = true
                                }
                            },
                            icon = { Icon(Icons.Filled.Home, contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_home)) },
                        )
                        NavigationBarItem(
                            selected = currentRoute == Routes.ACCOUNTS,
                            colors = navItemColors,
                            onClick = {
                                navController.navigate(Routes.ACCOUNTS) {
                                    popUpTo(Routes.DASHBOARD)
                                    launchSingleTop = true
                                }
                            },
                            icon = { Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_accounts)) },
                        )
                        NavigationBarItem(
                            selected = currentRoute == Routes.ANALYTICS,
                            colors = navItemColors,
                            onClick = {
                                navController.navigate(Routes.ANALYTICS) {
                                    popUpTo(Routes.DASHBOARD)
                                    launchSingleTop = true
                                }
                            },
                            icon = { Icon(Icons.Filled.BarChart, contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_analytics)) },
                        )
                        NavigationBarItem(
                            selected = currentRoute == Routes.NEEDS_REVIEW,
                            colors = navItemColors,
                            onClick = {
                                navController.navigate(Routes.NEEDS_REVIEW) {
                                    popUpTo(Routes.DASHBOARD)
                                    launchSingleTop = true
                                }
                            },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (reviewCount > 0) {
                                            Badge(
                                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                                contentColor = MaterialTheme.colorScheme.onSurface,
                                            ) {
                                                Text(if (reviewCount > 99) "99+" else reviewCount.toString())
                                            }
                                        }
                                    },
                                ) {
                                    Icon(Icons.Filled.Notifications, contentDescription = null)
                                }
                            },
                            label = { Text(stringResource(R.string.nav_review)) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.DASHBOARD,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(Routes.DASHBOARD) {
                DashboardScreen(
                    onAddClick = { navController.navigate(Routes.ENTRY) },
                    onScanClick = { navController.navigate(Routes.OCR_SCAN) },
                    onAccountClick = { navController.navigate(Routes.AUTH) },
                    onSyncTap = onSyncTap,
                    onTransactionClick = { id -> navController.navigate(Routes.detail(id)) },
                    initialAccountFilter = selectedAccountFilter,
                    onConsumeAccountFilter = { selectedAccountFilter = null },
                )
            }

            composable(Routes.ACCOUNTS) {
                AccountsScreen(
                    onAccountSelect = { tag ->
                        selectedAccountFilter = tag
                        navController.navigate(Routes.DASHBOARD) {
                            popUpTo(Routes.DASHBOARD) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }

            composable(Routes.ANALYTICS) {
                AnalyticsScreen(
                    onTransactionClick = { id -> navController.navigate(Routes.detail(id)) },
                )
            }

            composable(Routes.AUTH) {
                AuthScreen(
                    onSignedIn = { navController.popBackStack(Routes.DASHBOARD, inclusive = false) },
                    onCancel = { navController.popBackStack() },
                    onSyncNow = onSyncTap,
                    onOpenCategoryRules = { navController.navigate(Routes.CATEGORY_RULES) },
                    onOpenBackup = { navController.navigate(Routes.BACKUP) },
                )
            }

            composable(Routes.BACKUP) {
                BackupScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.CATEGORY_RULES) {
                CategoryRulesScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.NEEDS_REVIEW) {
                NeedsReviewScreen(
                    onOpenTransaction = { id -> navController.navigate(Routes.entryEdit(id)) },
                )
            }

            composable(
                route = Routes.DETAIL,
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                TransactionDetailScreen(
                    transactionId = id,
                    onBack = { navController.popBackStack() },
                    onEdit = { editId -> navController.navigate(Routes.entryEdit(editId)) },
                )
            }

            composable(Routes.ENTRY) {
                EntryScreen(
                    onSaved = { navController.popBackStack() },
                    onCancel = { navController.popBackStack() },
                )
            }

            composable(
                route = Routes.ENTRY_EDIT,
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                EntryScreen(
                    editTransactionId = id,
                    onSaved = { navController.popBackStack() },
                    onCancel = { navController.popBackStack() },
                )
            }

            composable(Routes.OCR_SCAN) {
                OcrScanScreen(
                    onRecognised = { rawText, stagedPath ->
                        navController.navigate(Routes.ocrReview(rawText, stagedPath))
                    },
                    onEnterManually = {
                        navController.navigate(Routes.ENTRY) {
                            popUpTo(Routes.OCR_SCAN) { inclusive = true }
                        }
                    },
                )
            }

            composable(
                route = Routes.OCR_REVIEW,
                arguments = listOf(
                    navArgument("raw") { type = NavType.StringType },
                    navArgument("staged") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { entry ->
                val raw = URLDecoder.decode(entry.arguments?.getString("raw").orEmpty(), "UTF-8")
                val staged = URLDecoder.decode(entry.arguments?.getString("staged").orEmpty(), "UTF-8")
                    .takeIf { it.isNotBlank() }
                OcrReviewScreen(
                    rawText = raw,
                    stagedReceiptPath = staged,
                    onSaved = { navController.popBackStack(Routes.DASHBOARD, inclusive = false) },
                    onRetake = {
                        navController.navigate(Routes.OCR_SCAN) {
                            popUpTo(Routes.OCR_REVIEW) { inclusive = true }
                        }
                    },
                    onEnterManually = { seed ->
                        navController.navigate(
                            Routes.entrySeeded(seed.amountText, seed.merchant, seed.occurredAtMillis),
                        ) {
                            popUpTo(Routes.OCR_SCAN) { inclusive = true }
                        }
                    },
                )
            }

            composable(
                route = Routes.ENTRY_SEEDED,
                arguments = listOf(
                    navArgument("amount") { type = NavType.StringType; defaultValue = "" },
                    navArgument("merchant") { type = NavType.StringType; defaultValue = "" },
                    navArgument("date") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { entry ->
                val args = entry.arguments
                val amount = URLDecoder.decode(args?.getString("amount").orEmpty(), "UTF-8")
                val merchant = URLDecoder.decode(args?.getString("merchant").orEmpty(), "UTF-8")
                val date = args?.getString("date")?.toLongOrNull()
                EntryScreen(
                    initialAmount = amount,
                    initialMerchant = merchant,
                    initialOccurredAtMillis = date,
                    onSaved = { navController.popBackStack(Routes.DASHBOARD, inclusive = false) },
                    onCancel = { navController.popBackStack() },
                )
            }
        }
    }
}
