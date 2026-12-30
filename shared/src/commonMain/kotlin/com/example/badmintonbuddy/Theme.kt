package com.example.badmintonbuddy

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

// Built once, not on every redraw of App().

private val ForestLight = lightColorScheme(
    primary = Color(0xFF00634B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6F5E9),
    onPrimaryContainer = Color(0xFF003B2B),
    secondary = Color(0xFF28785F),
    onSecondary = Color.White,
    background = Color(0xFFF8F8F5),
    onBackground = Color(0xFF191C19),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF202421),
    surfaceVariant = Color(0xFFEEF1EC),
    onSurfaceVariant = Color(0xFF4C554F),
    outline = Color(0xFFB7C3BB)
)

private val ForestDark = darkColorScheme(
    primary = Color(0xFF75D9B5),
    onPrimary = Color(0xFF003829),
    primaryContainer = Color(0xFF00523F),
    onPrimaryContainer = Color(0xFFD6F5E9),
    secondary = Color(0xFFA3DCC7),
    background = Color(0xFF111714),
    onBackground = Color(0xFFEEF4F0),
    surface = Color(0xFF1A221E),
    onSurface = Color(0xFFEEF4F0),
    surfaceVariant = Color(0xFF28352E),
    onSurfaceVariant = Color(0xFFC1CDC5),
    outline = Color(0xFF7A8B80)
)

private val ContrastColors = darkColorScheme(
    primary = Color(0xFFFFFF00),
    onPrimary = Color.Black,
    // Dark containers keep yellow accents and white text readable (Material defaults are purple).
    primaryContainer = Color(0xFF2A2A00),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFFFFFF00),
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF2A2A00),
    onSecondaryContainer = Color.White,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color(0xFF121212),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF242424),
    onSurfaceVariant = Color.White,
    outline = Color.White
)

/** Text never grows past twice its designed size, however the phone's and the app's scales combine. */
private const val MAX_FONT_SCALE = 2f

/**
 * The app's colours and text size. High contrast wins over dark mode. [textScale] multiplies the phone's
 * own font scale.
 */
@Composable
internal fun AppTheme(highContrast: Boolean, dark: Boolean, textScale: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, (density.fontScale * textScale).coerceAtMost(MAX_FONT_SCALE))
    ) {
        MaterialTheme(
            colorScheme = when {
                highContrast -> ContrastColors
                dark -> ForestDark
                else -> ForestLight
            },
            content = content
        )
    }
}
