// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

/**
 * The four visualizer render styles (docs/design.md §7): shared by every
 * `cava` pane and the full-screen zoom (§5) -- the style itself has no
 * per-mode state, just whichever one was last picked (see the
 * `VisualizerViewModel` that holds it).
 */
enum class VizStyle(val token: String) {
    Bars("bars"),
    Blocks("blocks"),
    Mirror("mirror"),
    Wave("wave"),
    ;

    companion object {
        fun fromToken(token: String): VizStyle? = entries.firstOrNull { it.token == token }
    }
}
