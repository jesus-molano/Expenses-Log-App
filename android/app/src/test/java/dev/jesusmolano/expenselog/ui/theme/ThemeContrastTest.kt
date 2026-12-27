package dev.jesusmolano.expenselog.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * Puerta WCAG 2.1 sobre las 9 paletas Noctalia: texto ≥ 4,5:1 en fondo, superficie y variante;
 * `onAccent` sobre `accent` ≥ 4,5:1; borde de control ≥ 3,0:1 (WCAG 1.4.11).
 */
class ThemeContrastTest {
    private fun linearize(channel: Float): Double = if (channel <= 0.03928f) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)

    private fun luminance(color: Color): Double = 0.2126 * linearize(color.red) + 0.7152 * linearize(color.green) + 0.0722 * linearize(color.blue)

    private fun contrast(
        fg: Color,
        bg: Color,
    ): Double {
        val l1 = luminance(fg)
        val l2 = luminance(bg)
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    @Test
    fun allNineNoctaliaPalettesMeetWcagContrast() {
        for (p in NoctaliaPalettes.all) {
            val surfaces = listOf("bg" to p.bg, "surface" to p.surface, "surfaceVariant" to p.surfaceVariant)
            for ((name, surface) in surfaces) {
                val cPrimary = contrast(p.textPrimary, surface)
                val cSecondary = contrast(p.textSecondary, surface)
                val cMuted = contrast(p.textMuted, surface)
                val cAccentText = contrast(p.accentText, surface)
                assertTrue("${p.displayName} textPrimary/$name = $cPrimary", cPrimary >= 4.5)
                assertTrue("${p.displayName} textSecondary/$name = $cSecondary", cSecondary >= 4.5)
                assertTrue("${p.displayName} textMuted/$name = $cMuted", cMuted >= 4.5)
                assertTrue("${p.displayName} accentText/$name = $cAccentText", cAccentText >= 4.5)
            }
            val cOnAccent = contrast(p.onAccent, p.accent)
            assertTrue("${p.displayName} onAccent/accent = $cOnAccent", cOnAccent >= 4.5)

            val cBorderSurface = contrast(p.borderControl, p.surface)
            val cBorderVariant = contrast(p.borderControl, p.surfaceVariant)
            assertTrue("${p.displayName} borderControl/surface = $cBorderSurface", cBorderSurface >= 3.0)
            assertTrue("${p.displayName} borderControl/surfaceVariant = $cBorderVariant", cBorderVariant >= 3.0)
        }
    }
}
