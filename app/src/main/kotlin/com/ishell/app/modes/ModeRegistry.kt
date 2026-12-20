// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.modes

/**
 * The modes this build of the app actually implements, in status-line order
 * (docs/design.md §4).
 *
 * This is a stand-in for the real source of truth: per docs/android.md §6,
 * the canonical mode list is meant to live as a `modes.toml` in
 * `ishell-core` (shared with the desktop TUI, "copy versionada, parser por
 * plataforma" like the theme YAMLs), read by this app via its own TOML
 * parser. That shared file doesn't exist yet — this Kotlin registry is
 * etapa 2a's placeholder for it, and should be replaced wholesale (not
 * extended mode-by-mode) once `modes.toml` ships.
 */
object ModeRegistry {
    /**
     * [token] is what the tab bar and `:` use for the mode — the number itself, or a letter for a scratchpad.
     * [chip] is its name in the modeline, [short] the one in the modeline's navigation.
     */
    data class ModeInfo(
        val number: Int,
        val label: String,
        val short: String,
        val token: String = number.toString(),
        val chip: String = label.uppercase(),
    )

    val implemented: List<ModeInfo> = listOf(
        ModeInfo(number = HOME, label = "ishell", short = "home", chip = "HOME"),
        ModeInfo(number = PLAYER, label = "player", short = "play"),
        ModeInfo(number = PLAYLIST, label = "playlist", short = "list"),
        ModeInfo(number = LIBRARY, label = "library", short = "lib"),
        ModeInfo(number = LYRICS, label = "lyrics", short = "lyr"),
        ModeInfo(number = MONITOR, label = "monitor", short = "mon"),
        ModeInfo(number = STATS, label = "stats", short = "stat"),
    )

    const val PLAYER = 2
    const val PLAYLIST = 3
    const val LIBRARY = 4

    /** Mode `6` (docs/design.md §6.6); also reached by `:lyrics`. */
    const val LYRICS = 6

    /** Mode `7` (docs/design.md §6.7); also reached by `:monitor`. */
    const val MONITOR = 7

    /** Mode `8` (docs/design.md §6.8); also reached by `:stats`. */
    const val STATS = 8

    /** The mode ishell boots into and the one `:q`/back always return to (docs/design.md §4). */
    const val HOME = 1

    /**
     * Internal id of mode `C` (config, docs/design.md §6.9). Not a real mode
     * number: `:c`/`:config` and the tab bar's `c` open it, `:100`
     * doesn't parse to it, and it's outside the swipe cycle ([implemented]).
     */
    const val CONFIG = 100

    /** Modes reached only by their letter, listed after [implemented] on the tab bar. */
    val scratchpads: List<ModeInfo> = listOf(ModeInfo(number = CONFIG, label = "config", short = "cfg", token = "c"))

    /** Everything the tab bar shows, in order. */
    val statusLine: List<ModeInfo> get() = implemented + scratchpads

    fun exists(number: Int): Boolean = statusLine.any { it.number == number }

    fun labelOf(number: Int): String? = statusLine.firstOrNull { it.number == number }?.label

    /** The mode's name in the modeline: `HOME`, `PLAYER`. */
    fun chipOf(number: Int): String = statusLine.firstOrNull { it.number == number }?.chip ?: number.toString()

    /** `"2"` for mode 2, `"c"` for config — what `:` takes and the echo shows. */
    fun tokenOf(number: Int): String = statusLine.firstOrNull { it.number == number }?.token ?: number.toString()
}
