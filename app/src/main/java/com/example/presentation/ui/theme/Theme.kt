package com.example.presentation.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.domain.model.ThemeMode

@Immutable
data class NeumorphicColors(
    val base: Color,
    val surfaceElevated: Color,
    val surfaceRecessed: Color,
    val lightShadow: Color,
    val darkShadow: Color,
    val waterPrimary: Color,
    val waterAccent: Color,
    val isDark: Boolean
)

val LocalNeumorphicColors = staticCompositionLocalOf {
    NeumorphicColors(
        base = TeledruvwPalette.LightBase,
        surfaceElevated = TeledruvwPalette.LightSurfaceHigh,
        surfaceRecessed = TeledruvwPalette.LightSurfaceLow,
        lightShadow = TeledruvwPalette.LightHighlightShadow,
        darkShadow = TeledruvwPalette.LightDarkShadow,
        waterPrimary = TeledruvwPalette.WaterBlue,
        waterAccent = TeledruvwPalette.WaterCyanLight,
        isDark = false
    )
}

val LocalReduceMotion = staticCompositionLocalOf { false }

private val LightColorScheme = lightColorScheme(
    primary = TeledruvwPalette.WaterBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E9FF),
    onPrimaryContainer = Color(0xFF0A325C),
    secondary = TeledruvwPalette.WaterCyanLight,
    onSecondary = Color(0xFF072947),
    secondaryContainer = Color(0xFFD8F0FF),
    onSecondaryContainer = Color(0xFF0A3550),
    tertiary = TeledruvwPalette.SuccessTeal,
    onTertiary = Color.White,
    background = TeledruvwPalette.LightBase,
    onBackground = TeledruvwPalette.LightTextPrimary,
    surface = TeledruvwPalette.LightBase,
    onSurface = TeledruvwPalette.LightTextPrimary,
    surfaceVariant = TeledruvwPalette.LightSurfaceLow,
    onSurfaceVariant = TeledruvwPalette.LightTextSecondary,
    surfaceContainerLow = TeledruvwPalette.LightSurfaceLow,
    surfaceContainer = TeledruvwPalette.LightBase,
    surfaceContainerHigh = TeledruvwPalette.LightSurfaceHigh,
    outline = TeledruvwPalette.LightOutline,
    error = TeledruvwPalette.ErrorCoral,
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = TeledruvwPalette.WaterBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1C3F66),
    onPrimaryContainer = Color(0xFFD6EAFF),
    secondary = TeledruvwPalette.WaterCyanDark,
    onSecondary = Color(0xFF092836),
    secondaryContainer = Color(0xFF193C4D),
    onSecondaryContainer = Color(0xFFD4F4FF),
    tertiary = TeledruvwPalette.SuccessTeal,
    onTertiary = Color.White,
    background = TeledruvwPalette.DarkBase,
    onBackground = TeledruvwPalette.DarkTextPrimary,
    surface = TeledruvwPalette.DarkBase,
    onSurface = TeledruvwPalette.DarkTextPrimary,
    surfaceVariant = TeledruvwPalette.DarkSurfaceLow,
    onSurfaceVariant = TeledruvwPalette.DarkTextSecondary,
    surfaceContainerLow = TeledruvwPalette.DarkSurfaceLow,
    surfaceContainer = TeledruvwPalette.DarkBase,
    surfaceContainerHigh = TeledruvwPalette.DarkSurfaceHigh,
    outline = TeledruvwPalette.DarkOutline,
    error = TeledruvwPalette.ErrorCoral,
    onError = Color.White
)

@Composable
fun TeledruvwTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (useDark) DarkColorScheme else LightColorScheme
    val neuColors = if (useDark) {
        NeumorphicColors(
            base = TeledruvwPalette.DarkBase,
            surfaceElevated = TeledruvwPalette.DarkSurfaceHigh,
            surfaceRecessed = TeledruvwPalette.DarkSurfaceLow,
            lightShadow = TeledruvwPalette.DarkHighlightShadow,
            darkShadow = TeledruvwPalette.DarkDarkShadow,
            waterPrimary = TeledruvwPalette.WaterBlue,
            waterAccent = TeledruvwPalette.WaterCyanDark,
            isDark = true
        )
    } else {
        NeumorphicColors(
            base = TeledruvwPalette.LightBase,
            surfaceElevated = TeledruvwPalette.LightSurfaceHigh,
            surfaceRecessed = TeledruvwPalette.LightSurfaceLow,
            lightShadow = TeledruvwPalette.LightHighlightShadow,
            darkShadow = TeledruvwPalette.LightDarkShadow,
            waterPrimary = TeledruvwPalette.WaterBlue,
            waterAccent = TeledruvwPalette.WaterCyanLight,
            isDark = false
        )
    }

    CompositionLocalProvider(
        LocalNeumorphicColors provides neuColors,
        LocalReduceMotion provides reduceMotion
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = TeledruvwTypography,
            shapes = TeledruvwShapes,
            content = content
        )
    }
}
