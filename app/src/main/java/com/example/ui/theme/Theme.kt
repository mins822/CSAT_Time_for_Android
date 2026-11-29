package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightColorScheme = lightColorScheme(
    primary = ProfessionalPurplePrimary,
    onPrimary = Color.White,
    primaryContainer = ProfessionalPurpleContainer,
    onPrimaryContainer = ProfessionalPurpleOnContainer,
    secondary = ProfessionalSecondary,
    onSecondary = Color.White,
    background = ClothLightBackground,
    surface = Color(0xFFFFFFFF),
    onBackground = ClothLightInk,
    onSurface = Color(0xFF1A1A1A),
    surfaceVariant = Color(0xFFF5F5F5),
    onSurfaceVariant = Color(0xFF555555),
    outline = Color(0x3379747E)
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFD0BCFF),
    onPrimary = Color(0xFF381E72),
    primaryContainer = Color(0xFF4F378B),
    onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFFCCC2DC),
    onSecondary = Color(0xFF332D41),
    background = ClothDarkBackground,
    surface = Color(0xFF282828),
    onBackground = ClothDarkInk,
    onSurface = Color(0xFFE6E0E9),
    surfaceVariant = Color(0xFF333333),
    onSurfaceVariant = Color(0xFFCAC4D0),
    outline = Color(0xFF79747E)
)

@Composable
fun resolveAppColorScheme(
    darkTheme: Boolean,
    dynamicColor: Boolean = false
): androidx.compose.material3.ColorScheme {
    val context = LocalContext.current
    val clothBg = if (darkTheme) ClothDarkBackground else ClothLightBackground
    return when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val dynamic = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            if (darkTheme) {
                dynamic.copy(background = clothBg)
            } else {
                dynamic.copy(
                    background = ClothLightBackground,
                    surface = Color(0xFFFFFFFF),
                    surfaceVariant = Color(0xFFF5F5F5)
                )
            }
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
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
            val window = (view.context as Activity).window
            window.statusBarColor = colorScheme.background.toArgb()
            window.navigationBarColor = colorScheme.surfaceVariant.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}


