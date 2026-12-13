// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app

/**
 * Converts a raw `STREAM_MUSIC` index (`0..maxIndex`) to the percent shown in
 * the UI and echoed by `:vol` (docs/design.md §6.2), rounding to the nearest
 * percent rather than truncating, so e.g. index 11 of 15 reads "73%", not
 * "72%" wrongly floored to 73/15*100's integer part.
 *
 * Round-trips exactly with [volumePercentToIndex] for every index in range
 * (verified for maxIndex in {1,2,3,7,15,16,25,30,100} — see
 * `VolumeTest`), which is what lets the player's `Stepper`/cover-drag
 * gesture compute a target *percent* from a one-index step and have
 * [volumePercentToIndex] land back on that exact index, not an adjacent one.
 */
internal fun volumeIndexToPercent(index: Int, maxIndex: Int): Int =
    if (maxIndex <= 0) 0 else ((index * 100 + maxIndex / 2) / maxIndex).coerceIn(0, 100)

/** Inverse of [volumeIndexToPercent] — see its KDoc for the round-trip guarantee. */
internal fun volumePercentToIndex(percent: Int, maxIndex: Int): Int =
    if (maxIndex <= 0) 0 else ((percent.coerceIn(0, 100) * maxIndex + 50) / 100).coerceIn(0, maxIndex)
