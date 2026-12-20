// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.wallpaper

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File

/** Reads a picture upright and no larger than about [maxSidePx] a side. */
internal fun decodeWallpaper(file: File, maxSidePx: Int): ImageBitmap? =
    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decodeModern(file, maxSidePx) else decodeLegacy(file, maxSidePx))
        ?.asImageBitmap()

/** How much to shrink by: the largest power of two that leaves the longest side at least [maxSidePx]. */
internal fun sampleSizeFor(width: Int, height: Int, maxSidePx: Int): Int {
    var sample = 1
    while (maxOf(width, height) / (sample * 2) >= maxSidePx) sample *= 2
    return sample
}

@RequiresApi(Build.VERSION_CODES.P)
private fun decodeModern(file: File, maxSidePx: Int): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
        decoder.setTargetSampleSize(sampleSizeFor(info.size.width, info.size.height, maxSidePx))
    }

/** Before API 28 nothing turns a photo upright, so its Exif tag is applied by hand. The platform's reader is enough for one JPEG tag: no new dependency. */
@SuppressLint("ExifInterface")
private fun decodeLegacy(file: File, maxSidePx: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, maxSidePx) }
    val bitmap = BitmapFactory.decodeFile(file.path, options) ?: return null
    val orientation = runCatching {
        ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val degrees = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> return bitmap
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees) }, true)
}
