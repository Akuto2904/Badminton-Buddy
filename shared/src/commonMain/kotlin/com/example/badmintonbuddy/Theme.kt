package com.example.badmintonbuddy

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

// Built once, not on every redraw of App(). Every role the app's components use is set here: any role left
// out falls back to Material's own purple.

private val ForestLight = lightColorScheme(
    primary = Color(0xFF00634B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6F5E9),
    onPrimaryContainer = Color(0xFF003B2B),
    secondary = Color(0xFF28785F),
    onSecondary = Color.White,
    // Selected chips, segments and tabs.
    secondaryContainer = Color(0xFFCDEBDD),
    onSecondaryContainer = Color(0xFF0A2A1F),
    // Rests and match prompts, so they stand apart from the drill's green.
    tertiary = Color(0xFF3A6470),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD3E9F0),
    onTertiaryContainer = Color(0xFF0B1F26),
    background = Color(0xFFF8F8F5),
    onBackground = Color(0xFF191C19),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF202421),
    surfaceVariant = Color(0xFFEEF1EC),
    onSurfaceVariant = Color(0xFF4C554F),
    // At least 3:1 on every surface, so chips, switches and buttons have a visible edge.
    outline = Color(0xFF6F7B73),
    outlineVariant = Color(0xFFC3CDC6),
    // Sheets, tab bar, menus and dialogs, cards: a little darker each step.
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F5F0),
    surfaceContainer = Color(0xFFECF1EC),
    surfaceContainerHigh = Color(0xFFE6ECE6),
    surfaceContainerHighest = Color(0xFFE4EBE5),
    inverseSurface = Color(0xFF2D322F),
    inverseOnSurface = Color(0xFFEFF2ED),
    inversePrimary = Color(0xFF75D9B5)
)

private val ForestDark = darkColorScheme(
    primary = Color(0xFF75D9B5),
    onPrimary = Color(0xFF003829),
    primaryContainer = Color(0xFF00523F),
    onPrimaryContainer = Color(0xFFD6F5E9),
    secondary = Color(0xFFA3DCC7),
    onSecondary = Color(0xFF0A3A2B),
    secondaryContainer = Color(0xFF2B4A3E),
    onSecondaryContainer = Color(0xFFCDEBDD),
    tertiary = Color(0xFFA2CDDA),
    onTertiary = Color(0xFF033641),
    tertiaryContainer = Color(0xFF214C58),
    onTertiaryContainer = Color(0xFFD3E9F0),
    background = Color(0xFF111714),
    onBackground = Color(0xFFEEF4F0),
    surface = Color(0xFF1A221E),
    onSurface = Color(0xFFEEF4F0),
    surfaceVariant = Color(0xFF28352E),
    onSurfaceVariant = Color(0xFFC1CDC5),
    outline = Color(0xFF7A8B80),
    outlineVariant = Color(0xFF3E4C44),
    surfaceContainerLowest = Color(0xFF0C110F),
    surfaceContainerLow = Color(0xFF18201C),
    surfaceContainer = Color(0xFF1C2521),
    surfaceContainerHigh = Color(0xFF232E29),
    surfaceContainerHighest = Color(0xFF28342E),
    inverseSurface = Color(0xFFDDE5DF),
    inverseOnSurface = Color(0xFF2A312D),
    inversePrimary = Color(0xFF00634B)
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
    tertiary = Color(0xFFFFFF00),
    onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF2A2A00),
    onTertiaryContainer = Color.White,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color(0xFF121212),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF242424),
    onSurfaceVariant = Color.White,
    outline = Color.White,
    outlineVariant = Color(0xFFBDBDBD),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0E0E0E),
    surfaceContainer = Color(0xFF141414),
    surfaceContainerHigh = Color(0xFF1C1C1C),
    surfaceContainerHighest = Color(0xFF242424),
    inverseSurface = Color.White,
    inverseOnSurface = Color.Black,
    inversePrimary = Color(0xFF5C5C00)
)

/** Which colours the app uses, as chosen in Settings. */
enum class ThemeMode(val label: String) {
    /** Follows the phone's own dark mode. */
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark");

    fun isDark(phoneIsDark: Boolean): Boolean = when (this) {
        SYSTEM -> phoneIsDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        fun fromName(name: String?): ThemeMode? = entries.firstOrNull { it.name == name }
    }
}

/** Whether the app is dark right now. High contrast counts: it is drawn on black. */
@Composable
fun appIsDark(): Boolean {
    val mode by SettingsRepository.themeMode.collectAsState()
    val highContrast by SettingsRepository.highContrastMode.collectAsState()
    return highContrast || mode.isDark(isSystemInDarkTheme())
}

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
