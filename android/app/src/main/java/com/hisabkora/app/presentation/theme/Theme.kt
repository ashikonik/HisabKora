package com.hisabkora.app.presentation.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Material3 theme with a single seed (money-green). Income and expense
 * colours are semantic tokens, not raw red/green, so the palettes stay
 * legible in dark mode and for colour-blind users — the amount text also
 * carries an explicit +/− sign (see Money.formatSignedByKind).
 */

private val Seed = Color(0xFF1F6F3F)
private val SeedDark = Color(0xFF0F4A24)

val IncomeGreen = Color(0xFF1B873F)
val ExpenseRed = Color(0xFFB3261E)

private val LightColors = lightColorScheme(
    primary = Seed,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFA6F2C2),
    onPrimaryContainer = Color(0xFF00210F),
    secondary = Color(0xFF506352),
    background = Color(0xFFFBFDF8),
    surface = Color(0xFFFBFDF8),
    surfaceVariant = Color(0xFFDDE5DB),
    onSurface = Color(0xFF191D19),
    onSurfaceVariant = Color(0xFF414942),
    error = ExpenseRed,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8BD5A8),
    onPrimary = Color(0xFF00391C),
    primaryContainer = SeedDark,
    onPrimaryContainer = Color(0xFFA6F2C2),
    secondary = Color(0xFFB6CCB6),
    background = Color(0xFF191D19),
    surface = Color(0xFF191D19),
    surfaceVariant = Color(0xFF414942),
    onSurface = Color(0xFFE1E3DD),
    onSurfaceVariant = Color(0xFFC0C9BE),
    error = Color(0xFFF2B8B5),
)

@Composable
fun HisabKoraTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val view = LocalView.current

    if (!view.isInEditMode) {
        val context = LocalContext.current
        SideEffect {
            (context as? Activity)?.window?.let { window ->
                window.statusBarColor = colors.background.toArgb()
                WindowCompat.getInsetsController(window, view)
                    .isAppearanceLightStatusBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colors,
        content = content,
    )
}