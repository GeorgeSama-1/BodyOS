package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Centralized spacing scale strictly aligned to Material 3 4dp/8dp grid.
 */
object BodyOsSpacing {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 24.dp
    val xl = 32.dp

    val screenHorizontal = 16.dp
    val cardPadding = 16.dp
    val compactPadding = 12.dp
    val itemGap = 12.dp
    val sectionGap = 16.dp
    val minTouchTarget = 48.dp
}

/**
 * Centralized corner radius tokens.
 */
object BodyOsRadius {
    val sm = 8.dp
    val md = 16.dp
    val lg = 20.dp
    val sheet = 26.dp
    val pill = 999.dp
}

/**
 * Theme-aware semantic colors for nutrition macros, heart-rate zones, and feedback states.
 * Eliminates raw Color(0xFF...) literals scattered across screens.
 */
@Immutable
data class BodyOsSemanticColors(
    val positive: Color,
    val info: Color,
    val warning: Color,
    val danger: Color,
    val protein: Color,
    val carbs: Color,
    val fat: Color,
    val zone1: Color,
    val zone2: Color,
    val zone3: Color,
    val zone4: Color,
    val zone5: Color
)

/**
 * Tactile materiality tokens for surface lighting, specular borders, ambient hero glows,
 * and floating elevation across Dark and Light themes.
 */
@Immutable
data class BodyOsSurfaceTokens(
    val isDark: Boolean,
    val cardTopSheen: Color,
    val cardBottomShade: Color,
    val borderSpecularTop: Color,
    val borderSpecularBottom: Color,
    val heroGlowPrimary: Color,
    val heroGlowSecondary: Color,
    val screenBackdropGlow: Color,
    val screenBackdropSecondaryGlow: Color,
    val cardElevation: Dp,
    val navBarBackground: Color,
    val navBarBorder: Color,
    val trackRecessed: Color,
    val dividerHairline: Color
)

val DarkBodyOsSemanticColors = BodyOsSemanticColors(
    positive = NeonLime,
    info = ElectricCyan,
    warning = AmberPulse,
    danger = CoralAlert,
    protein = ElectricCyan,
    carbs = NeonLime,
    fat = AmberPulse,
    zone1 = Color(0xFF60A5FA),
    zone2 = Color(0xFF4ADE80),
    zone3 = Color(0xFFFACC15),
    zone4 = Color(0xFFFB923C),
    zone5 = CoralAlert
)

val LightBodyOsSemanticColors = BodyOsSemanticColors(
    positive = SportGreenLight,
    info = CyanLight,
    warning = AmberLight,
    danger = CoralLight,
    protein = CyanLight,
    carbs = SportGreenLight,
    fat = AmberLight,
    zone1 = Color(0xFF2563EB),
    zone2 = Color(0xFF16A34A),
    zone3 = Color(0xFFCA8A04),
    zone4 = Color(0xFFEA580C),
    zone5 = CoralLight
)

val DarkBodyOsSurfaceTokens = BodyOsSurfaceTokens(
    isDark = true,
    cardTopSheen = Color.White.copy(alpha = 0.045f),
    cardBottomShade = Color.Black.copy(alpha = 0.16f),
    borderSpecularTop = Color.White.copy(alpha = 0.14f),
    borderSpecularBottom = Color.White.copy(alpha = 0.035f),
    heroGlowPrimary = NeonLime.copy(alpha = 0.11f),
    heroGlowSecondary = ElectricCyan.copy(alpha = 0.08f),
    screenBackdropGlow = NeonLime.copy(alpha = 0.055f),
    screenBackdropSecondaryGlow = ElectricCyan.copy(alpha = 0.045f),
    cardElevation = 0.dp,
    navBarBackground = NavBarDark,
    navBarBorder = Color.White.copy(alpha = 0.09f),
    trackRecessed = Color(0xFF1B2431),
    dividerHairline = Color.White.copy(alpha = 0.07f)
)

val LightBodyOsSurfaceTokens = BodyOsSurfaceTokens(
    isDark = false,
    cardTopSheen = Color.White.copy(alpha = 0.9f),
    cardBottomShade = Color(0xFF0F172A).copy(alpha = 0.015f),
    borderSpecularTop = Color(0xFF0F172A).copy(alpha = 0.08f),
    borderSpecularBottom = Color(0xFF0F172A).copy(alpha = 0.045f),
    heroGlowPrimary = SportGreenLight.copy(alpha = 0.07f),
    heroGlowSecondary = CyanLight.copy(alpha = 0.06f),
    screenBackdropGlow = CyanLight.copy(alpha = 0.045f),
    screenBackdropSecondaryGlow = SportGreenLight.copy(alpha = 0.035f),
    cardElevation = 1.5.dp,
    navBarBackground = NavBarLight,
    navBarBorder = Color(0xFF0F172A).copy(alpha = 0.08f),
    trackRecessed = Color(0xFFE6ECF3),
    dividerHairline = Color(0xFF0F172A).copy(alpha = 0.07f)
)

val LocalBodyOsSemanticColors = staticCompositionLocalOf { DarkBodyOsSemanticColors }
val LocalBodyOsSurfaceTokens = staticCompositionLocalOf { DarkBodyOsSurfaceTokens }

object BodyOsThemeTokens {
    val semantic: BodyOsSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalBodyOsSemanticColors.current

    val surface: BodyOsSurfaceTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalBodyOsSurfaceTokens.current
}
