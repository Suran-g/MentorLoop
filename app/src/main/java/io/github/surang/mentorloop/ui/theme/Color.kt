package io.github.surang.mentorloop.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Editorial minimal palette: warm paper and ink neutrals with a single restrained vermilion accent.
 */
@Immutable
data class MentorColors(
    val paper: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val ink: Color,
    val inkMuted: Color,
    val inkFaint: Color,
    val hairline: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val isDark: Boolean,
)

val MentorLightColors = MentorColors(
    paper = Color(0xFFF6F1E7),
    surface = Color(0xFFFCF9F2),
    surfaceMuted = Color(0xFFF1EADF),
    ink = Color(0xFF1F1B16),
    inkMuted = Color(0xFF665D52),
    inkFaint = Color(0xFF6B6052),
    hairline = Color(0xFFDDD3C2),
    accent = Color(0xFFB8431E),
    accentSoft = Color(0xFFF8EDE5),
    onAccent = Color(0xFFFCF9F2),
    isDark = false,
)

val MentorDarkColors = MentorColors(
    paper = Color(0xFF13110E),
    surface = Color(0xFF1B1814),
    surfaceMuted = Color(0xFF26221C),
    ink = Color(0xFFEFE8DB),
    inkMuted = Color(0xFFADA394),
    inkFaint = Color(0xFF998F82),
    hairline = Color(0xFF332D26),
    accent = Color(0xFFE5794E),
    accentSoft = Color(0xFF3A241A),
    onAccent = Color(0xFF1B110C),
    isDark = true,
)

val LocalMentorColors = staticCompositionLocalOf { MentorLightColors }

internal fun MentorColors.toMaterialColorScheme(): ColorScheme = if (isDark) {
    darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = accentSoft,
        onPrimaryContainer = ink,
        secondary = inkMuted,
        onSecondary = paper,
        secondaryContainer = surfaceMuted,
        onSecondaryContainer = ink,
        tertiary = ink,
        onTertiary = paper,
        background = paper,
        onBackground = ink,
        surface = surface,
        onSurface = ink,
        surfaceVariant = surfaceMuted,
        onSurfaceVariant = inkMuted,
        outline = hairline,
        outlineVariant = hairline,
        error = accent,
        onError = onAccent,
        scrim = Color.Black,
        surfaceContainerLowest = paper,
        surfaceContainerLow = paper,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = surfaceMuted,
    )
} else {
    lightColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = accentSoft,
        onPrimaryContainer = ink,
        secondary = inkMuted,
        onSecondary = paper,
        secondaryContainer = surfaceMuted,
        onSecondaryContainer = ink,
        tertiary = ink,
        onTertiary = paper,
        background = paper,
        onBackground = ink,
        surface = surface,
        onSurface = ink,
        surfaceVariant = surfaceMuted,
        onSurfaceVariant = inkMuted,
        outline = hairline,
        outlineVariant = hairline,
        error = accent,
        onError = onAccent,
        scrim = Color.Black,
        surfaceContainerLowest = paper,
        surfaceContainerLow = paper,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = surfaceMuted,
    )
}
