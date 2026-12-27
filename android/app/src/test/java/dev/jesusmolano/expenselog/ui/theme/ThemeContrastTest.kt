package dev.jesusmolano.expenselog.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import dev.jesusmolano.expenselog.core.model.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Puerta WCAG 2.1 sobre las 6 paletas Noctalia diferenciadas:
 * - texto principal, secundario, sutil, acento y los 4 colores de estado ≥ 4,5:1
 * - `onAccent` sobre `accent` ≥ 4,5:1
 * - borde de control ≥ 3,0:1 (WCAG 1.4.11)
 * - al menos 4 temas oscuros y 2 claros, claramente diferenciados entre sí
 * - migración limpia de todos los IDs retirados y heredados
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

    private fun rgbDistance(a: Color, b: Color): Double {
        val dr = (a.red - b.red) * 255.0
        val dg = (a.green - b.green) * 255.0
        val db = (a.blue - b.blue) * 255.0
        return sqrt(dr * dr + dg * dg + db * db)
    }

    @Test
    fun allSixNoctaliaPalettesMeetWcagContrast() {
        assertEquals(6, NoctaliaPalettes.all.size)
        for (p in NoctaliaPalettes.all) {
            val surfaces = listOf(
                "bg" to p.bg,
                "surface" to p.surface,
                "surfaceVariant" to p.surfaceVariant,
                "surfaceHover" to p.surfaceHover,
            )
            for ((name, surface) in surfaces) {
                val checks = listOf(
                    "textPrimary" to p.textPrimary,
                    "textSecondary" to p.textSecondary,
                    "textMuted" to p.textMuted,
                    "accentText" to p.accentText,
                    "statusPaid" to p.statusPaid,
                    "statusWarning" to p.statusWarning,
                    "statusError" to p.statusError,
                    "statusInfo" to p.statusInfo,
                )
                for ((role, color) in checks) {
                    val ratio = contrast(color, surface)
                    assertTrue("${p.displayName} $role/$name = $ratio", ratio >= 4.5)
                }
            }
            val cOnAccent = contrast(p.onAccent, p.accent)
            assertTrue("${p.displayName} onAccent/accent = $cOnAccent", cOnAccent >= 4.5)

            val cBorderBg = contrast(p.borderControl, p.bg)
            val cBorderSurface = contrast(p.borderControl, p.surface)
            val cBorderVariant = contrast(p.borderControl, p.surfaceVariant)
            assertTrue("${p.displayName} borderControl/bg = $cBorderBg", cBorderBg >= 3.0)
            assertTrue("${p.displayName} borderControl/surface = $cBorderSurface", cBorderSurface >= 3.0)
            assertTrue("${p.displayName} borderControl/surfaceVariant = $cBorderVariant", cBorderVariant >= 3.0)

            val armedRevealBg = p.statusPaid.copy(alpha = if (p.isLight) 0.20f else 0.30f).compositeOver(p.bg)
            val cRevealPaid = contrast(p.statusPaid, armedRevealBg)
            assertTrue("${p.displayName} statusPaid/armedRevealBg = $cRevealPaid", cRevealPaid >= 4.5)
        }
    }

    @Test
    fun palettesIncludeDarkAndLightModesAndAreVisuallyDistinct() {
        val lightCount = NoctaliaPalettes.all.count { it.isLight }
        val darkCount = NoctaliaPalettes.all.count { !it.isLight }
        assertTrue("Expected at least 2 light themes, got $lightCount", lightCount >= 2)
        assertTrue("Expected at least 4 dark themes, got $darkCount", darkCount >= 4)

        for (i in NoctaliaPalettes.all.indices) {
            for (j in i + 1 until NoctaliaPalettes.all.size) {
                val a = NoctaliaPalettes.all[i]
                val b = NoctaliaPalettes.all[j]
                val bgDist = rgbDistance(a.bg, b.bg)
                val accentDist = rgbDistance(a.accent, b.accent)
                val lumDiff = abs(luminance(a.bg) - luminance(b.bg))
                assertTrue(
                    "Themes ${a.displayName} and ${b.displayName} are too similar (bgDist=$bgDist, accentDist=$accentDist, lumDiff=$lumDiff)",
                    bgDist >= 18.0 || accentDist >= 70.0 || lumDiff >= 0.05,
                )
            }
        }
    }

    @Test
    fun normalizeMigratesAllCurrentAndLegacyThemeIds() {
        assertEquals(AppTheme.FIELD_INSTRUMENT, AppTheme.normalize("field-instrument"))
        assertEquals(AppTheme.OBSIDIAN_AMBER, AppTheme.normalize("obsidian-amber"))
        assertEquals(AppTheme.JADE_TERRACE, AppTheme.normalize("jade-terrace"))
        assertEquals(AppTheme.MERIDIAN_ISLANDS, AppTheme.normalize("meridian-islands"))
        assertEquals(AppTheme.WASHI_PAPER, AppTheme.normalize("washi-paper"))
        assertEquals(AppTheme.NORDIC_DAY, AppTheme.normalize("nordic-day"))

        assertEquals(AppTheme.FIELD_INSTRUMENT, AppTheme.normalize("sumi-ink"))
        assertEquals(AppTheme.FIELD_INSTRUMENT, AppTheme.normalize("atlas"))
        assertEquals(AppTheme.OBSIDIAN_AMBER, AppTheme.normalize("kuroi-carbon"))
        assertEquals(AppTheme.MERIDIAN_ISLANDS, AppTheme.normalize("nord"))
        assertEquals(AppTheme.MERIDIAN_ISLANDS, AppTheme.normalize("tokyo-night"))
        assertEquals(AppTheme.MERIDIAN_ISLANDS, AppTheme.normalize("vice-afterglow"))
        assertEquals(AppTheme.MERIDIAN_ISLANDS, AppTheme.normalize("catppuccin"))
        assertEquals(AppTheme.MERIDIAN_ISLANDS, AppTheme.normalize("rose-pine"))
        assertEquals(AppTheme.MERIDIAN_ISLANDS, AppTheme.normalize("dracula"))
        assertEquals(AppTheme.MERIDIAN_ISLANDS, AppTheme.normalize("dark"))
        assertEquals(AppTheme.WASHI_PAPER, AppTheme.normalize("light"))
        assertEquals(AppTheme.DEFAULT, AppTheme.normalize("unknown-theme"))
        assertEquals(AppTheme.DEFAULT, AppTheme.normalize(null))
    }
}
