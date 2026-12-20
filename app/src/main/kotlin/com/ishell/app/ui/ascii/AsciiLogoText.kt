// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.ascii

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.app.ui.theme.IshellTokens

/** JetBrains Mono's advance, in em. */
private const val CHAR_WIDTH_EM = 0.6f

/** How much taller than wide a character cell is in `tools/ascii-logo/convert.py`, which keeps the logo's proportions. */
private const val CELL_ASPECT = 2.05f

/** The spiral in `accent`, the waves in `accent2`, each one fainter than the one before. */
fun IshellTokens.asciiColor(tone: AsciiTone): Color = when (tone) {
    AsciiTone.Spiral -> accent
    AsciiTone.Wave1 -> accent2
    AsciiTone.Wave2 -> accent2.copy(alpha = 0.8f)
    AsciiTone.Wave3 -> accent2.copy(alpha = 0.6f)
}

/** [logo] in the current theme's colors. */
fun AsciiLogo.colored(tokens: IshellTokens): AnnotatedString = buildAnnotatedString {
    lines.forEachIndexed { index, line ->
        if (index > 0) append('\n')
        line.forEach { run ->
            if (run.tone == null) append(run.text) else withStyle(SpanStyle(color = tokens.asciiColor(run.tone))) { append(run.text) }
        }
    }
}

/**
 * The ASCII logo exactly [width] wide, in the current theme's colors. It
 * scales with [width] alone — it's a drawing, so neither mode C's `font` nor
 * the system's font scale resizes it. Decorative: no TalkBack text of its own.
 */
@Composable
fun AsciiLogoText(size: AsciiLogoSize, width: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val tokens = IshellTheme.tokens
    val logo = remember(size) { size.load(context) }
    val text = remember(logo, tokens) { logo.colored(tokens) }
    val cell = width / logo.columns
    val style = with(LocalDensity.current) {
        TextStyle(
            fontFamily = IshellFontFamily,
            fontSize = (cell / CHAR_WIDTH_EM).toSp(),
            lineHeight = (cell * CELL_ASPECT).toSp(),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            // Unrounded advances: at this size, a pixel per character would add up to a different width.
            textMotion = TextMotion.Animated,
            // `..`, `;;`, `::` are ligatures in JetBrains Mono.
            fontFeatureSettings = "\"liga\" 0, \"calt\" 0",
        )
    }
    BasicText(
        text = text,
        softWrap = false,
        style = style,
        modifier = modifier
            .size(width, cell * CELL_ASPECT * logo.lines.size)
            // Line heights round to whole pixels: measured in exactly this height, the last line could be dropped.
            .wrapContentHeight(Alignment.Top, unbounded = true)
            .clearAndSetSemantics {},
    )
}
