package com.testarossa.overnight.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Dark only, stated with confidence: this app is opened at 23:04 and at
 * 03:12. Dynamic colour is off so not one pixel of template purple or a
 * wallpaper tint can leak into an instrument that has to look the same every
 * night. Every Material role is set, including the ones we barely use,
 * because an unset role is where template colour escapes.
 */
private val NightScheme = darkColorScheme(
    primary = Lamp, onPrimary = LampInk,
    primaryContainer = Surface2, onPrimaryContainer = Cream,
    secondary = Cream, onSecondary = Ink,
    secondaryContainer = Surface2, onSecondaryContainer = Cream,
    tertiary = Sage, onTertiary = Ink,
    tertiaryContainer = Surface1, onTertiaryContainer = Sage,
    error = Terracotta, onError = Ink,
    errorContainer = Surface1, onErrorContainer = Terracotta,
    background = Ink, onBackground = Cream,
    surface = Ink, onSurface = Cream,
    surfaceVariant = Surface1, onSurfaceVariant = Dim,
    surfaceTint = Color.Transparent,
    inverseSurface = Cream, inverseOnSurface = Ink, inversePrimary = LampInk,
    outline = Hairline, outlineVariant = Surface2,
    scrim = InkDeep,
    surfaceBright = Surface2, surfaceDim = InkDeep,
    surfaceContainerLowest = InkDeep, surfaceContainerLow = Ink,
    surfaceContainer = Surface1, surfaceContainerHigh = Surface2,
    surfaceContainerHighest = Surface2,
)

@Composable
fun OvernightTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = NightScheme, typography = Typography, content = content)
}
