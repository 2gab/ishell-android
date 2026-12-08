// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.ishell.app.ui.theme.IshellTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

/** Side of the downscaled grid the "pixel" filter (docs/android.md §6) reduces any cover to. */
private const val PIXEL_GRID = 16

/**
 * Track cover (docs/design.md §6.2): embedded artwork through the "pixel"
 * filter when [coverArt] decodes to something, the procedural placeholder
 * otherwise. Never extracts a color palette from the art to feed the theme
 * (§6.2 — explicitly out of scope, decorative only).
 */
@Composable
fun TrackCover(coverArt: ByteArray?, seed: Int, modifier: Modifier = Modifier) {
    if (coverArt == null) {
        PixelCover(seed = seed, modifier = modifier)
        return
    }

    // Decoding + downscaling off the main thread: embedded art can be a few
    // hundred KB to a couple MB, too much to decode during composition.
    val pixelated by produceState<ImageBitmap?>(initialValue = null, coverArt) {
        value = withContext(Dispatchers.Default) { coverArt.toPixelatedBitmap() }
    }

    val bitmap = pixelated
    if (bitmap == null) {
        PixelCover(seed = seed, modifier = modifier)
    } else {
        Canvas(modifier = modifier.fillMaxSize()) {
            drawPixelated(bitmap)
        }
    }
}

/**
 * Downscales to a [PIXEL_GRID]-per-side bitmap by nearest-neighbor sampling
 * (`filter = false`) — point sampling, not averaging — and stops there: no
 * palette quantization, the real pixel colors are kept as-is (docs/android.md
 * §6's "pixel" filter, as opposed to "ansi").
 */
private fun ByteArray.toPixelatedBitmap(): ImageBitmap? {
    val decoded = BitmapFactory.decodeByteArray(this, 0, size) ?: return null
    val small = Bitmap.createScaledBitmap(decoded, PIXEL_GRID, PIXEL_GRID, /* filter = */ false)
    if (small !== decoded) decoded.recycle()
    return small.asImageBitmap()
}

/** Draws [bitmap] scaled up to fill this [DrawScope] with nearest-neighbor (blocky) upscaling. */
private fun DrawScope.drawPixelated(bitmap: ImageBitmap) {
    drawImage(
        image = bitmap,
        dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()),
        filterQuality = FilterQuality.None,
    )
}

/**
 * Deterministic pixel-art placeholder cover, seeded by track identity.
 *
 * There is no real album-art pipeline yet (no embedded-art extraction, no
 * MediaStore art lookup) — that's a later etapa. This stands in for
 * "capa (pixel art)" (docs/design.md §6.1/§6.2) in the meantime: same
 * [seed] always renders the same mosaic, so a given track's placeholder
 * cover doesn't flicker between recompositions.
 */
@Composable
fun PixelCover(seed: Int, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val palette = remember(tokens) {
        listOf(tokens.deepDark, tokens.deep, tokens.accent, tokens.accent2)
    }
    Canvas(modifier = modifier) {
        val grid = 12
        val cellW = size.width / grid
        val cellH = size.height / grid
        val random = Random(seed)
        // A couple of `warn` pixels as the one highlight accent, matching the
        // mockups' cover art (a few orange pixels among the teal mosaic).
        val warnCount = 2
        val warnCells = (0 until warnCount).map { random.nextInt(grid) to random.nextInt(grid) }.toSet()

        for (row in 0 until grid) {
            for (col in 0 until grid) {
                val color = if ((row to col) in warnCells) {
                    tokens.warn
                } else {
                    palette[random.nextInt(palette.size)]
                }
                drawRect(
                    color = color,
                    topLeft = Offset(col * cellW, row * cellH),
                    size = Size(cellW + 1f, cellH + 1f),
                )
            }
        }
    }
}
