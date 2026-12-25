package io.orrery.android.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Canvas = Color(0xFF111113)
private val SurfaceLow = Color(0xFF18181B)
private val Surface = Color(0xFF1E1E22)
private val TextPrimary = Color(0xFFF3F0F2)
private val TextMuted = Color(0xFFADAAAD)
private val Outline = Color(0xFF2E2E34)
private val Crimson = Color(0xFFE11D48)
private val Brass = Color(0xFFFFC640)
private val Mint = Color(0xFF74D8BD)

private fun paletteAccent(name: String, dark: Boolean): Color = when (name) {
    "crimson" -> if (dark) Crimson else Color(0xFFB7193D)
    "teal" -> if (dark) Color(0xFF00836C) else Color(0xFF006B59)
    "cyan" -> if (dark) Color(0xFF087A98) else Color(0xFF086A82)
    "amber" -> if (dark) Color(0xFF8A5C00) else Color(0xFF805300)
    "rose" -> if (dark) Color(0xFFAD3C5A) else Color(0xFF9B354E)
    else -> if (dark) Crimson else Color(0xFFB7193D)
}

@Composable
fun OrreryTheme(theme: String = "system", accent: String = "crimson", content: @Composable () -> Unit) {
    val dark = when (theme) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val primary = paletteAccent(accent, dark)
    val scheme = if (dark) {
        darkColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = primary.copy(alpha = 0.20f),
            onPrimaryContainer = TextPrimary,
            secondary = Brass,
            onSecondary = Color(0xFF402D00),
            secondaryContainer = Color(0xFFE3AA00),
            onSecondaryContainer = Color(0xFF261A00),
            tertiary = Mint,
            onTertiary = Color(0xFF00382D),
            tertiaryContainer = Color(0xFF00836C),
            onTertiaryContainer = Color(0xFFEEFFF7),
            background = Canvas,
            onBackground = TextPrimary,
            surface = SurfaceLow,
            onSurface = TextPrimary,
            surfaceVariant = Surface,
            onSurfaceVariant = TextMuted,
            outline = Outline,
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005)
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFF6E5EA),
            onPrimaryContainer = Color(0xFF7F1837),
            secondary = Color(0xFF805A00),
            onSecondary = Color.White,
            tertiary = Color(0xFF087A61),
            onTertiary = Color.White,
            background = Color(0xFFF7F6F7),
            onBackground = Color(0xFF211F22),
            surface = Color.White,
            onSurface = Color(0xFF211F22),
            surfaceVariant = Color(0xFFF0EEF1),
            onSurfaceVariant = Color(0xFF625D64),
            outline = Color(0xFFD8D3D9),
            error = Color(0xFFA31F36),
            onError = Color.White
        )
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = Typography(),
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(8.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(20.dp),
            extraLarge = RoundedCornerShape(24.dp)
        ),
        content = content
    )
}
