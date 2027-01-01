package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val AiBuildDarkColorScheme = darkColorScheme(
    primary = CyanMint,
    onPrimary = DeepInk,
    primaryContainer = ColorContainer(0xFF0E3335),
    onPrimaryContainer = CyanMint,
    secondary = ElectricSky,
    onSecondary = ObsidianBg,
    secondaryContainer = ElectricSkyContainer,
    onSecondaryContainer = ElectricSky,
    tertiary = ForgeAmber,
    onTertiary = ObsidianBg,
    tertiaryContainer = ForgeAmberContainer,
    onTertiaryContainer = ForgeAmber,
    background = ObsidianBg,
    onBackground = CloudWhite,
    surface = ObsidianSurface,
    onSurface = CloudWhite,
    surfaceVariant = ObsidianCard,
    onSurfaceVariant = CoolMist,
    surfaceContainerLowest = TerminalBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianCard,
    surfaceContainerHigh = ObsidianCardElevated,
    surfaceContainerHighest = ColorContainer(0xFF283449),
    outline = ObsidianBorder,
    outlineVariant = ObsidianBorderSubtle,
    error = BuildCrimson,
    onError = CloudWhite,
    errorContainer = BuildCrimsonContainer,
    onErrorContainer = BuildCrimson
)

private fun ColorContainer(hex: Long) = androidx.compose.ui.graphics.Color(hex)

val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun AiBuildTheme(
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = AiBuildDarkColorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
