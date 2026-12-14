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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.ishell.app.config.IshellConfig
import com.ishell.app.ui.theme.IshellTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

/** Side of the downscaled grid the "pixel" filter (docs/android.md §6) reduces any cover to. */
private const val PIXEL_GRID = 16

/** Longest side a `full` cover is decoded at — plenty for the largest cover slot, without holding a 3000px bitmap. */
private const val FULL_COVER_MAX_PX = 512

/**
 * Track cover (docs/design.md §6.2): embedded artwork when [coverArt]
 * decodes to something, the procedural placeholder otherwise. How the art
 * is drawn follows mode `C`'s `cover` key ([IshellTheme.cover]): `pixel`
 * (the default) runs it through the "pixel" filter, `full` shows it as is,
 * center-cropped to the slot. Every screen that shows a cover goes through
 * here, so the setting applies everywhere at once. Never extracts a color
 * palette from the art to feed the theme (§6.2 — decorative only).
 */
@Composable
fun TrackCover(coverArt: ByteArray?, seed: Int, modifier: Modifier = Modifier) {
    if (coverArt == null) {
        PixelCover(seed = seed, modifier = modifier)
        return
    }

    val style = IshellTheme.cover
    // Decoding + downscaling off the main thread: embedded art can be a few
    // hundred KB to a couple MB, too much to decode during composition.
    val decoded by produceState<ImageBitmap?>(initialValue = null, coverArt, style) {
        value = withContext(Dispatchers.Default) {
            when (style) {
                IshellConfig.Cover.Pixel -> coverArt.toPixelatedBitmap()
                IshellConfig.Cover.Full -> coverArt.toFullBitmap()
            }
        }
    }

    val bitmap = decoded
    if (bitmap == null) {
        PixelCover(seed = seed, modifier = modifier)
    } else {
        Canvas(modifier = modifier.fillMaxSize()) {
            when (style) {
                IshellConfig.Cover.Pixel -> drawPixelated(bitmap)
                IshellConfig.Cover.Full -> drawCenterCropped(bitmap)
            }
        }
    }
}

/** Decodes at most [FULL_COVER_MAX_PX] on the longest side (power-of-two subsampling, then an exact scale). */
private fun ByteArray.toFullBitmap(): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(this, 0, size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= FULL_COVER_MAX_PX) sample *= 2
    val decoded = BitmapFactory.decodeByteArray(this, 0, size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    return decoded.asImageBitmap()
}

/** Fills this [DrawScope] with [bitmap], scaled smoothly and cropped around its center (no letterboxing). */
private fun DrawScope.drawCenterCropped(bitmap: ImageBitmap) {
    val scale = maxOf(size.width / bitmap.width, size.height / bitmap.height)
    val srcWidth = (size.width / scale).toInt().coerceIn(1, bitmap.width)
    val srcHeight = (size.height / scale).toInt().coerceIn(1, bitmap.height)
    drawImage(
        image = bitmap,
        srcOffset = IntOffset((bitmap.width - srcWidth) / 2, (bitmap.height - srcHeight) / 2),
        srcSize = IntSize(srcWidth, srcHeight),
        dstSize = IntSize(size.width.toInt(), size.height.toInt()),
        filterQuality = FilterQuality.Medium,
    )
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
        dstSize = IntSize(size.width.toInt(), size.height.toInt()),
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
