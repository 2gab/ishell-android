// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.platform.LocalDensity
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.app.ui.theme.IshellTokens
import kotlin.math.sin

/**
 * Wallpaper options (docs/design.md §2, §6.9's `look` → `wallpaper` picker).
 * [None] is the default (docs/design.md §11, ADR 0005) — a solid `bg`,
 * "estilo terminal"; [Mountains] is the pixel-art skyline the mockups show,
 * available as an option once `config` (§6.9) exists, not yet wired to any UI.
 */
enum class WallpaperStyle { None, Mountains }

/** Dispatches to the current [WallpaperStyle]; [WallpaperStyle.None] draws nothing (the screen's own solid `bg` already shows). */
@Composable
fun Wallpaper(style: WallpaperStyle, modifier: Modifier = Modifier) {
    when (style) {
        WallpaperStyle.None -> {}
        WallpaperStyle.Mountains -> MountainWallpaper(modifier)
    }
}

/**
 * Deterministic pixel-art mountain skyline (docs/design.md §2), rendered
 * once per screen size into a cached [ImageBitmap] and blitted every frame
 * after that — never redrawn pixel-by-pixel per frame. Pure function of
 * (size, tokens): same inputs always produce the same bitmap, no
 * [kotlin.random.Random] involved.
 */
@Composable
fun MountainWallpaper(modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }.toInt().coerceAtLeast(1)
        val heightPx = with(density) { maxHeight.toPx() }.toInt().coerceAtLeast(1)

        val bitmap = remember(widthPx, heightPx, tokens) {
            renderMountains(widthPx, heightPx, tokens)
        }

        Box(Modifier.fillMaxSize().drawBehind { drawImage(bitmap) })
    }
}

private fun renderMountains(width: Int, height: Int, tokens: IshellTokens): ImageBitmap {
    val bitmap = ImageBitmap(width, height)
    val canvas = Canvas(bitmap)
    val paint = Paint()

    paint.color = tokens.bg
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)

    // Pixel-art block size scales with screen width so the silhouette keeps
    // the same chunky look on phones and tablets alike.
    val block = (width / 48).coerceAtLeast(4)
    val columns = (width / block) + 1

    fun layerHeight(col: Int, seed: Float, baseFrac: Float, ampFrac: Float): Int {
        val x = col.toFloat()
        val noise = sin(x * 0.18f + seed) * 0.5f +
            sin(x * 0.07f + seed * 2.7f) * 0.3f +
            sin(x * 0.31f + seed * 5.1f) * 0.2f
        val normalized = (noise + 1f) / 2f // 0..1
        val h = height * (baseFrac + ampFrac * normalized)
        return (h / block).toInt() * block
    }

    fun drawLayer(seed: Float, baseFrac: Float, ampFrac: Float, color: androidx.compose.ui.graphics.Color) {
        paint.color = color
        for (col in 0 until columns) {
            val h = layerHeight(col, seed, baseFrac, ampFrac)
            if (h <= 0) continue
            val left = col * block.toFloat()
            canvas.drawRect(left, (height - h).toFloat(), left + block + 1f, height.toFloat(), paint)
        }
    }

    // Far layer first (darker, taller baseline sits lower in the frame — i.e.
    // visually "further back"), near layer on top.
    drawLayer(seed = 11f, baseFrac = 0.08f, ampFrac = 0.16f, color = tokens.deepDark)
    drawLayer(seed = 37f, baseFrac = 0.02f, ampFrac = 0.20f, color = tokens.deep)

    return bitmap
}
