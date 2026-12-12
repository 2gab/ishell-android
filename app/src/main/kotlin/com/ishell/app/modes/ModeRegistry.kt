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
    data class ModeInfo(val number: Int, val label: String)

    val implemented: List<ModeInfo> = listOf(
        ModeInfo(number = 1, label = "ishell"),
        ModeInfo(number = 2, label = "player"),
        ModeInfo(number = 3, label = "playlist"),
        ModeInfo(number = 4, label = "library"),
    )

    /** The mode ishell boots into and the one `:q`/back always return to (docs/design.md §4). */
    const val HOME = 1

    fun exists(number: Int): Boolean = implemented.any { it.number == number }

    fun labelOf(number: Int): String? = implemented.firstOrNull { it.number == number }?.label
}
