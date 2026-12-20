// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.ishell.app.ui.theme.IshellTheme

/**
 * The powerline-style line above the echo (docs/design.md §3.1):
 * `[user] ▶ [MODE] ▶ [⎇ playlist*] ▶ [temporaries] … ◀ [context]`. Segments
 * with nothing to say aren't drawn; with too little room, the playlist's
 * name gets shorter and then whole segments go ([ModelineState.fitting]).
 */
@Composable
fun Modeline(
    state: ModelineState,
    /** A tap on the mode's chip: the line becomes [ModeNavBar]. */
    onOpenNav: () -> Unit,
    onOpenUser: () -> Unit,
    /** A tap on `⎇ detached*`. */
    onSaveDetached: () -> Unit,
    onOpenMessages: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = IshellTheme.tokens
    val textSize = IshellTheme.density.textSp(-1)
    val icon = with(LocalDensity.current) { textSize.toDp() } * 1.1f
    val char = charsWidth(1, sizeDelta = -1)
    Column(modifier.background(tokens.bar)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(tokens.border))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            Segments(state.fitting(maxWidth.value, char.value, icon.value), textSize, icon, onOpenNav, onOpenUser, onSaveDetached, onOpenMessages)
        }
    }
}

@Composable
private fun Segments(
    state: ModelineState,
    textSize: TextUnit,
    icon: Dp,
    onOpenNav: () -> Unit,
    onOpenUser: () -> Unit,
    onSaveDetached: () -> Unit,
    onOpenMessages: () -> Unit,
) {
    val tokens = IshellTheme.tokens
    val chipColor = if (state.chip.kind == ModelineState.Chip.Kind.Locked) tokens.warn else tokens.accent
    val playlistColor = tokens.playlistSegment

    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = BAR_MIN_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
            state.user?.let { user ->
                Segment(
                    tokens.userSegment,
                    Modifier.clickable(onClick = onOpenUser).clearAndSetSemantics {
                        contentDescription = "perfil $user, toque para abrir"
                        role = Role.Button
                        onClick { onOpenUser(); true }
                    },
                ) {
                    BasicText(user, maxLines = 1, softWrap = false, style = barText(tokens.fg, textSize))
                }
                Arrow(tokens.userSegment, over = chipColor)
            }
            Segment(
                chipColor,
                Modifier.clickable(onClick = onOpenNav).clearAndSetSemantics {
                    contentDescription = chipDescription(state.chip)
                    role = Role.Button
                    onClick(label = "trocar de modo") { onOpenNav(); true }
                },
            ) {
                BasicText(state.chip.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, style = barText(tokens.bg, textSize).copy(fontWeight = FontWeight.Bold))
            }
            Arrow(chipColor, over = if (state.playlist != null) playlistColor else tokens.bar)
            state.playlist?.let { playlist ->
                Segment(
                    playlistColor,
                    Modifier.weight(1f, fill = false).playlist(playlist, onSaveDetached),
                ) {
                    BarGlyphIcon(BarGlyph.Branch, tokens.faint, Modifier.padding(end = 5.dp).size(icon))
                    BasicText(
                        playlist.name,
                        Modifier.weight(1f, fill = false),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        style = barText(tokens.ok, textSize).copy(fontStyle = FontStyle.Italic),
                    )
                    if (playlist.dirty) BasicText("*", style = barText(tokens.warn, textSize))
                }
                Arrow(playlistColor, over = tokens.bar)
            }
            state.transients.forEach { transient ->
                Row(Modifier.fillMaxHeight().transient(transient, onOpenMessages).padding(horizontal = ModelineState.TRANSIENT_PADDING_DP.dp), verticalAlignment = Alignment.CenterVertically) {
                    when (transient) {
                        is ModelineState.Transient.Scan -> {
                            BarGlyphIcon(BarGlyph.Scan, tokens.warn, Modifier.padding(end = 4.dp).size(icon))
                            val percent = transient.percent?.let { " $it%" }.orEmpty()
                            BasicText("scan$percent", maxLines = 1, softWrap = false, style = barText(tokens.warn, textSize))
                        }
                        is ModelineState.Transient.Unreadable ->
                            BasicText("⚠ ${transient.count}", maxLines = 1, softWrap = false, style = barText(tokens.warn, textSize))
                        is ModelineState.Transient.Playback ->
                            BarGlyphIcon(if (transient.playing) BarGlyph.Play else BarGlyph.Pause, tokens.dim, Modifier.size(icon))
                    }
                }
            }
        }
        state.context?.let { context ->
            Arrow(tokens.surface, over = tokens.bar, pointsRight = false)
            Segment(tokens.surface, Modifier.clearAndSetSemantics { contentDescription = context }) {
                BasicText(context, maxLines = 1, softWrap = false, style = barText(tokens.fg, textSize))
            }
        }
    }
}

private fun Modifier.playlist(playlist: ModelineState.Playlist, onSaveDetached: () -> Unit): Modifier = if (playlist.detached) {
    clickable(onClick = onSaveDetached).clearAndSetSemantics {
        contentDescription = "fila sem playlist, com mudanças não salvas, toque para salvar"
        role = Role.Button
        onClick { onSaveDetached(); true }
    }
} else {
    clearAndSetSemantics { contentDescription = "playlist ${playlist.name}" + if (playlist.dirty) ", com mudanças não commitadas" else "" }
}

private fun Modifier.transient(transient: ModelineState.Transient, onOpenMessages: () -> Unit): Modifier = when (transient) {
    is ModelineState.Transient.Scan -> clearAndSetSemantics {
        contentDescription = "escaneando a biblioteca" + transient.percent?.let { ", $it por cento" }.orEmpty()
    }
    is ModelineState.Transient.Unreadable -> clickable(onClick = onOpenMessages).clearAndSetSemantics {
        contentDescription = "${transient.count} arquivos não lidos, toque para ver"
        role = Role.Button
        onClick { onOpenMessages(); true }
    }
    is ModelineState.Transient.Playback -> clearAndSetSemantics { contentDescription = if (transient.playing) "tocando" else "pausado" }
}

private fun chipDescription(chip: ModelineState.Chip): String = when (chip.kind) {
    ModelineState.Chip.Kind.Locked -> "tela travada"
    ModelineState.Chip.Kind.Command -> "digitando um comando"
    ModelineState.Chip.Kind.Mode -> "modo ${chip.label.lowercase()}"
}

@Composable
internal fun Segment(
    color: Color,
    modifier: Modifier = Modifier,
    sidePadding: Dp = ModelineState.SEGMENT_PADDING_DP.dp,
    content: @Composable RowScope.() -> Unit,
) = Row(
    modifier = modifier.fillMaxHeight().background(color).padding(horizontal = sidePadding, vertical = 4.dp),
    horizontalArrangement = Arrangement.Start,
    verticalAlignment = Alignment.CenterVertically,
    content = content,
)

/** The powerline separator: a triangle of the segment it ends ([color]) on the next one's background ([over]). */
@Composable
internal fun Arrow(color: Color, over: Color, pointsRight: Boolean = true) {
    Canvas(Modifier.width(ModelineState.ARROW_DP.dp).fillMaxHeight().background(over)) {
        val base = if (pointsRight) 0f else size.width
        val path = Path().apply {
            moveTo(base, 0f)
            lineTo(size.width - base, size.height / 2f)
            lineTo(base, size.height)
            close()
        }
        drawPath(path, color)
    }
}
