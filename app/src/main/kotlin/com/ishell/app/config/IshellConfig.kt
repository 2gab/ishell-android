// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.config

import com.ishell.app.lyrics.LyricsStyle
import com.ishell.player.VizStyle

/**
 * The app's single source of truth for user settings (docs/design.md §6.9,
 * mode `C`). Every field has its default here, and only here: `:set all&`
 * is literally `IshellConfig()`.
 *
 * Persisted as `config.toml` by [ConfigStore]; exposed to the UI as a
 * `StateFlow<IshellConfig>`.
 */
data class IshellConfig(
    /** Color theme; its tokens are [com.ishell.app.ui.theme.IshellTokens.forTheme]. */
    val theme: Theme = Theme.Ishell,
    val density: Density = Density.Comfortable,
    /** Visualizer style for every `cava` pane and the full-screen zoom; [VizStyle.Off] also stops the capture. */
    val viz: VizStyle = VizStyle.Bars,
    val cover: Cover = Cover.Pixel,
    /** Behind every mode but the player, which has its own: [playerWallpaper]. */
    val wallpaper: Wallpaper = Wallpaper.Mountains,
    val playerWallpaper: Wallpaper = Wallpaper.Cava,
    /** The visualizer over [playerWallpaper], whatever it is; no difference over [Wallpaper.Cava]. */
    val playerCava: Boolean = false,
    /** How much a [Wallpaper.System] or [Wallpaper.Image] wallpaper is darkened, in percent. */
    val wallpaperDimPercent: Int = WALLPAPER_DIM.default,
    /** How the current lyrics line is drawn in mode 6 and the home's `lyrics` pane (docs/design.md §6.6). */
    val lyricsStyle: LyricsStyle = LyricsStyle.Cursor,
    /** Base text size in sp; every other text size scales proportionally from it. */
    val fontSp: Int = FONT.default,
    /** Opacity of the panes' background, in percent. */
    val panesPercent: Int = PANES.default,
    val autosave: Boolean = true,
    /** How long a dirty playlist sits untouched before autosave commits it, in seconds. */
    val autosaveIntervalS: Int = AUTOSAVE_INTERVAL.default,
    /** Whether finished plays are recorded in the listening history (docs/design.md §6.8). `off` stops recording; it never deletes anything. */
    val history: Boolean = true,
    /** Hides the system's status bar; the tab bar then shows the battery and the clock itself (docs/design.md §4). */
    val fullscreen: Boolean = true,
    /** Turning the screen off locks the app's touches (docs/design.md §3.2). */
    val lockOnScreenOff: Boolean = false,
    /** The modeline's `user` segment; empty hides it. Until the profile mode exists, this is all there is of it. */
    val nick: String = "",
) {
    enum class Theme(val token: String) {
        Ishell("ishell"),
        TokyoNight("tokyonight"),
        Gruvbox("gruvbox"),
        Catppuccin("catppuccin"),
        Nord("nord"),
        Dracula("dracula"),
        Matrix("matrix"),
        Discovery("discovery"),
        ;

        companion object {
            fun fromToken(token: String): Theme? = entries.firstOrNull { it.token == token }
        }
    }

    enum class Density(val token: String) { Comfortable("comfortable"), Compact("compact") }

    enum class Cover(val token: String) { Pixel("pixel"), Full("full") }

    enum class Wallpaper(val token: String) {
        Cava("cava"),
        Mountains("mountains"),

        /** The phone's own, seen through the window. */
        System("system"),

        /** The picture chosen with `:wallpaper pick`. */
        Image("image"),
        None("none"),
    }

    /**
     * An inclusive integer range walked in fixed steps, the model behind
     * every [com.ishell.app.ui.components.Stepper] in mode `C`. Pure so the
     * limits are unit-testable without Compose.
     */
    data class StepRange(val min: Int, val max: Int, val step: Int, val default: Int) {
        init {
            require(min <= default && default <= max) { "default $default outside $min..$max" }
            require(step > 0 && (max - min) % step == 0) { "step $step does not divide $min..$max" }
        }

        fun canDecrement(value: Int): Boolean = value > min
        fun canIncrement(value: Int): Boolean = value < max

        /** One step down, clamped at [min]; an off-grid value snaps to the grid point below it. */
        fun decrement(value: Int): Int = (snapDown(value - 1)).coerceIn(min, max)

        /** One step up, clamped at [max]; an off-grid value snaps to the grid point above it. */
        fun increment(value: Int): Int = (snapDown(value) + step).coerceIn(min, max)

        /** Whether [value] is a value this range can hold (inside and on the step grid). */
        fun accepts(value: Int): Boolean = value in min..max && (value - min) % step == 0

        private fun snapDown(value: Int): Int = min + Math.floorDiv(value - min, step) * step
    }

    companion object {
        const val SCHEMA_VERSION = 1

        /** The modeline has one line for everything, so a nick is a short single word. */
        const val NICK_MAX_CHARS = 16

        /** [raw] as a nick, or `null` if it has spaces or control characters, or is too long. Empty is valid: no nick. */
        fun nickOrNull(raw: String): String? =
            raw.trim().takeIf { nick -> nick.length <= NICK_MAX_CHARS && nick.none { it.isWhitespace() || it.isISOControl() } }

        /** `font`: 11–17sp. The default (13) is the size every screen had before this setting existed. */
        val FONT = StepRange(min = 11, max = 17, step = 1, default = 13)

        /** `wallpaper_dim`: 0–90%, in steps of 10. */
        val WALLPAPER_DIM = StepRange(min = 0, max = 90, step = 10, default = 40)

        /** `panes`: 60–100%, in steps of 5. */
        val PANES = StepRange(min = 60, max = 100, step = 5, default = 80)

        /** `autosave_interval`: 10–120s, in steps of 10. */
        val AUTOSAVE_INTERVAL = StepRange(min = 10, max = 120, step = 10, default = 30)
    }
}
