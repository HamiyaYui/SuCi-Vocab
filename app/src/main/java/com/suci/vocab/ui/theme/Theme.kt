package com.suci.vocab.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.suci.vocab.data.prefs.ThemeMode

@Immutable
data class SuCiSemanticColors(
    val known: Color,
    val knownContainer: Color,
    val fuzzy: Color,
    val fuzzyContainer: Color,
    val mistake: Color,
    val mistakeContainer: Color,
    val mutedText: Color,
    val cardBorder: Color
)

private val LightSemanticColors = SuCiSemanticColors(
    known = KnownColor,
    knownContainer = KnownContainer,
    fuzzy = FuzzyColor,
    fuzzyContainer = FuzzyContainer,
    mistake = MistakeColor,
    mistakeContainer = MistakeContainer,
    mutedText = InkMuted,
    cardBorder = PaperOutline
)

private val DarkSemanticColors = SuCiSemanticColors(
    known = NightKnownColor,
    knownContainer = NightKnownContainer,
    fuzzy = NightFuzzyColor,
    fuzzyContainer = NightFuzzyContainer,
    mistake = NightMistakeColor,
    mistakeContainer = NightMistakeContainer,
    mutedText = NightInkMuted,
    cardBorder = NightOutline
)

val LocalSuCiColors = staticCompositionLocalOf { LightSemanticColors }

private val LightColors = lightColorScheme(
    primary = PinePrimary,
    onPrimary = PineOnPrimary,
    primaryContainer = PinePrimaryContainer,
    onPrimaryContainer = PineOnPrimaryContainer,
    secondary = PinePrimary,
    onSecondary = PineOnPrimary,
    secondaryContainer = PaperSurfaceVariant,
    onSecondaryContainer = InkText,
    background = PaperBackground,
    onBackground = InkText,
    surface = PaperSurface,
    onSurface = InkText,
    surfaceVariant = PaperSurfaceVariant,
    onSurfaceVariant = InkSecondary,
    outline = PaperOutline,
    outlineVariant = PaperOutlineStrong,
    error = MistakeColor,
    errorContainer = MistakeContainer,
    onErrorContainer = MistakeColor
)

private val DarkColors = darkColorScheme(
    primary = NightPrimary,
    onPrimary = NightOnPrimary,
    primaryContainer = NightPrimaryContainer,
    onPrimaryContainer = NightOnPrimaryContainer,
    secondary = NightPrimary,
    onSecondary = NightOnPrimary,
    secondaryContainer = NightSurfaceVariant,
    onSecondaryContainer = NightInkText,
    background = NightBackground,
    onBackground = NightInkText,
    surface = NightSurface,
    onSurface = NightInkText,
    surfaceVariant = NightSurfaceVariant,
    onSurfaceVariant = NightInkSecondary,
    outline = NightOutline,
    outlineVariant = NightOutline,
    error = NightMistakeColor,
    errorContainer = NightMistakeContainer,
    onErrorContainer = NightMistakeColor
)

@Composable
fun SuCiTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (darkTheme) DarkColors else LightColors
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalSuCiColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SuCiTypography,
            content = content
        )
    }
}
