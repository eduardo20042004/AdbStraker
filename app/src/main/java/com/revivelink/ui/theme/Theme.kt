package com.revivelink.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

@Composable
fun ReviveLinkTheme(
    themePreset: AppThemePreset = AppThemePreset.SOFT_LIGHT,
    content: @Composable () -> Unit
) {
    val palette = paletteFor(themePreset)
    val colorScheme = if (palette.isDark) {
        darkColorScheme(
            primary = palette.accentCoral,
            onPrimary = Color.White,
            primaryContainer = palette.accentCoralSoft,
            onPrimaryContainer = palette.textPrimary,
            secondary = palette.cyanLive,
            onSecondary = Color.White,
            secondaryContainer = palette.cyanSoft,
            onSecondaryContainer = palette.textPrimary,
            tertiary = palette.success,
            onTertiary = Color.White,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceSunken,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.divider,
            outlineVariant = palette.borderSoft,
            error = palette.error,
            onError = Color.White,
            errorContainer = palette.errorSoft,
            onErrorContainer = palette.error
        )
    } else {
        lightColorScheme(
            primary = palette.accentCoral,
            onPrimary = Color.White,
            primaryContainer = palette.accentCoralSoft,
            onPrimaryContainer = palette.textPrimary,
            secondary = palette.cyanLive,
            onSecondary = Color.White,
            secondaryContainer = palette.cyanSoft,
            onSecondaryContainer = palette.textPrimary,
            tertiary = palette.success,
            onTertiary = Color.White,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceSunken,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.divider,
            outlineVariant = palette.borderSoft,
            error = palette.error,
            onError = Color.White,
            errorContainer = palette.errorSoft,
            onErrorContainer = palette.error
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                @Suppress("DEPRECATION")
                window.statusBarColor = palette.background.toArgb()
                @Suppress("DEPRECATION")
                window.navigationBarColor = palette.background.toArgb()
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !palette.isDark
                controller.isAppearanceLightNavigationBars = !palette.isDark
            }
        }
    }

    CompositionLocalProvider(LocalNeuPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}