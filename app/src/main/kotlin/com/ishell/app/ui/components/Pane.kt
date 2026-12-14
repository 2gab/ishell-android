// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme

/**
 * A bordered panel, i3/sway-style (docs/design.md §5): 1px [border][com.ishell.app.ui.theme.IshellTokens.border],
 * a lowercase [label] sitting on the top-left edge of that border, and up to
 * two corner actions — `↗` to open the mode this pane summarizes, `⤢` to
 * zoom the pane to full screen. Each pane has at most one of its own
 * destination (hence two separate optional callbacks, not a list).
 */
@Composable
fun Pane(
    label: String,
    modifier: Modifier = Modifier,
    contentDescription: String = label,
    onOpenMode: (() -> Unit)? = null,
    onZoom: (() -> Unit)? = null,
    openModeDescription: String = "abrir modo",
    zoomDescription: String = "zoom no painel $label",
    /** Extra content on the label's own line, e.g. `[3] playlists`'s `[+ nova]` button (docs/design.md §6.3 review item 6) — placed before the open/zoom glyphs, never on its own row. */
    cornerContent: (@Composable () -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density

    Box(
        modifier = modifier
            .semantics { this.contentDescription = contentDescription }
            .background(tokens.panel)
            .border(1.dp, tokens.border),
    ) {
        // Content lives in its own padded inner box so it never fights the
        // label for vertical space: the label is positioned independently,
        // breaking the top border visually from just inside this box's own
        // bounds. It deliberately does NOT poke *above* y=0 (a negative offset
        // used to, to literally straddle the border): a parent that clips to
        // its own bounds -- e.g. Modifier.verticalScroll's viewport, which this
        // Pane can land inside as its first child -- would clip anything
        // poking past this Box's top edge regardless of how much padding sits
        // further out, since that padding only affects *where* this Box is
        // placed, not the scroll viewport's own clip region (visual review
        // item 4 caught this concretely: "track"'s label clipped by the status
        // bar in PlayerMode's landscape layout).
        // Top clearance follows the label's own size (`font`, mode C) so a 17sp label still
        // never overlaps the content; `compact` trims the slack around it and the bottom gap.
        Box(
            modifier = Modifier.padding(
                top = paneTopPadding(),
                start = 8.dp,
                end = 8.dp,
                bottom = density.space(8.dp),
            ),
        ) {
            content()
        }

        BasicText(
            text = label.lowercase(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .absoluteOffset(x = 6.dp, y = 1.dp)
                .background(tokens.panelOpaque)
                .padding(horizontal = 4.dp),
            style = TextStyle(
                color = tokens.dim,
                fontFamily = IshellFontFamily,
                fontSize = density.textSp(-2),
            ),
        )

        if (cornerContent != null || onOpenMode != null || onZoom != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .absoluteOffset(y = 1.dp)
                    .background(tokens.panelOpaque),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                cornerContent?.invoke()
                onOpenMode?.let {
                    PaneCornerAction(glyph = PaneActionGlyph.OpenMode, contentDescription = openModeDescription, onClick = it)
                }
                onZoom?.let {
                    PaneCornerAction(glyph = PaneActionGlyph.Zoom, contentDescription = zoomDescription, onClick = it)
                }
            }
        }
    }
}

/** Space above a [Pane]'s content: the label's own line plus a gap. */
@Composable
private fun paneTopPadding(): Dp {
    val density = IshellTheme.density
    val labelHeight = with(LocalDensity.current) { density.textSp(-2).toDp() } * 1.35f
    return labelHeight + density.space(6.dp)
}

/** How much taller a [Pane] is than its content (label line, gaps, border), for panes sized to exactly one row of content. */
@Composable
fun paneVerticalChrome(): Dp = paneTopPadding() + IshellTheme.density.space(8.dp)

/**
 * One pane corner action. Visually small (matches the mockups' dense glyph
 * row) but the *tappable* area is clamped to the 48dp touch target floor
 * (docs/design.md §8) regardless of density — the touch area extrapolates
 * past the visible glyph rather than shrinking with it. The glyph itself is
 * drawn on a [Canvas] (see [PaneActionGlyphIcon]), not as text — `↗`/`⤢`
 * aren't guaranteed to exist in JetBrains Mono, and a missing glyph falls
 * back to a color emoji font that ignores the surrounding text color.
 */
@Composable
private fun PaneCornerAction(
    glyph: PaneActionGlyph,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val tokens = IshellTheme.tokens
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .wrapContentSize(Alignment.Center)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) {
                this.contentDescription = contentDescription
                role = androidx.compose.ui.semantics.Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        PaneActionGlyphIcon(glyph = glyph, color = tokens.dim, modifier = Modifier.size(12.dp))
    }
}
