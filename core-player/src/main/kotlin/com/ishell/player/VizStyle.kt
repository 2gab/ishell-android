// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.player

/**
 * The visualizer render styles (docs/design.md §7): shared by every `cava`
 * pane and the full-screen zoom (§5) -- the style itself has no per-mode
 * state. Chosen by mode `C`'s `viz` key. [Off] draws only `viz off` and
 * stops the capture altogether ([VisualizerDisplay.setEnabled]).
 */
enum class VizStyle(val token: String) {
    Bars("bars"),
    Blocks("blocks"),
    Mirror("mirror"),
    Wave("wave"),
    Off("off"),
    ;

    companion object {
        fun fromToken(token: String): VizStyle? = entries.firstOrNull { it.token == token }
    }
}
