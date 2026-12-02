package com.hisabkora.app.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.hisabkora.app.domain.ocr.ParsedReceipt
import com.hisabkora.app.presentation.auth.AuthScreen
import com.hisabkora.app.presentation.dashboard.DashboardScreen
import com.hisabkora.app.presentation.entry.EntryScreen
import com.hisabkora.app.presentation.ocr.OcrReviewScreen
import com.hisabkora.app.presentation.ocr.OcrScanScreen
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Navigation graph.
 *
 * Slice 1 had two destinations; Slice 2 adds the receipt-OCR pair. The scan →
 * review pair is a strict sequence: leaving review for a retake re-enters scan,
 * and either path ultimately returns to the dashboard.
 */
object Routes {
    const val DASHBOARD = "dashboard"
    const val ENTRY = "entry"
    const val OCR_SCAN = "ocr/scan"
    const val AUTH = "auth"

    /** Review takes the raw OCR text; parsing happens inside the review VM. */
    const val OCR_REVIEW = "ocr/review?raw={raw}"
    fun ocrReview(rawText: String): String =
        "ocr/review?raw=" + URLEncoder.encode(rawText, "UTF-8")

    /** Manual entry can be seeded with whatever the scan managed to read. */
    const val ENTRY_SEEDED = "entry?amount={amount}&merchant={merchant}&date={date}"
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
) {
    NavHost(
        navController = navController,
        startDestination = Routes.DASHBOARD,
        modifier = modifier,
    ) {
        composable(Routes.DASHBOARD) {
            DashboardScreen(
                onAddClick = { navController.navigate(Routes.ENTRY) },
                onScanClick = { navController.navigate(Routes.OCR_SCAN) },
                onAccountClick = { navController.navigate(Routes.AUTH) },
                onSyncTap = onSyncTap,
            )
        }

        composable(Routes.AUTH) {
            AuthScreen(
                onSignedIn = { navController.popBackStack(Routes.DASHBOARD, inclusive = false) },
                onCancel = { navController.popBackStack() },
            )
        }

        composable(Routes.ENTRY) {
            EntryScreen(
                onSaved = { navController.popBackStack() },
                onCancel = { navController.popBackStack() },
            )
        }

        composable(Routes.OCR_SCAN) {
            OcrScanScreen(
                onRecognised = { rawText ->
                    navController.navigate(Routes.ocrReview(rawText))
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
            arguments = listOf(navArgument("raw") { type = NavType.StringType }),
        ) { entry ->
            val raw = URLDecoder.decode(entry.arguments?.getString("raw").orEmpty(), "UTF-8")
            OcrReviewScreen(
                rawText = raw,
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