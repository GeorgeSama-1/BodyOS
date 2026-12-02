package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import com.example.domain.model.ThemeMode

private val BodyOsDarkColorScheme = darkColorScheme(
    primary = NeonLime,
    onPrimary = OnNeonLime,
    primaryContainer = NeonLimeContainer,
    onPrimaryContainer = OnNeonLimeContainer,
    secondary = ElectricCyan,
    onSecondary = ObsidianBg,
    secondaryContainer = ElectricCyanContainer,
    onSecondaryContainer = TextPrimaryDark,
    tertiary = AmberPulse,
    onTertiary = ObsidianBg,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = TextPrimaryDark,
    error = CoralAlert,
    onError = ObsidianBg,
    errorContainer = CoralContainer,
    onErrorContainer = TextPrimaryDark,
    background = ObsidianBg,
    onBackground = TextPrimaryDark,
    surface = ObsidianSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceElevated,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineSubtle
)

private val BodyOsLightColorScheme = lightColorScheme(
    primary = SportGreenLight,
    onPrimary = LightSurface,
    primaryContainer = SportGreenContainerLight,
    onPrimaryContainer = OnSportGreenContainerLight,
    secondary = CyanLight,
    onSecondary = LightSurface,
    secondaryContainer = CyanContainerLight,
    onSecondaryContainer = TextPrimaryLight,
    tertiary = AmberLight,
    onTertiary = LightSurface,
    tertiaryContainer = AmberContainerLight,
    onTertiaryContainer = TextPrimaryLight,
    error = CoralLight,
    onError = LightSurface,
    errorContainer = CoralContainerLight,
    onErrorContainer = TextPrimaryLight,
    background = LightBg,
    onBackground = TextPrimaryLight,
    surface = LightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightSurfaceElevated,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightSurface,
    surfaceContainer = LightSurfaceElevated,
    surfaceContainerHigh = LightSurfaceHighest,
    outline = LightOutline,
    outlineVariant = LightOutlineSubtle
)

val BodyOsShapes = Shapes(
    small = RoundedCornerShape(BodyOsRadius.sm),
    medium = RoundedCornerShape(BodyOsRadius.md),
    large = RoundedCornerShape(BodyOsRadius.lg),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun BodyOsTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (darkTheme) BodyOsDarkColorScheme else BodyOsLightColorScheme
    val semanticColors = if (darkTheme) DarkBodyOsSemanticColors else LightBodyOsSemanticColors
    val surfaceTokens = if (darkTheme) DarkBodyOsSurfaceTokens else LightBodyOsSurfaceTokens

    CompositionLocalProvider(
        LocalBodyOsSemanticColors provides semanticColors,
        LocalBodyOsSurfaceTokens provides surfaceTokens
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = BodyOsTypography,
            shapes = BodyOsShapes,
            content = content
        )
    }
}
