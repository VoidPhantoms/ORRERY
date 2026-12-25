package io.orrery.android.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Obsidian = Color(0xFF0B0D12)
private val Graphite = Color(0xFF151922)
private val TextPrimary = Color(0xFFE8EDF4)
private val Muted = Color(0xFF91A0B2)

private fun paletteAccent(name: String): Color = when (name) {
    "cyan" -> Color(0xFF38B7D5)
    "amber" -> Color(0xFFD0A052)
    "rose" -> Color(0xFFC7798B)
    else -> Color(0xFF69BDB3)
}

@Composable
fun OrreryTheme(
    theme: String = "system",
    accent: String = "teal",
    content: @Composable () -> Unit
) {
    val dark = when (theme) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val primary = paletteAccent(accent)
    val scheme = if (dark) {
        darkColorScheme(
            primary = primary,
            onPrimary = Obsidian,
            primaryContainer = primary.copy(alpha = 0.20f),
            onPrimaryContainer = TextPrimary,
            secondary = Muted,
            onSecondary = Obsidian,
            background = Obsidian,
            onBackground = TextPrimary,
            surface = Graphite,
            onSurface = TextPrimary,
            outline = Color(0xFF3A4252)
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = primary.copy(alpha = 0.14f),
            onPrimaryContainer = Color(0xFF17252B),
            secondary = Color(0xFF667789),
            background = Color(0xFFF3F5F7),
            onBackground = Color(0xFF151922),
            surface = Color.White,
            onSurface = Color(0xFF151922),
            outline = Color(0xFFC8CED8)
        )
    }
    MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
}
