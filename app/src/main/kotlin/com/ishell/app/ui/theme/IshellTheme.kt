// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.ishell.app.R
import com.ishell.app.config.IshellConfig

private val LocalIshellTokens = staticCompositionLocalOf { IshellTokens.Ishell }
private val LocalIshellDensity = staticCompositionLocalOf { IshellDensity.Comfortable }
private val LocalCoverStyle = staticCompositionLocalOf { IshellConfig.Cover.Pixel }

/** JetBrains Mono (OFL), packaged in res/font — see assets/licenses/jetbrains-mono/. */
val IshellFontFamily = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

/**
 * Access point for the current theme tokens/density, read via
 * [androidx.compose.runtime.CompositionLocal]s set up by [IshellTheme]. Named
 * (and shaped) after `MaterialTheme`, but this app never depends on
 * `androidx.compose.material3` (docs/design.md §1) — everything here is
 * `compose-foundation` plus this one object.
 */
object IshellTheme {
    val tokens: IshellTokens
        @Composable get() = LocalIshellTokens.current

    val density: IshellDensity
        @Composable get() = LocalIshellDensity.current

    /** `cover` (mode `C`): how every [com.ishell.app.ui.components.TrackCover] draws real artwork. */
    val cover: IshellConfig.Cover
        @Composable get() = LocalCoverStyle.current
}

/**
 * [IshellTheme] driven by mode `C`'s settings: `theme`, `panes` opacity,
 * `density`, `font` and `cover`. [themePreview] overrides `theme` while the
 * theme picker previews another one (nothing is saved until it's confirmed).
 * Swapping the tokens recomposes everything below, live — the Activity is
 * never recreated.
 */
@Composable
fun IshellTheme(config: IshellConfig, themePreview: IshellConfig.Theme? = null, content: @Composable () -> Unit) {
    IshellTheme(
        tokens = IshellTokens.forTheme(themePreview ?: config.theme).withPaneOpacity(config.panesPercent),
        density = IshellDensity(compact = config.density == IshellConfig.Density.Compact, fontSp = config.fontSp),
        cover = config.cover,
        content = content,
    )
}

@Composable
fun IshellTheme(
    tokens: IshellTokens = IshellTokens.Ishell,
    density: IshellDensity = IshellDensity.Comfortable,
    cover: IshellConfig.Cover = IshellConfig.Cover.Pixel,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalIshellTokens provides tokens,
        LocalIshellDensity provides density,
        LocalCoverStyle provides cover,
        content = content,
    )
}
