package com.sadaqahapps.hadithlibrary.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

data class SadaqahExtendedColors(
    val isDark: Boolean,
    val canvasBackground: Color,
    val cardIvory: Color,
    val cardBorder: Color,
    val cardBorderGold: Color,
    val headerForest: Color,
    val collectionPrimary: Color,
    val collectionSecondary: Color,
    val collectionTertiary: Color,
    val goldAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val arabicText: Color,
    val studyToolBookmarks: Color,
    val studyToolFolders: Color,
    val studyToolMemorise: Color,
    val studyToolQuiz: Color
)

private val LightExtendedColors = SadaqahExtendedColors(
    isDark = false,
    canvasBackground = SadaqahColors.CreamCanvas,
    cardIvory = SadaqahColors.WarmIvory,
    cardBorder = SadaqahColors.CardBorderSubtle,
    cardBorderGold = SadaqahColors.CardBorderGold,
    headerForest = SadaqahColors.ForestGreen,
    collectionPrimary = SadaqahColors.ForestGreen,
    collectionSecondary = SadaqahColors.OliveEmerald,
    collectionTertiary = SadaqahColors.SageSoft,
    goldAccent = SadaqahColors.AntiqueGold,
    textPrimary = SadaqahColors.InkPrimary,
    textSecondary = SadaqahColors.InkSecondary,
    textMuted = SadaqahColors.InkMuted,
    arabicText = SadaqahColors.ArabicInk,
    studyToolBookmarks = SadaqahColors.ParchmentWarm,
    studyToolFolders = SadaqahColors.SageSurface,
    studyToolMemorise = SadaqahColors.SageSoft,
    studyToolQuiz = SadaqahColors.QuizCardCream
)

private val DarkExtendedColors = SadaqahExtendedColors(
    isDark = true,
    canvasBackground = SadaqahColors.DarkLibraryBg,
    cardIvory = SadaqahColors.DarkLibraryCard,
    cardBorder = SadaqahColors.DarkLibraryBorder,
    cardBorderGold = SadaqahColors.AntiqueGold.copy(alpha = 0.55f),
    headerForest = SadaqahColors.ForestGreenDeep,
    collectionPrimary = SadaqahColors.DarkEmerald,
    collectionSecondary = SadaqahColors.OliveEmerald,
    collectionTertiary = SadaqahColors.DarkLibrarySurface,
    goldAccent = SadaqahColors.MutedGold,
    textPrimary = SadaqahColors.DarkIvoryText,
    textSecondary = SadaqahColors.DarkMutedText,
    textMuted = SadaqahColors.SageMuted,
    arabicText = SadaqahColors.DarkIvoryText,
    studyToolBookmarks = SadaqahColors.DarkLibraryCard,
    studyToolFolders = SadaqahColors.DarkLibrarySurface,
    studyToolMemorise = SadaqahColors.DarkLibraryCard,
    studyToolQuiz = SadaqahColors.DarkLibrarySurface
)

val LocalSadaqahColors = staticCompositionLocalOf { LightExtendedColors }

private val LightColorScheme = lightColorScheme(
    primary = SadaqahColors.ForestGreen,
    onPrimary = SadaqahColors.WarmIvory,
    primaryContainer = SadaqahColors.SageSurface,
    onPrimaryContainer = SadaqahColors.ForestGreen,
    secondary = SadaqahColors.OliveEmerald,
    onSecondary = SadaqahColors.WarmIvory,
    secondaryContainer = SadaqahColors.ParchmentWarm,
    onSecondaryContainer = SadaqahColors.DarkWood,
    tertiary = SadaqahColors.AntiqueGold,
    onTertiary = SadaqahColors.DarkWood,
    background = SadaqahColors.CreamCanvas,
    onBackground = SadaqahColors.InkPrimary,
    surface = SadaqahColors.WarmIvory,
    onSurface = SadaqahColors.InkPrimary,
    surfaceVariant = SadaqahColors.SageSoft,
    onSurfaceVariant = SadaqahColors.InkSecondary,
    outline = SadaqahColors.CardBorderSubtle,
    error = SadaqahColors.SemanticDanger
)

private val DarkColorScheme = darkColorScheme(
    primary = SadaqahColors.MutedGold,
    onPrimary = SadaqahColors.ForestGreenDeep,
    primaryContainer = SadaqahColors.DarkEmerald,
    onPrimaryContainer = SadaqahColors.WarmIvory,
    secondary = SadaqahColors.OliveEmerald,
    onSecondary = SadaqahColors.WarmIvory,
    secondaryContainer = SadaqahColors.DarkLibraryCard,
    onSecondaryContainer = SadaqahColors.DarkIvoryText,
    tertiary = SadaqahColors.AntiqueGold,
    onTertiary = SadaqahColors.ForestGreenDeep,
    background = SadaqahColors.DarkLibraryBg,
    onBackground = SadaqahColors.DarkIvoryText,
    surface = SadaqahColors.DarkLibraryCard,
    onSurface = SadaqahColors.DarkIvoryText,
    surfaceVariant = SadaqahColors.DarkLibrarySurface,
    onSurfaceVariant = SadaqahColors.DarkMutedText,
    outline = SadaqahColors.DarkLibraryBorder,
    error = SadaqahColors.SemanticDanger
)

enum class ThemePreference {
    SYSTEM, LIGHT, DARK
}

@Composable
fun SadaqahHadithTheme(
    themePreference: ThemePreference = ThemePreference.LIGHT,
    content: @Composable () -> Unit
) {
    val useDark = when (themePreference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }

    val colorScheme = if (useDark) DarkColorScheme else LightColorScheme
    val extendedColors = if (useDark) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalSadaqahColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SadaqahTypography,
            content = content
        )
    }
}
