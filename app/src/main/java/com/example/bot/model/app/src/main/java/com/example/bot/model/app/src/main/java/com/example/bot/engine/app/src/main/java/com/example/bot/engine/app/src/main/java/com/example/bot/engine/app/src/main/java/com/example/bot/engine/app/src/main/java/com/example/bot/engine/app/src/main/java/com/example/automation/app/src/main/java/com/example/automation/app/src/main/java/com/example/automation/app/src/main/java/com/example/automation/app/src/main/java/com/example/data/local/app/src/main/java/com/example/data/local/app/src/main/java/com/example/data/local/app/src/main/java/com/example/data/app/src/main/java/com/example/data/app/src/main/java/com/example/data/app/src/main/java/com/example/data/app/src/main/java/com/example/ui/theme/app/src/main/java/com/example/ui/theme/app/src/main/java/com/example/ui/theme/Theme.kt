package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class StudioPalette(
    val obsidian: Color = StudioObsidian,
    val charcoal: Color = StudioCharcoal,
    val panel: Color = StudioPanel,
    val panelElevated: Color = StudioPanelElevated,
    val border: Color = StudioBorder,
    val gold: Color = StudioGold,
    val goldBright: Color = StudioGoldBright,
    val goldContainer: Color = StudioGoldContainer,
    val blue: Color = StudioBlue,
    val blueSoft: Color = StudioBlueSoft,
    val blueContainer: Color = StudioBlueContainer,
    val emerald: Color = StudioEmerald,
    val emeraldContainer: Color = StudioEmeraldContainer,
    val amber: Color = StudioAmber,
    val amberContainer: Color = StudioAmberContainer,
    val crimson: Color = StudioCrimson,
    val crimsonContainer: Color = StudioCrimsonContainer,
    val textPrimary: Color = StudioTextPrimary,
    val textSecondary: Color = StudioTextSecondary,
    val textMuted: Color = StudioTextMuted
)

val LocalStudioPalette = staticCompositionLocalOf { StudioPalette() }

private val StudioDarkColorScheme = darkColorScheme(
    primary = StudioGold,
    onPrimary = StudioOnGold,
    primaryContainer = StudioGoldContainer,
    onPrimaryContainer = StudioGoldBright,
    secondary = StudioBlue,
    onSecondary = StudioOnBlue,
    secondaryContainer = StudioBlueContainer,
    onSecondaryContainer = StudioBlueSoft,
    tertiary = StudioEmerald,
    onTertiary = StudioObsidian,
    tertiaryContainer = StudioEmeraldContainer,
    onTertiaryContainer = StudioEmerald,
    background = StudioObsidian,
    onBackground = StudioTextPrimary,
    surface = StudioCharcoal,
    onSurface = StudioTextPrimary,
    surfaceVariant = StudioPanel,
    onSurfaceVariant = StudioTextSecondary,
    surfaceContainerLow = StudioCharcoal,
    surfaceContainer = StudioPanel,
    surfaceContainerHigh = StudioPanelElevated,
    outline = StudioBorder,
    outlineVariant = Color(0xFF1F2736),
    error = StudioCrimson,
    onError = Color.White,
    errorContainer = StudioCrimsonContainer,
    onErrorContainer = StudioCrimson
)

val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun NaolBotStudioTheme(
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalStudioPalette provides StudioPalette()) {
        MaterialTheme(
            colorScheme = StudioDarkColorScheme,
            typography = StudioTypography,
            shapes = StudioShapes,
            content = content
        )
    }
}
