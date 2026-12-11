package com.bibliotecayt.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.bibliotecayt.App

val AccentColors = listOf(
    "red" to Color(0xFFE53935), "peach" to Color(0xFFFFBC80), "orange" to Color(0xFFFB8C00), "green" to Color(0xFF43A047),
    "teal" to Color(0xFF00897B), "blue" to Color(0xFF1E88E5), "purple" to Color(0xFF8E24AA),
    "pink" to Color(0xFFD81B60)
)

private fun ArcadiaPalette.Scheme.toColorScheme(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = Color(primary), onPrimary = Color(onPrimary),
        primaryContainer = Color(primaryContainer), onPrimaryContainer = Color(onPrimaryContainer),
        secondary = Color(secondary), onSecondary = Color(onSecondary),
        secondaryContainer = Color(secondaryContainer), onSecondaryContainer = Color(onSecondaryContainer),
        tertiary = Color(tertiary), onTertiary = Color(onTertiary),
        tertiaryContainer = Color(secondaryContainer), onTertiaryContainer = Color(onSecondaryContainer),
        background = Color(background), onBackground = Color(onSurface),
        surface = Color(surface), onSurface = Color(onSurface),
        surfaceVariant = Color(surfaceVariant), onSurfaceVariant = Color(onSurfaceVariant),
        outline = Color(outline), outlineVariant = Color(outlineVariant), surfaceTint = Color(primary),
        surfaceContainerLowest = Color(containerLowest), surfaceContainerLow = Color(containerLow),
        surfaceContainer = Color(container), surfaceContainerHigh = Color(containerHigh),
        surfaceContainerHighest = Color(containerHighest)
    )
}

private fun seedScheme(seed: Color, dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val primary = if (dark) lerp(seed, Color.White, 0.25f) else seed
    val container = lerp(seed, base.surface, if (dark) 0.70f else 0.82f)
    val onContainer = if (dark) Color.White else Color.Black
    return base.copy(
        primary = primary,
        onPrimary = if (primary.luminance() > 0.5f) Color.Black else Color.White,
        primaryContainer = container, onPrimaryContainer = onContainer,
        secondaryContainer = container, onSecondaryContainer = onContainer,
        surfaceTint = primary
    )
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val s = App.settings
    val dark = when (s.themeMode) {
        "light" -> false
        "dark", "amoled" -> true
        else -> isSystemInDarkTheme()
    }
    val ctx = LocalContext.current
    val accent = AccentColors.firstOrNull { it.first == s.accent }?.second
    var scheme = when {
        s.accent == "arcadia" -> (if (dark) ArcadiaPalette.dark else ArcadiaPalette.light).toColorScheme(dark)
        accent != null -> seedScheme(accent, dark)
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        else -> (if (dark) ArcadiaPalette.dark else ArcadiaPalette.light).toColorScheme(dark)
    }
    if (dark && s.themeMode == "amoled") {
        scheme = scheme.copy(
            background = Color.Black, surface = Color.Black,
            surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF0A0A0A),
            surfaceContainer = Color(0xFF101010), surfaceContainerHigh = Color(0xFF181818),
            surfaceContainerHighest = Color(0xFF202020)
        )
    }
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * s.fontScale / 100f)) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
