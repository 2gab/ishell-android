// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.theme

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Recomputes the WCAG contrast pairs from docs/design.md §8 directly from
 * the hex values in that table (not from [IshellTokens], so a token typo
 * that happens to still compile can't also make this test rubber-stamp it).
 *
 * Fails if any of fg/dim/accent/accent2/ok/warn/err over `panel` drop below
 * the 4.5:1 WCAG AA (normal text) threshold.
 */
class ContrastTest {

    private val panel = 0x0F1419
    private val selection = 0xF5C26B
    private val selectionText = 0x0F1419

    private val requiredOverPanel = mapOf(
        "fg" to 0xD6E4EA,
        "dim" to 0x8A9BA6,
        "accent" to 0x2DD4BF,
        "accent2" to 0x22D3EE,
        "ok" to 0x86EFAC,
        "warn" to 0xFB923C,
        "err" to 0xFB7185,
    )

    @Test
    fun `fg dim accent accent2 ok warn err meet AA normal text over panel`() {
        for ((name, hex) in requiredOverPanel) {
            val ratio = contrastRatio(hex, panel)
            assertTrue(
                "$name over panel = ${"%.2f".format(ratio)}:1, expected >= 4.5:1 (WCAG AA normal text)",
                ratio >= 4.5,
            )
        }
    }

    @Test
    fun `faint over panel is large-text-only, not normal-text AA`() {
        // docs/design.md §8: faint does NOT pass AA for normal text (~3.4:1) —
        // only for large text (>=3:1). If a future token edit pushes this past
        // 4.5, that's fine; if it drops under 3.0, faint becomes unusable even
        // for its documented decorative/large-text use, which this guards.
        val ratio = contrastRatio(0x5C6B75, panel)
        assertTrue("faint over panel = ${"%.2f".format(ratio)}:1, expected >= 3:1 (AA large text)", ratio >= 3.0)
    }

    @Test
    fun `selection text meets AA`() {
        val ratio = contrastRatio(selectionText, selection)
        assertTrue("selectionText over selection = ${"%.2f".format(ratio)}:1, expected >= 4.5:1", ratio >= 4.5)
    }

    private fun contrastRatio(hexA: Int, hexB: Int): Double {
        val lumA = relativeLuminance(hexA)
        val lumB = relativeLuminance(hexB)
        val lighter = max(lumA, lumB)
        val darker = min(lumA, lumB)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(hex: Int): Double {
        val r = channel((hex shr 16) and 0xFF)
        val g = channel((hex shr 8) and 0xFF)
        val b = channel(hex and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun channel(value: Int): Double {
        val c = value / 255.0
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }
}
