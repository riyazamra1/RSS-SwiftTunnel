package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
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
import com.example.model.AppColorPalette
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

private data class PaletteTokens(
    val darkPrimary: Color,
    val darkOnPrimary: Color,
    val darkPrimaryContainer: Color,
    val darkOnPrimaryContainer: Color,
    val darkSecondary: Color,
    val darkSecondaryContainer: Color,
    val darkOnSecondaryContainer: Color,
    val darkTertiary: Color,
    val darkBackground: Color,
    val darkSurface: Color,
    val darkCard: Color,
    val darkCardElevated: Color,
    val darkCardHighest: Color,
    val darkOutline: Color,
    val darkOutlineVariant: Color,
    val lightPrimary: Color,
    val lightPrimaryContainer: Color,
    val lightOnPrimaryContainer: Color,
    val lightSecondary: Color,
    val lightSecondaryContainer: Color,
    val lightTertiary: Color
)

private fun tokensFor(palette: AppColorPalette): PaletteTokens = when (palette) {
    AppColorPalette.CYAN -> PaletteTokens(
        darkPrimary = CyanPrimary,
        darkOnPrimary = CyanOnPrimary,
        darkPrimaryContainer = CyanContainerDark,
        darkOnPrimaryContainer = CyanOnContainerDark,
        darkSecondary = BlueSecondary,
        darkSecondaryContainer = BlueContainerDark,
        darkOnSecondaryContainer = BlueOnContainerDark,
        darkTertiary = VioletTertiary,
        darkBackground = VoidBackground,
        darkSurface = ObsidianSurface,
        darkCard = CardSurface,
        darkCardElevated = CardSurfaceElevated,
        darkCardHighest = CardSurfaceHighest,
        darkOutline = OutlineDark,
        darkOutlineVariant = OutlineVariantDark,
        lightPrimary = LightPrimary,
        lightPrimaryContainer = LightPrimaryContainer,
        lightOnPrimaryContainer = LightOnPrimaryContainer,
        lightSecondary = LightSecondary,
        lightSecondaryContainer = LightSecondaryContainer,
        lightTertiary = LightTertiary
    )
    AppColorPalette.EMERALD -> PaletteTokens(
        darkPrimary = Color(0xFF00E676),
        darkOnPrimary = Color(0xFF002111),
        darkPrimaryContainer = Color(0xFF063B22),
        darkOnPrimaryContainer = Color(0xFF8CFFBE),
        darkSecondary = Color(0xFF26C6DA),
        darkSecondaryContainer = Color(0xFF08353D),
        darkOnSecondaryContainer = Color(0xFFA8F0FA),
        darkTertiary = Color(0xFF80CBC4),
        darkBackground = Color(0xFF050F0B),
        darkSurface = Color(0xFF091812),
        darkCard = Color(0xFF0F241B),
        darkCardElevated = Color(0xFF153125),
        darkCardHighest = Color(0xFF1D4031),
        darkOutline = Color(0xFF234B3A),
        darkOutlineVariant = Color(0xFF18362A),
        lightPrimary = Color(0xFF007A3D),
        lightPrimaryContainer = Color(0xFFC2F5D8),
        lightOnPrimaryContainer = Color(0xFF002110),
        lightSecondary = Color(0xFF006D7E),
        lightSecondaryContainer = Color(0xFFC8EFF6),
        lightTertiary = Color(0xFF2E7D32)
    )
    AppColorPalette.VIOLET -> PaletteTokens(
        darkPrimary = Color(0xFFA370FF),
        darkOnPrimary = Color(0xFF22005D),
        darkPrimaryContainer = Color(0xFF331C63),
        darkOnPrimaryContainer = Color(0xFFEADDFF),
        darkSecondary = Color(0xFF64B5F6),
        darkSecondaryContainer = Color(0xFF122C54),
        darkOnSecondaryContainer = Color(0xFFD6E8FF),
        darkTertiary = Color(0xFFFF79C6),
        darkBackground = Color(0xFF0B0718),
        darkSurface = Color(0xFF120C24),
        darkCard = Color(0xFF1A1333),
        darkCardElevated = Color(0xFF241A45),
        darkCardHighest = Color(0xFF2F2359),
        darkOutline = Color(0xFF3B2E69),
        darkOutlineVariant = Color(0xFF29204A),
        lightPrimary = Color(0xFF6435C9),
        lightPrimaryContainer = Color(0xFFEADDFF),
        lightOnPrimaryContainer = Color(0xFF21005E),
        lightSecondary = Color(0xFF2B60B5),
        lightSecondaryContainer = Color(0xFFDCE8FF),
        lightTertiary = Color(0xFFAD2A7A)
    )
    AppColorPalette.AMBER -> PaletteTokens(
        darkPrimary = Color(0xFFFFB74D),
        darkOnPrimary = Color(0xFF331A00),
        darkPrimaryContainer = Color(0xFF4A2B05),
        darkOnPrimaryContainer = Color(0xFFFFE0B2),
        darkSecondary = Color(0xFFFF8A65),
        darkSecondaryContainer = Color(0xFF4A2013),
        darkOnSecondaryContainer = Color(0xFFFFD6C9),
        darkTertiary = Color(0xFFFFD54F),
        darkBackground = Color(0xFF120D05),
        darkSurface = Color(0xFF1B1409),
        darkCard = Color(0xFF261C0E),
        darkCardElevated = Color(0xFF332614),
        darkCardHighest = Color(0xFF42321C),
        darkOutline = Color(0xFF523E23),
        darkOutlineVariant = Color(0xFF382A17),
        lightPrimary = Color(0xFFB56900),
        lightPrimaryContainer = Color(0xFFFFE5BD),
        lightOnPrimaryContainer = Color(0xFF2E1700),
        lightSecondary = Color(0xFFB34725),
        lightSecondaryContainer = Color(0xFFFFDDD2),
        lightTertiary = Color(0xFF8C6D00)
    )
    AppColorPalette.CRIMSON -> PaletteTokens(
        darkPrimary = Color(0xFFFF5277),
        darkOnPrimary = Color(0xFF3B0011),
        darkPrimaryContainer = Color(0xFF4D1123),
        darkOnPrimaryContainer = Color(0xFFFFD6DF),
        darkSecondary = Color(0xFFFF8A80),
        darkSecondaryContainer = Color(0xFF4A1816),
        darkOnSecondaryContainer = Color(0xFFFFDBD8),
        darkTertiary = Color(0xFFBA68C8),
        darkBackground = Color(0xFF13070C),
        darkSurface = Color(0xFF1C0C13),
        darkCard = Color(0xFF26121B),
        darkCardElevated = Color(0xFF331925),
        darkCardHighest = Color(0xFF422130),
        darkOutline = Color(0xFF522A3D),
        darkOutlineVariant = Color(0xFF381C29),
        lightPrimary = Color(0xFFC2184B),
        lightPrimaryContainer = Color(0xFFFFD9E2),
        lightOnPrimaryContainer = Color(0xFF3E0015),
        lightSecondary = Color(0xFFB33939),
        lightSecondaryContainer = Color(0xFFFFDAD6),
        lightTertiary = Color(0xFF7B1FA2)
    )
    AppColorPalette.OCEAN -> PaletteTokens(
        darkPrimary = Color(0xFF4C8DFF),
        darkOnPrimary = Color(0xFF001A43),
        darkPrimaryContainer = Color(0xFF102A57),
        darkOnPrimaryContainer = Color(0xFFD6E3FF),
        darkSecondary = Color(0xFF00E5FF),
        darkSecondaryContainer = Color(0xFF00363D),
        darkOnSecondaryContainer = Color(0xFF7AF2FF),
        darkTertiary = Color(0xFF7C8CFF),
        darkBackground = Color(0xFF050A18),
        darkSurface = Color(0xFF0A1228),
        darkCard = Color(0xFF101C3B),
        darkCardElevated = Color(0xFF17274F),
        darkCardHighest = Color(0xFF1F3466),
        darkOutline = Color(0xFF294078),
        darkOutlineVariant = Color(0xFF1C2C54),
        lightPrimary = Color(0xFF1E56C5),
        lightPrimaryContainer = Color(0xFFD9E5FF),
        lightOnPrimaryContainer = Color(0xFF001944),
        lightSecondary = Color(0xFF006D7E),
        lightSecondaryContainer = Color(0xFFC2F2FA),
        lightTertiary = Color(0xFF4754B8)
    )
}

private fun buildDarkColorScheme(palette: AppColorPalette): ColorScheme {
    val t = tokensFor(palette)
    return darkColorScheme(
        primary = t.darkPrimary,
        onPrimary = t.darkOnPrimary,
        primaryContainer = t.darkPrimaryContainer,
        onPrimaryContainer = t.darkOnPrimaryContainer,
        secondary = t.darkSecondary,
        onSecondary = BlueOnSecondary,
        secondaryContainer = t.darkSecondaryContainer,
        onSecondaryContainer = t.darkOnSecondaryContainer,
        tertiary = t.darkTertiary,
        onTertiary = VioletOnTertiary,
        tertiaryContainer = t.darkPrimaryContainer,
        onTertiaryContainer = t.darkOnPrimaryContainer,
        background = t.darkBackground,
        onBackground = OnSurfaceDark,
        surface = t.darkSurface,
        onSurface = OnSurfaceDark,
        surfaceVariant = t.darkCard,
        onSurfaceVariant = OnSurfaceVariantDark,
        surfaceContainerLowest = t.darkBackground,
        surfaceContainerLow = t.darkSurface,
        surfaceContainer = t.darkCard,
        surfaceContainerHigh = t.darkCardElevated,
        surfaceContainerHighest = t.darkCardHighest,
        outline = t.darkOutline,
        outlineVariant = t.darkOutlineVariant,
        error = CoralError,
        onError = Color(0xFF3E0012),
        errorContainer = CoralContainerDark,
        onErrorContainer = Color(0xFFFFD9DE)
    )
}

private fun buildLightColorScheme(palette: AppColorPalette): ColorScheme {
    val t = tokensFor(palette)
    return lightColorScheme(
        primary = t.lightPrimary,
        onPrimary = Color.White,
        primaryContainer = t.lightPrimaryContainer,
        onPrimaryContainer = t.lightOnPrimaryContainer,
        secondary = t.lightSecondary,
        onSecondary = Color.White,
        secondaryContainer = t.lightSecondaryContainer,
        onSecondaryContainer = LightOnSecondaryContainer,
        tertiary = t.lightTertiary,
        onTertiary = Color.White,
        tertiaryContainer = t.lightPrimaryContainer,
        onTertiaryContainer = t.lightOnPrimaryContainer,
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
}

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
    colorPalette: AppColorPalette = AppColorPalette.CYAN,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val tokens = tokensFor(colorPalette)
    val colorScheme = if (isDark) buildDarkColorScheme(colorPalette) else buildLightColorScheme(colorPalette)
    val extendedColors = if (isDark) {
        SwiftExtendedColors(
            success = EmeraldSuccess,
            successContainer = EmeraldContainerDark,
            warning = AmberWarning,
            warningContainer = AmberContainerDark,
            cardBorder = tokens.darkOutline,
            cardElevated = tokens.darkCardElevated,
            glowPrimary = tokens.darkPrimary.copy(alpha = 0.25f),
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
            glowPrimary = tokens.lightPrimary.copy(alpha = 0.2f),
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
