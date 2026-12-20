package io.orrery.android.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Obs = Color(0xFF0B0D12)
private val Graphite = Color(0xFF151922)
private val Cyan = Color(0xFF00C8FF)
private val Violet = Color(0xFF8B5CF6)

private val DarkScheme = darkColorScheme(
    primary = Cyan, onPrimary = Obs, primaryContainer = Color(0xFF123746),
    secondary = Violet, onSecondary = Obs, background = Obs, onBackground = Color(0xFFE8EDF4),
    surface = Graphite, onSurface = Color(0xFFE8EDF4), outline = Color(0xFF3A4252)
)
private val LightScheme = lightColorScheme(
    primary = Color(0xFF006B84), onPrimary = Color.White, secondary = Color(0xFF6842C2),
    background = Color(0xFFF4F6FA), onBackground = Color(0xFF151922),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF151922), outline = Color(0xFFC8CED8)
)

@Composable
fun OrreryTheme(theme: String = "system", content: @Composable () -> Unit) {
    val dark = if (theme == "dark") true else if (theme == "light") false else isSystemInDarkTheme()
    MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, typography = Typography(), content = content)
}
