package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF222222),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE4E4E4),
    onPrimaryContainer = Color(0xFF161616),
    inversePrimary = Color(0xFFD8D8D8),
    secondary = Color(0xFF4A4A4A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEAEAEA),
    onSecondaryContainer = Color(0xFF1F1F1F),
    tertiary = Color(0xFF5E5E5E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDFDFDF),
    onTertiaryContainer = Color(0xFF1A1A1A),
    background = ClothLightBackground,
    onBackground = ClothLightInk,
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF181818),
    surfaceVariant = Color(0xFFF2F2F2),
    onSurfaceVariant = Color(0xFF555555),
    surfaceTint = Color.Transparent,
    inverseSurface = Color(0xFF222222),
    inverseOnSurface = Color(0xFFF5F5F5),
    error = Color(0xFF3A3A3A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFE2E2E2),
    onErrorContainer = Color(0xFF181818),
    outline = Color(0xFF8A8A8A),
    outlineVariant = Color(0xFFD0D0D0),
    scrim = Color(0x66000000),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFE0E0E0),
    surfaceContainer = Color(0xFFF2F2F2),
    surfaceContainerHigh = Color(0xFFECECEC),
    surfaceContainerHighest = Color(0xFFE4E4E4),
    surfaceContainerLow = Color(0xFFF7F7F7),
    surfaceContainerLowest = Color(0xFFFFFFFF)
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFE6E6E6),
    onPrimary = Color(0xFF141414),
    primaryContainer = Color(0xFF323232),
    onPrimaryContainer = Color(0xFFF0F0F0),
    inversePrimary = Color(0xFF2B2B2B),
    secondary = Color(0xFFC4C4C4),
    onSecondary = Color(0xFF1A1A1A),
    secondaryContainer = Color(0xFF2A2A2A),
    onSecondaryContainer = Color(0xFFE5E5E5),
    tertiary = Color(0xFFB0B0B0),
    onTertiary = Color(0xFF181818),
    tertiaryContainer = Color(0xFF363636),
    onTertiaryContainer = Color(0xFFECECEC),
    background = ClothDarkBackground,
    onBackground = ClothDarkInk,
    surface = Color(0xFF1E1E1E),
    onSurface = Color(0xFFEDEDED),
    surfaceVariant = Color(0xFF2A2A2A),
    onSurfaceVariant = Color(0xFFB5B5B5),
    surfaceTint = Color.Transparent,
    inverseSurface = Color(0xFFE8E8E8),
    inverseOnSurface = Color(0xFF1A1A1A),
    error = Color(0xFFD0D0D0),
    onError = Color(0xFF181818),
    errorContainer = Color(0xFF383838),
    onErrorContainer = Color(0xFFF0F0F0),
    outline = Color(0xFF6E6E6E),
    outlineVariant = Color(0xFF3A3A3A),
    scrim = Color(0x99000000),
    surfaceBright = Color(0xFF2E2E2E),
    surfaceDim = Color(0xFF121212),
    surfaceContainer = Color(0xFF1F1F1F),
    surfaceContainerHigh = Color(0xFF262626),
    surfaceContainerHighest = Color(0xFF303030),
    surfaceContainerLow = Color(0xFF191919),
    surfaceContainerLowest = Color(0xFF0F0F0F)
)

@Composable
fun resolveAppColorScheme(
    darkTheme: Boolean,
    @Suppress("UNUSED_PARAMETER") dynamicColor: Boolean = false
): androidx.compose.material3.ColorScheme {
    return if (darkTheme) DarkColorScheme else LightColorScheme
}

@Composable
fun MyApplicationTheme(
    themeMode: Int = 0, // 0 = System Default, 1 = Light Mode, 2 = Dark Mode
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }

    val colorScheme = resolveAppColorScheme(
        darkTheme = darkTheme,
        dynamicColor = dynamicColor
    )

    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}


