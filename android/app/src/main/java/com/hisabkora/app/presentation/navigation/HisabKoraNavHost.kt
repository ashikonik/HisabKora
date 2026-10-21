package com.hisabkora.app.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.hisabkora.app.presentation.dashboard.DashboardScreen
import com.hisabkora.app.presentation.entry.EntryScreen
import com.hisabkora.app.presentation.ocr.OcrReviewScreen
import com.hisabkora.app.presentation.ocr.OcrScanScreen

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
    const val OCR_REVIEW = "ocr/review"
}

@Composable
fun HisabKoraNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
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
                onRecognised = { navController.navigate(Routes.OCR_REVIEW) },
                onEnterManually = {
                    // Manual entry replaces the scan in the back stack, so Back
                    // from the form returns to the dashboard rather than
                    // dropping the user back into an abandoned camera session.
                    navController.navigate(Routes.ENTRY) {
                        popUpTo(Routes.OCR_SCAN) { inclusive = true }
                    }
                },
            )
        }

        composable(Routes.OCR_REVIEW) {
            OcrReviewScreen(
                onSaved = { navController.popBackStack(Routes.DASHBOARD, inclusive = false) },
                onRetake = {
                    // Replace review with a fresh scan; a retake should not be
                    // able to return to the already-reviewed result.
                    navController.navigate(Routes.OCR_SCAN) {
                        popUpTo(Routes.OCR_REVIEW) { inclusive = true }
                    }
                },
                onEnterManually = {
                    navController.navigate(Routes.ENTRY) {
                        popUpTo(Routes.OCR_SCAN) { inclusive = true }
                    }
                },
            )
        }
    }
}