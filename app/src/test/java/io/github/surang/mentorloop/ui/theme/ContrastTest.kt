package io.github.surang.mentorloop.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * Guards the editorial palette against low-contrast text at small sizes. Text colors should
 * reach WCAG AA (4.5:1) on every surface role they are rendered on.
 */
class ContrastTest {
    @Test
    fun lightThemeTextColorsMeetAaContrastOnSurfaceRoles() {
        val colors = MentorLightColors
        val surfaces = listOf(
            "paper" to colors.paper,
            "surface" to colors.surface,
            "surfaceMuted" to colors.surfaceMuted,
        )
        for ((surfaceName, surface) in surfaces) {
            assertContrast("ink on $surfaceName", colors.ink, surface, 4.5)
            assertContrast("inkMuted on $surfaceName", colors.inkMuted, surface, 4.5)
            assertContrast("inkFaint on $surfaceName", colors.inkFaint, surface, 4.5)
            assertContrast("accent on $surfaceName", colors.accent, surface, 4.5)
        }
        assertContrast("inkFaint on accentSoft", colors.inkFaint, colors.accentSoft, 4.5)
        assertContrast("accent on accentSoft", colors.accent, colors.accentSoft, 4.5)
        assertContrast("onAccent on accent", colors.onAccent, colors.accent, 4.5)
    }

    @Test
    fun darkThemeTextColorsMeetAaContrastOnSurfaceRoles() {
        val colors = MentorDarkColors
        val surfaces = listOf(
            "paper" to colors.paper,
            "surface" to colors.surface,
            "surfaceMuted" to colors.surfaceMuted,
        )
        for ((surfaceName, surface) in surfaces) {
            assertContrast("ink on $surfaceName", colors.ink, surface, 4.5)
            assertContrast("inkMuted on $surfaceName", colors.inkMuted, surface, 4.5)
            assertContrast("inkFaint on $surfaceName", colors.inkFaint, surface, 4.5)
            assertContrast("accent on $surfaceName", colors.accent, surface, 4.5)
        }
        assertContrast("inkFaint on accentSoft", colors.inkFaint, colors.accentSoft, 4.5)
        assertContrast("accent on accentSoft", colors.accent, colors.accentSoft, 4.5)
        assertContrast("onAccent on accent", colors.onAccent, colors.accent, 4.5)
    }

    private fun assertContrast(label: String, foreground: Color, background: Color, min: Double) {
        val ratio = contrastRatio(foreground, background)
        assertTrue("$label contrast $ratio should be >= $min", ratio >= min)
    }

    private fun contrastRatio(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        val lighter = maxOf(la, lb)
        val darker = minOf(la, lb)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun luminance(color: Color): Double {
        fun channel(value: Float): Double {
            val c = value.toDouble()
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) +
            0.7152 * channel(color.green) +
            0.0722 * channel(color.blue)
    }
}
