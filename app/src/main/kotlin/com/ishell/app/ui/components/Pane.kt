// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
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
    /** [cornerContent] is only informative: it gets the room the whole label leaves, and has to fit there ([FirstThatFits]). */
    cornerYields: Boolean = false,
    /** The focused pane's 2dp `accent` border (as mode C's list, or `08-stats.png`'s heatmap) instead of the 1px `border`. */
    accentBorder: Boolean = false,
    /** Makes the label itself a button (mode 8's `top artists` → `top albums`); [labelClickDescription] is what TalkBack reads. */
    onLabelClick: (() -> Unit)? = null,
    labelClickDescription: String = label,
    /** What's drawn as the label: lowercase [label], unless it carries a name with a case of its own (mode 7's `track · <título>`). */
    labelText: AnnotatedString = AnnotatedString(label.lowercase()),
    /** Mode 7's and 8's labels: `faint` and 10sp, quieter than the other modes' `dim` 11sp. */
    quietLabel: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density

    Box(
        modifier = modifier
            .semantics { this.contentDescription = contentDescription }
            .background(tokens.panel)
            .border(if (accentBorder) 2.dp else 1.dp, if (accentBorder) tokens.accent else tokens.border),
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

        // The label line and the corner actions have no background of their own: any solid
        // patch (it used to be `panelOpaque`) shows up as a lighter/darker box over the
        // translucent `panel` (`panes` < 100%) and over the wallpaper. Nothing needs hiding
        // there anyway -- the label sits inside the border, and the content starts below it.
        // A clickable label's touch area stays on the label line (it never reaches into the
        // content's first row, which has taps of its own).
        val labelClick = onLabelClick?.let { onClick ->
            Modifier
                .clickable(onClick = onClick)
                .semantics(mergeDescendants = true) {
                    this.contentDescription = labelClickDescription
                    role = androidx.compose.ui.semantics.Role.Button
                }
                .padding(end = 12.dp)
        } ?: Modifier
        PaneTopLine(
            yields = cornerYields,
            modifier = Modifier.matchParentSize(),
            inset = 6.dp,
            gap = 8.dp,
            label = {
                BasicText(
                    text = labelText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = labelClick.padding(horizontal = 4.dp),
                    style = TextStyle(
                        color = if (quietLabel) tokens.faint else tokens.dim,
                        fontFamily = IshellFontFamily,
                        fontSize = density.textSp(if (quietLabel) -3 else -2),
                    ),
                )
            },
            corner = {
                if (cornerContent != null || onOpenMode != null || onZoom != null) {
                    val glyphTop = ((paneLabelLineHeight() - CORNER_GLYPH_SIZE) / 2).coerceAtLeast(0.dp)
                    Row(verticalAlignment = Alignment.Top) {
                        cornerContent?.invoke()
                        onOpenMode?.let {
                            PaneCornerAction(glyph = PaneActionGlyph.OpenMode, contentDescription = openModeDescription, glyphTop = glyphTop, onClick = it)
                        }
                        onZoom?.let {
                            PaneCornerAction(glyph = PaneActionGlyph.Zoom, contentDescription = zoomDescription, glyphTop = glyphTop, onClick = it)
                        }
                    }
                }
            },
        )
    }
}

/** Height of a [Pane]'s label line (follows `font`, mode C). */
@Composable
private fun paneLabelLineHeight(): Dp =
    with(LocalDensity.current) { IshellTheme.density.textSp(-2).toDp() } * 1.35f

/** Space above a [Pane]'s content: the label's own line plus a gap. */
@Composable
private fun paneTopPadding(): Dp = paneLabelLineHeight() + IshellTheme.density.space(6.dp)

/** Visible size of the `↗`/`⤢` glyphs. */
private val CORNER_GLYPH_SIZE = 12.dp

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
    glyphTop: Dp,
    onClick: () -> Unit,
) {
    val tokens = IshellTheme.tokens
    // The 48dp touch target reaches down into the content area, but the glyph itself sits
    // on the label line, so content drawn up there (e.g. tall `cava` bars) never runs under it.
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) {
                this.contentDescription = contentDescription
                role = androidx.compose.ui.semantics.Role.Button
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        PaneActionGlyphIcon(glyph = glyph, color = tokens.dim, modifier = Modifier.padding(top = glyphTop).size(CORNER_GLYPH_SIZE))
    }
}
