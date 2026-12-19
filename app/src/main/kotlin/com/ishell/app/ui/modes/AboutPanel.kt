// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.modes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.ishell.app.ui.ascii.AsciiLogoSize
import com.ishell.app.ui.ascii.AsciiLogoText
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellTheme

/** What `[sobre]` says, `neofetch`-style. [tracks] and [plays] are null until they're known. */
data class AboutInfo(
    val version: String,
    val core: String,
    val androidRelease: String,
    val theme: String,
    val tracks: Int?,
    val plays: Int?,
) {
    /** Key and value of each row, in order. */
    val rows: List<Pair<String, String>>
        get() = listOf(
            "version" to version,
            "core" to core,
            "os" to "Android $androidRelease",
            "theme" to theme,
            "font" to FONT,
            "library" to (tracks?.let { if (it == 1) "1 track" else "$it tracks" } ?: UNKNOWN),
            "plays" to (plays?.toString() ?: UNKNOWN),
            "license" to LICENSE,
        )

    companion object {
        const val TITLE = "ishell@android"
        const val FONT = "JetBrains Mono"
        const val LICENSE = "GPL-3.0+"
        const val REPOSITORY = "github.com/2gab/ishell-android"
        private const val UNKNOWN = "—"
    }
}

/** The widest key (`version`, `library`, `license`) and the gap after it, in characters. */
private const val KEY_CHARS = 9

/** The logo as wide as on the board, at most; with less than the minimum beside the text it goes above it. */
private val LOGO_MAX_WIDTH = 170.dp
private val LOGO_MIN_WIDTH = 96.dp
private val LOGO_GAP = 10.dp

/**
 * Mode `C`'s `[sobre]` (docs/design.md §6.9, `c5-config-about.png`): the
 * 40-column ASCII logo, [info]'s rows beside it, the theme's colors under
 * them, then the repository and `:sponsor` (text only: the command doesn't
 * exist yet).
 */
@Composable
fun AboutPanel(info: AboutInfo, modifier: Modifier = Modifier) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density
    val rows = info.rows
    val textStyle = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp())
    val char = with(LocalDensity.current) { density.textSp().toDp() } * 0.6f
    // A character to spare, for rounding.
    val textWidth = char * (KEY_CHARS + rows.maxOf { it.second.length } + 1)

    val facts: @Composable () -> Unit = {
        Column(Modifier.width(textWidth)) {
            val bold = SpanStyle(color = tokens.accent, fontWeight = FontWeight.Bold)
            BasicText(
                buildAnnotatedString {
                    withStyle(bold) { append(AboutInfo.TITLE.substringBefore('@')) }
                    withStyle(SpanStyle(color = tokens.faint)) { append("@") }
                    withStyle(bold) { append(AboutInfo.TITLE.substringAfter('@')) }
                },
                style = textStyle,
            )
            Box(Modifier.padding(vertical = density.space(4.dp)).width(char * AboutInfo.TITLE.length).height(1.dp).background(tokens.faint))
            rows.forEach { (key, value) ->
                BasicText(
                    buildAnnotatedString {
                        withStyle(bold) { append(key.padEnd(KEY_CHARS)) }
                        append(value)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = textStyle,
                )
            }
            Row(Modifier.padding(top = density.space(8.dp))) {
                listOf(tokens.err, tokens.ok, tokens.warn, tokens.accent2, tokens.accent, tokens.dim, tokens.fg).forEach {
                    Box(Modifier.size(14.dp).background(it))
                }
            }
        }
    }

    Column(
        modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                contentDescription = "sobre o ishell: " + rows.joinToString { (key, value) -> "$key $value" } + ", ${AboutInfo.REPOSITORY}"
            },
    ) {
        BoxWithConstraints {
            val available = maxWidth
            val beside = min(available - textWidth - LOGO_GAP, LOGO_MAX_WIDTH)
            if (beside >= LOGO_MIN_WIDTH) {
                Row(horizontalArrangement = Arrangement.spacedBy(LOGO_GAP), verticalAlignment = Alignment.CenterVertically) {
                    AsciiLogoText(AsciiLogoSize.Large, beside)
                    facts()
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(density.space(LOGO_GAP))) {
                    AsciiLogoText(AsciiLogoSize.Large, min(available, LOGO_MAX_WIDTH))
                    facts()
                }
            }
        }
        val footer = textStyle.copy(color = tokens.faint, fontSize = density.textSp(-1))
        BasicText(AboutInfo.REPOSITORY, Modifier.padding(top = density.space(14.dp)), style = footer)
        BasicText(
            buildAnnotatedString {
                withStyle(SpanStyle(color = tokens.dim)) { append(":sponsor") }
                append(" · apoiar o projeto")
            },
            Modifier.padding(top = 2.dp),
            style = footer,
        )
    }
}
