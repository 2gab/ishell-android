// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.ishell.app.config.IshellConfig

/** The three layers of the `mountains` wallpaper (docs/design.md §2), from the farthest to the nearest. */
data class MountainTones(val far: Color, val middle: Color, val near: Color) {
    companion object {
        /** The two far layers are [bg] tinted with [deepDark], the near one [deepDark] itself, translucent. */
        fun of(bg: Color, deepDark: Color) = MountainTones(
            far = deepDark.copy(alpha = 0.18f).compositeOver(bg),
            middle = deepDark.copy(alpha = 0.35f).compositeOver(bg),
            near = deepDark.copy(alpha = 0.55f),
        )
    }
}

/**
 * Color tokens for one ishell theme, matching the table in docs/design.md §2
 * (the other themes' sources are credited there too). Every color the app
 * draws comes from here: a composable never spells a hex value itself.
 *
 * `panel` already carries the 80% opacity from the spec baked into its alpha
 * (mode `C`'s `panes` key replaces it via [withPaneOpacity]);
 * `panelOpaque` is the same hue at full alpha, used where the spec's own
 * contrast table (§8) explicitly computes against the solid `#0f1419` value
 * rather than the translucent one (e.g. [ContrastTest]).
 */
data class IshellTokens(
    val bg: Color,
    val panel: Color,
    val panelOpaque: Color,
    val border: Color,
    val surface: Color,
    val fg: Color,
    val dim: Color,
    val faint: Color,
    val accent: Color,
    val accent2: Color,
    val deep: Color,
    val deepDark: Color,
    val selection: Color,
    val selectionText: Color,
    val warn: Color,
    val ok: Color,
    val err: Color,
    /** The `mountains` wallpaper's layers, for a theme whose `deepDark` doesn't suit them. */
    val mountains: MountainTones = MountainTones.of(bg, deepDark),
) {
    /** Same theme with the panes' background at [percent] opacity (`panes`, 60–100). */
    fun withPaneOpacity(percent: Int): IshellTokens = copy(panel = panelOpaque.copy(alpha = percent / 100f))

    /** The bars' background (tab bar, modeline, echo): solid, `panel` at 92% over `bg`, so help text reads on any wallpaper. */
    val bar: Color get() = panelOpaque.copy(alpha = 0.92f).compositeOver(bg)

    /** The modeline's `user` segment: `deepDark`. */
    val userSegment: Color get() = darkenedFor(deepDark, fg)

    /** The modeline's playlist segment: `surface`. */
    val playlistSegment: Color get() = darkenedFor(surface, ok)

    /** The two tones the modeline's navigation alternates: `deepDark` at 22% over `panel`, and `surface`. */
    val navSegments: List<Color>
        get() = listOf(darkenedFor(deepDark.copy(alpha = 0.22f).compositeOver(panelOpaque), fg), darkenedFor(surface, fg))

    /** [fill], mixed with just enough `bg` for [text] to read on it at WCAG AA (4.5:1); most themes need none. */
    private fun darkenedFor(fill: Color, text: Color): Color =
        (0..10).map { step -> fill.copy(alpha = 1f - step / 10f).compositeOver(bg) }
            .first { it == bg || contrast(text, it) >= 4.5f }

    companion object {
        private fun contrast(a: Color, b: Color): Float {
            val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
            return (light + 0.05f) / (dark + 0.05f)
        }

        /** The default theme (ADR 0005). Every other theme defines the same token set. */
        val Ishell = IshellTokens(
            bg = Color(0xFF0A0F14),
            panelOpaque = Color(0xFF0F1419),
            panel = Color(0xFF0F1419).copy(alpha = 0.8f),
            border = Color(0xFF26323C),
            surface = Color(0xFF1A2229),
            fg = Color(0xFFD6E4EA),
            dim = Color(0xFF8A9BA6),
            faint = Color(0xFF5C6B75),
            accent = Color(0xFF2DD4BF),
            accent2 = Color(0xFF22D3EE),
            deep = Color(0xFF1E8A9A),
            deepDark = Color(0xFF18505A),
            selection = Color(0xFFF5C26B),
            selectionText = Color(0xFF0F1419),
            warn = Color(0xFFFB923C),
            ok = Color(0xFF86EFAC),
            err = Color(0xFFFB7185),
        )

        /**
         * Tokyo Night, "night" style (folke/tokyonight.nvim, Apache-2.0). `faint` is
         * the palette's `dark5`, not `comment` (`#565f89`, 2.9:1 on `bg`).
         */
        val TokyoNight = IshellTokens(
            bg = Color(0xFF16161E), // bg_dark
            panelOpaque = Color(0xFF1A1B26), // bg
            panel = Color(0xFF1A1B26).copy(alpha = 0.8f),
            border = Color(0xFF414868), // terminal_black
            surface = Color(0xFF292E42), // bg_highlight
            fg = Color(0xFFC0CAF5), // fg
            dim = Color(0xFFA9B1D6), // fg_dark
            faint = Color(0xFF737AA2), // dark5
            accent = Color(0xFF7AA2F7), // blue
            accent2 = Color(0xFFBB9AF7), // magenta
            deep = Color(0xFF9ECE6A), // green
            deepDark = Color(0xFF394B70), // blue7
            selection = Color(0xFFE0AF68), // yellow
            selectionText = Color(0xFF16161E),
            warn = Color(0xFFFF9E64), // orange
            ok = Color(0xFF9ECE6A), // green
            err = Color(0xFFF7768E), // red
        )

        /**
         * Gruvbox dark, hard contrast background (morhetz/gruvbox, MIT/X11). `err` is
         * bright_red (`#fb4934`, 4.3:1 on [bar]) lightened until it reads there (same hue).
         */
        val Gruvbox = IshellTokens(
            bg = Color(0xFF1D2021), // dark0_hard
            panelOpaque = Color(0xFF282828), // dark0
            panel = Color(0xFF282828).copy(alpha = 0.8f),
            border = Color(0xFF504945), // dark2
            surface = Color(0xFF3C3836), // dark1
            fg = Color(0xFFEBDBB2), // light1
            dim = Color(0xFFA89984), // light4
            faint = Color(0xFF7C6F64), // dark4
            accent = Color(0xFFFE8019), // bright_orange
            accent2 = Color(0xFFFABD2F), // bright_yellow
            deep = Color(0xFFB8BB26), // bright_green
            deepDark = Color(0xFF79740E), // faded_green
            selection = Color(0xFF8EC07C), // bright_aqua
            selectionText = Color(0xFF1D2021),
            warn = Color(0xFFFABD2F), // bright_yellow
            ok = Color(0xFFB8BB26), // bright_green
            err = Color(0xFFFB513D), // bright_red, lightened
            // The theme's browns: `deepDark` would paint them green.
            mountains = MountainTones(
                far = Color(0xFF3C3836).copy(alpha = 0.5f).compositeOver(Color(0xFF1D2021)), // dark1 over dark0_hard
                middle = Color(0xFF3C3836), // dark1
                near = Color(0xFF504945), // dark2
            ),
        )

        /** Catppuccin Mocha (catppuccin/palette, MIT). */
        val Catppuccin = IshellTokens(
            bg = Color(0xFF181825), // mantle
            panelOpaque = Color(0xFF1E1E2E), // base
            panel = Color(0xFF1E1E2E).copy(alpha = 0.8f),
            border = Color(0xFF45475A), // surface1
            surface = Color(0xFF313244), // surface0
            fg = Color(0xFFCDD6F4), // text
            dim = Color(0xFF9399B2), // overlay2
            faint = Color(0xFF6C7086), // overlay0
            accent = Color(0xFFCBA6F7), // mauve
            accent2 = Color(0xFF89B4FA), // blue
            deep = Color(0xFFA6E3A1), // green
            deepDark = Color(0xFF45475A), // surface1
            selection = Color(0xFFF9E2AF), // yellow
            selectionText = Color(0xFF181825),
            warn = Color(0xFFFAB387), // peach
            ok = Color(0xFFA6E3A1), // green
            err = Color(0xFFF38BA8), // red
        )

        /**
         * Nord (nordtheme/nord, MIT, © Arctic Ice Studio & Sven Greb). Three colors are
         * lightened until they read (same hue): `faint` on `bg` (nord3
         * `#4c566a` is 1.7:1), `err` (nord11 `#bf616a`, 2.5:1) and `warn` (nord12 `#d08770`, 3.6:1) on [bar].
         */
        val Nord = IshellTokens(
            bg = Color(0xFF2E3440), // nord0
            panelOpaque = Color(0xFF3B4252), // nord1
            panel = Color(0xFF3B4252).copy(alpha = 0.8f),
            border = Color(0xFF4C566A), // nord3
            surface = Color(0xFF434C5E), // nord2
            fg = Color(0xFFECEFF4), // nord6
            dim = Color(0xFFD8DEE9), // nord4
            faint = Color(0xFF6F7D98), // nord3, lightened
            accent = Color(0xFF88C0D0), // nord8
            accent2 = Color(0xFF8FBCBB), // nord7
            deep = Color(0xFF5E81AC), // nord10
            deepDark = Color(0xFF4B6080), // between nord3 and nord10
            selection = Color(0xFFEBCB8B), // nord13
            selectionText = Color(0xFF2E3440), // nord0
            warn = Color(0xFFD99F8C), // nord12, lightened
            ok = Color(0xFFA3BE8C), // nord14
            err = Color(0xFFD89DA3), // nord11, lightened
        )

        /** Dracula (dracula/dracula-theme, MIT, © Zeno Rocha / Dracula Theme). `dim` is in between the palette's `comment` and `foreground`. */
        val Dracula = IshellTokens(
            bg = Color(0xFF282A36), // background
            panelOpaque = Color(0xFF21222C),
            panel = Color(0xFF21222C).copy(alpha = 0.8f),
            border = Color(0xFF44475A), // current line
            surface = Color(0xFF343746),
            fg = Color(0xFFF8F8F2), // foreground
            dim = Color(0xFFA4AAC6),
            faint = Color(0xFF6272A4), // comment
            accent = Color(0xFFBD93F9), // purple
            accent2 = Color(0xFF8BE9FD), // cyan
            deep = Color(0xFF6272A4), // comment
            deepDark = Color(0xFF44475A), // current line
            selection = Color(0xFFF1FA8C), // yellow
            selectionText = Color(0xFF282A36), // background
            warn = Color(0xFFFFB86C), // orange
            ok = Color(0xFF50FA7B), // green
            err = Color(0xFFFF5555), // red
        )

        /**
         * Green phosphor, inspired by iruzo/matrix-nvim (MIT, © iruzo): `accent`, `deep` and
         * `deepDark` are its own greens, the rest is ishell's. `warn` and `err` stay orange
         * and red, so they never read as one more green.
         */
        val Matrix = IshellTokens(
            bg = Color(0xFF020702),
            panelOpaque = Color(0xFF061206),
            panel = Color(0xFF061206).copy(alpha = 0.8f),
            border = Color(0xFF0F2A12),
            surface = Color(0xFF0A1D0C),
            fg = Color(0xFFB6F5C0),
            dim = Color(0xFF5FBF6F),
            faint = Color(0xFF2F6B38),
            accent = Color(0xFF00FF41), // matrix-nvim
            accent2 = Color(0xFF22B14C),
            deep = Color(0xFF008F11), // matrix-nvim
            deepDark = Color(0xFF003B00), // matrix-nvim
            selection = Color(0xFFB6F5C0),
            selectionText = Color(0xFF020702),
            warn = Color(0xFFFF9F1C),
            ok = Color(0xFF00FF41), // matrix-nvim
            err = Color(0xFFFF3B3B),
        )

        /**
         * Discovery, the `veridis-quo` palette of 2gab-themes (2gab, GPL-3.0-or-later).
         * Two colors are lightened until they read (same hue): `faint` on `bg`
         * (`#675848`, 2.8:1) and `err` on [bar] (`#C4405A`, 3.6:1). `deep` and `deepDark` are
         * darker steps of `accent`.
         */
        val Discovery = IshellTokens(
            bg = Color(0xFF0F0C11),
            panelOpaque = Color(0xFF1C1620),
            panel = Color(0xFF1C1620).copy(alpha = 0.8f),
            border = Color(0xFF2C2534),
            surface = Color(0xFF17121B),
            fg = Color(0xFFD9CBBB),
            dim = Color(0xFFA3907C),
            faint = Color(0xFF6B5C4B), // lightened
            accent = Color(0xFFC99A2E),
            accent2 = Color(0xFF8CA3C7),
            deep = Color(0xFF8A6B24),
            deepDark = Color(0xFF4A3A1A),
            selection = Color(0xFF3D3454),
            selectionText = Color(0xFFD9CBBB),
            warn = Color(0xFFE2591A),
            ok = Color(0xFF9FBE84),
            err = Color(0xFFCC5B70), // lightened
        )

        /** The tokens of [theme] (mode `C`'s `theme`), at the spec's default 80% pane opacity. */
        fun forTheme(theme: IshellConfig.Theme): IshellTokens = when (theme) {
            IshellConfig.Theme.Ishell -> Ishell
            IshellConfig.Theme.TokyoNight -> TokyoNight
            IshellConfig.Theme.Gruvbox -> Gruvbox
            IshellConfig.Theme.Catppuccin -> Catppuccin
            IshellConfig.Theme.Nord -> Nord
            IshellConfig.Theme.Dracula -> Dracula
            IshellConfig.Theme.Matrix -> Matrix
            IshellConfig.Theme.Discovery -> Discovery
        }
    }
}

/**
 * Text size and row density (docs/design.md §8), from mode `C`'s `font` and
 * `density` keys. Every text size in the app is [textSp] of an offset from
 * the 13sp the layouts were designed at, scaled proportionally — `font =
 * 17` makes a 12sp caption ~15.7sp, not 16sp.
 *
 * `compact` shortens list rows to 36dp and halves the gaps between panes
 * ([space]); touch targets that aren't list rows (buttons, Stepper sides,
 * the tab bar's numbers) keep their own >=44dp minimum regardless, see
 * [MIN_TOUCH_DP].
 */
data class IshellDensity(val compact: Boolean = false, val fontSp: Int = DESIGN_FONT_SP) {

    /** List-row minimum height: 44dp `comfortable`, 36dp `compact`. */
    val minLineHeightDp: Int get() = if (compact) 36 else 44

    /** The size of text designed at `13 + delta` sp, scaled to the user's `font`. */
    fun textSp(delta: Int = 0): TextUnit = (fontSp * (DESIGN_FONT_SP + delta) / DESIGN_FONT_SP.toFloat()).sp

    /** A gap between/inside panes: as designed in `comfortable`, half of it in `compact`. */
    fun space(comfortable: Dp): Dp = if (compact) comfortable * 0.5f else comfortable

    companion object {
        /** The text size every layout was drawn at — `font`'s default. */
        const val DESIGN_FONT_SP = 13

        /** Floor for every touch target that isn't a list row, in both densities. */
        const val MIN_TOUCH_DP = 44

        val Comfortable = IshellDensity()
        val Compact = IshellDensity(compact = true)
    }
}
