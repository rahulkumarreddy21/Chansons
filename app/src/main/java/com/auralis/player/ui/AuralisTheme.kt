package com.auralis.player.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.auralis.player.data.AppearanceSettings

data class PaletteChoice(val id: String, val label: String, val accent: Color, val secondary: Color, val darkBackground: Color, val darkSurface: Color)

val PaletteChoices = listOf(
    PaletteChoice("midnight", "Midnight Purple", Color(0xFFB29AFF), Color(0xFF8AB4FF), Color(0xFF0B0A13), Color(0xFF191724)),
    PaletteChoice("ocean", "Ocean Blue", Color(0xFF63C9FF), Color(0xFF7F9CFF), Color(0xFF07111B), Color(0xFF111F2D)),
    PaletteChoice("emerald", "Emerald Green", Color(0xFF55D6A4), Color(0xFF7CC6E8), Color(0xFF08120F), Color(0xFF14211D)),
    PaletteChoice("rose", "Rose Gold", Color(0xFFFF91AE), Color(0xFFFFC18C), Color(0xFF160D13), Color(0xFF261821)),
    PaletteChoice("amoled", "AMOLED Black", Color(0xFFB49CFF), Color(0xFF80C7FF), Color(0xFF000000), Color(0xFF0B0B0E))
)

data class AccentChoice(val id: String, val label: String, val color: Color)

val AccentChoices = listOf(
    AccentChoice("palette", "Palette", Color.Unspecified),
    AccentChoice("violet", "Violet", Color(0xFFB29AFF)),
    AccentChoice("blue", "Blue", Color(0xFF63C9FF)),
    AccentChoice("green", "Green", Color(0xFF55D6A4)),
    AccentChoice("rose", "Rose", Color(0xFFFF91AE)),
    AccentChoice("amber", "Amber", Color(0xFFFFC36E))
)

@Composable
fun AuralisTheme(settings: AppearanceSettings, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (settings.mode) {
        "light" -> false
        "system" -> systemDark
        else -> true
    }
    val selected = PaletteChoices.firstOrNull { it.id == settings.palette } ?: PaletteChoices.first()
    val accentChoice = AccentChoices.firstOrNull { it.id == settings.accent } ?: AccentChoices.first()
    val accent = if (accentChoice.id == "palette") selected.accent else accentChoice.color
    val scheme = remember(dark, selected, accent) {
        if (dark) darkColorScheme(
            primary = accent,
            onPrimary = Color(0xFF101018),
            primaryContainer = accent.copy(alpha = .20f),
            onPrimaryContainer = accent,
            secondary = selected.secondary,
            onSecondary = Color(0xFF09111B),
            background = selected.darkBackground,
            onBackground = Color(0xFFF5F3FA),
            surface = selected.darkSurface,
            onSurface = Color(0xFFF5F3FA),
            surfaceVariant = if (settings.palette == "amoled") Color(0xFF151519) else Color(0xFF242432),
            onSurfaceVariant = Color(0xFFB7B5C3),
            outline = Color(0xFF555363),
            error = Color(0xFFFF7D88)
        ) else lightColorScheme(
            primary = accent,
            onPrimary = Color(0xFF171222),
            primaryContainer = accent.copy(alpha = .16f),
            onPrimaryContainer = accent,
            secondary = selected.secondary,
            onSecondary = Color.White,
            background = Color(0xFFF6F5FA),
            onBackground = Color(0xFF17151E),
            surface = Color.White,
            onSurface = Color(0xFF17151E),
            surfaceVariant = Color(0xFFEAE8F0),
            onSurfaceVariant = Color(0xFF5F5C6B),
            outline = Color(0xFF858190),
            error = Color(0xFFB3263A)
        )
    }
    MaterialTheme(colorScheme = scheme) {
        // The activity draws directly over a gradient instead of a Material Surface.
        // Provide a theme-aware default so Text without an explicit color stays readable
        // on dark backgrounds (including track titles and section headings).
        CompositionLocalProvider(LocalContentColor provides scheme.onBackground) {
            content()
        }
    }
}
