package com.faresblur.features.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * AMOLED-first dark theme. The product is intentionally dark-only: a light theme would
 * weaken the protective visual language and is not part of the design brief.
 */
private val FaresColorScheme = darkColorScheme(
    primary = AccentPrimary,
    onPrimary = TextPrimary,
    primaryContainer = BgSecondary,
    onPrimaryContainer = AccentSecondary,
    secondary = AccentSecondary,
    onSecondary = BgPrimary,
    background = BgPrimary,
    onBackground = TextPrimary,
    surface = SurfaceCard,
    onSurface = TextPrimary,
    surfaceVariant = BgSecondary,
    onSurfaceVariant = TextSecondary,
    outline = BorderSubtle,
    outlineVariant = BorderSubtle,
    error = ToneDanger,
    onError = TextPrimary,
)

@Composable
fun FaresBlurTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }
    // darkTheme is accepted for API symmetry; the palette stays AMOLED dark by design.
    @Suppress("UNUSED_EXPRESSION")
    darkTheme
    MaterialTheme(
        colorScheme = FaresColorScheme,
        typography = FaresTypography,
        content = content,
    )
}
