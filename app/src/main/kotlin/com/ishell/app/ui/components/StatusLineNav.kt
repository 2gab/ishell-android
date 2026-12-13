// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import com.ishell.app.modes.ModeRegistry
import kotlin.math.abs

/**
 * Pure navigation rules for touch on the status line (docs/design.md §4,
 * "Navegação pela linha de status") — no Compose types, so the circular
 * order, the tap hit test and the swipe threshold are unit-testable.
 *
 * Every result is a mode *number*; the caller turns it into the same `:N`
 * command a typed `:2` would run (`CommandRouter.switchToMode`), so the eco
 * and the TalkBack announcement are identical to the command.
 */
object StatusLineNav {

    /** Minimum touch target per mode number, in dp (docs/design.md §8 — the visible pill stays as is). */
    const val MIN_TARGET_DP = 44f

    /** A horizontal drag counts as a swipe past this distance alone… */
    const val SWIPE_DISTANCE_DP = 56f

    /** …or, for a quick flick, past [FLING_MIN_DISTANCE_DP] at this speed. */
    const val FLING_VELOCITY_DP_PER_S = 800f
    const val FLING_MIN_DISTANCE_DP = 24f

    /** The implemented mode after [current], wrapping from the last back to the first. */
    fun nextMode(current: Int, modes: List<Int> = implementedNumbers()): Int = step(current, modes, +1)

    /** The implemented mode before [current], wrapping from the first to the last. */
    fun previousMode(current: Int, modes: List<Int> = implementedNumbers()): Int = step(current, modes, -1)

    private fun step(current: Int, modes: List<Int>, delta: Int): Int {
        require(modes.isNotEmpty()) { "no implemented modes" }
        val index = modes.indexOf(current)
        // An unknown current mode (shouldn't happen) restarts from the home end of the list.
        if (index < 0) return if (delta > 0) modes.first() else modes.last()
        return modes[Math.floorMod(index + delta, modes.size)]
    }

    private fun implementedNumbers(): List<Int> = ModeRegistry.implemented.map { it.number }

    /** Horizontal extent of one visible mode pill, in any consistent unit (px in the app). */
    data class Target(val mode: Int, val left: Float, val right: Float) {
        val center: Float get() = (left + right) / 2f
    }

    /**
     * The mode whose touch target contains [x], or `null`. Each target is
     * the pill's own extent, widened symmetrically to at least [minWidth];
     * where widened targets overlap (narrow pills 6dp apart), the one whose
     * center is nearest wins — the same rule Compose uses for its own
     * minimum touch targets, so no tap is ever ambiguous.
     */
    fun modeAt(x: Float, targets: List<Target>, minWidth: Float): Int? =
        targets
            .filter { target ->
                val half = maxOf(target.right - target.left, minWidth) / 2f
                x >= target.center - half && x <= target.center + half
            }
            .minByOrNull { abs(x - it.center) }
            ?.mode

    /**
     * Where a finished horizontal drag on the status line leads, or `null`
     * if it was too short/slow to count (an ordinary tap with a little
     * jitter must never switch modes). `←` (negative [dx]) goes to the next
     * mode, `→` to the previous one, like turning pages.
     */
    fun swipeTarget(current: Int, dx: Float, velocityX: Float, density: Float, modes: List<Int> = implementedNumbers()): Int? {
        val distance = abs(dx)
        val isSwipe = distance >= SWIPE_DISTANCE_DP * density ||
            (distance >= FLING_MIN_DISTANCE_DP * density && abs(velocityX) >= FLING_VELOCITY_DP_PER_S * density)
        if (!isSwipe || dx == 0f) return null
        return if (dx < 0f) nextMode(current, modes) else previousMode(current, modes)
    }
}
