package com.hisabkora.app.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.hisabkora.app.presentation.dashboard.DashboardScreen
import com.hisabkora.app.presentation.entry.EntryScreen

/**
 * Slice 1 navigation: two destinations, no arguments.
 * Slice 5 expands this to the full graph (groups, reports, settings).
 */
object Routes {
    const val DASHBOARD = "dashboard"
    const val ENTRY = "entry"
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
            )
        }
        composable(Routes.ENTRY) {
            EntryScreen(
                onSaved = { navController.popBackStack() },
                onCancel = { navController.popBackStack() },
            )
        }
    }
}