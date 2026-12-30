package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.model.ThemeMode

@Immutable
data class SwiftExtendedColors(
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val cardBorder: Color,
    val cardElevated: Color,
    val glowPrimary: Color,
    val glowSuccess: Color
)

val LocalSwiftColors = staticCompositionLocalOf {
    SwiftExtendedColors(
        success = EmeraldSuccess,
        successContainer = EmeraldContainerDark,
        warning = AmberWarning,
        warningContainer = AmberContainerDark,
        cardBorder = OutlineDark,
        cardElevated = CardSurfaceElevated,
        glowPrimary = CyanPrimary.copy(alpha = 0.28f),
        glowSuccess = EmeraldSuccess.copy(alpha = 0.28f)
    )
}

private val SwiftDarkColorScheme = darkColorScheme(
    primary = CyanPrimary,
    onPrimary = CyanOnPrimary,
    primaryContainer = CyanContainerDark,
    onPrimaryContainer = CyanOnContainerDark,
    secondary = BlueSecondary,
    onSecondary = BlueOnSecondary,
    secondaryContainer = BlueContainerDark,
    onSecondaryContainer = BlueOnContainerDark,
    tertiary = VioletTertiary,
    onTertiary = VioletOnTertiary,
    tertiaryContainer = VioletContainerDark,
    onTertiaryContainer = VioletOnContainerDark,
    background = VoidBackground,
    onBackground = OnSurfaceDark,
    surface = ObsidianSurface,
    onSurface = OnSurfaceDark,
    surfaceVariant = CardSurface,
    onSurfaceVariant = OnSurfaceVariantDark,
    surfaceContainerLowest = VoidBackground,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = CardSurface,
    surfaceContainerHigh = CardSurfaceElevated,
    surfaceContainerHighest = CardSurfaceHighest,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    error = CoralError,
    onError = Color(0xFF3E0012),
    errorContainer = CoralContainerDark,
    onErrorContainer = Color(0xFFFFD9DE)
)

private val SwiftLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightOnTertiary,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FAFE),
    surfaceContainer = LightSurface,
    surfaceContainerHigh = LightSurfaceVariant,
    surfaceContainerHighest = Color(0xFFDAE4F2),
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = CoralErrorLight,
    onError = Color.White,
    errorContainer = CoralContainerLight,
    onErrorContainer = Color(0xFF410011)
)

private val SwiftShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

object SwiftTheme {
    val colors: SwiftExtendedColors
        @Composable
        get() = LocalSwiftColors.current
}

@Composable
fun MyApplicationTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val colorScheme = if (isDark) SwiftDarkColorScheme else SwiftLightColorScheme
    val extendedColors = if (isDark) {
        SwiftExtendedColors(
            success = EmeraldSuccess,
            successContainer = EmeraldContainerDark,
            warning = AmberWarning,
            warningContainer = AmberContainerDark,
            cardBorder = OutlineDark,
            cardElevated = CardSurfaceElevated,
            glowPrimary = CyanPrimary.copy(alpha = 0.25f),
            glowSuccess = EmeraldSuccess.copy(alpha = 0.28f)
        )
    } else {
        SwiftExtendedColors(
            success = EmeraldSuccessLight,
            successContainer = EmeraldContainerLight,
            warning = AmberWarningLight,
            warningContainer = AmberContainerLight,
            cardBorder = LightOutlineVariant,
            cardElevated = Color(0xFFEDF3FA),
            glowPrimary = LightPrimary.copy(alpha = 0.2f),
            glowSuccess = EmeraldSuccessLight.copy(alpha = 0.2f)
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !isDark
                    isAppearanceLightNavigationBars = !isDark
                }
            }
        }
    }

    CompositionLocalProvider(LocalSwiftColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SwiftTypography,
            shapes = SwiftShapes,
            content = content
        )
    }
}
