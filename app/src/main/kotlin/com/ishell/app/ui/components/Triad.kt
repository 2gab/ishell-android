// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.components

import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.ishell.app.command.CommandRouter
import com.ishell.app.command.Echo
import com.ishell.app.ui.theme.IshellFontFamily
import com.ishell.app.ui.theme.IshellDensity
import com.ishell.app.ui.theme.IshellTheme
import com.ishell.app.ui.theme.IshellTokens
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.takeWhile

/** Default resting eco before anything has happened yet (docs/design.md §6.1, matches 01-ishell.png). */
val DEFAULT_ECHO = Echo(
    commandText = ": tap a pane to zoom · swipe ↑ for commands",
    announcement = "toque num painel para dar zoom, deslize para cima para abrir os comandos",
)

/** Ephemeral UI state of the echo line: the resting eco, and whether the command line is in edit mode. */
class TriadState(initialEcho: Echo = DEFAULT_ECHO) {
    var echo by mutableStateOf(initialEcho)
        private set
    var isEditing by mutableStateOf(false)
        private set
    var inputText by mutableStateOf("")

    /**
     * Shows [newEcho] as the answer to something the user just did (a tap, a
     * picker, a typed command). An open `:` line closes, like leaving vim's
     * command line by doing something else: otherwise the eco would sit
     * hidden behind it and the line would read just `:` (e.g. confirming the
     * theme picker while the line was open).
     */
    fun applyEcho(newEcho: Echo) {
        echo = newEcho
        isEditing = false
    }

    /**
     * Shows [newEcho] from background work (scan, playback, playlist
     * flows) without closing a `:` line the user may be typing in; it shows
     * up once the line closes.
     */
    fun postEcho(newEcho: Echo) {
        echo = newEcho
    }

    /**
     * Posts the first of [echoes] and keeps it up to date with the next ones
     * for as long as it's the one showing: once any other echo takes its
     * place, this returns and never brings it back.
     */
    suspend fun followEcho(echoes: Flow<Echo>) {
        var shown: Echo? = null
        echoes.takeWhile { next ->
            val stillShowing = shown == null || echo == shown
            if (stillShowing) {
                postEcho(next)
                shown = next
            }
            stillShowing
        }.collect()
    }

    /** Opens the `:` line, with [text] already typed in it. */
    fun beginEditing(text: String = "") {
        inputText = text
        isEditing = true
    }

    /** A key no field took: `:` opens the line, and what's typed before the field has the focus isn't lost. */
    fun type(char: Char) {
        if (isEditing) inputText += char else if (char == ':') beginEditing()
    }

    fun cancelEditing() {
        isEditing = false
    }

    /** Dispatches [inputText] through [router], applies the resulting echo, and closes the input. */
    fun submit(router: CommandRouter) {
        val text = inputText
        isEditing = false
        if (text.isNotBlank()) {
            applyEcho(router.dispatch(text))
        }
    }

    companion object {
        /** The echo only: what was being typed isn't kept. */
        val Saver: Saver<TriadState, Any> = listSaver(
            save = { state -> with(state.echo) { listOf(commandText, announcement, isError, isWarn, isOk, gesture) } },
            restore = { (text, announcement, isError, isWarn, isOk, gesture) ->
                TriadState(Echo(text as String, announcement as String, isError as Boolean, isWarn as Boolean, isOk as Boolean, gesture as String?))
            },
        )

        private operator fun <T> List<T>.component6(): T = get(5)
    }
}

/** Survives a rotation, so what the last command answered stays on screen. */
@Composable
fun rememberTriadState(): TriadState = rememberSaveable(saver = TriadState.Saver) { TriadState() }

/** The echo as it's drawn: one color, or, for a [Echo.gesture], the board's `: next ← swipe na capa` with the command alone in `ok`. */
internal fun echoText(echo: Echo, tokens: IshellTokens): AnnotatedString = buildAnnotatedString {
    val gesture = echo.gesture
    if (gesture == null) {
        append(echo.commandText)
    } else {
        append(": ")
        withStyle(SpanStyle(color = tokens.ok)) { append(echo.commandText.removePrefix(": ")) }
        append(" $gesture")
    }
}

/** Commands are lowercase and exact: the keyboard must not capitalize or correct them. */
private val CommandKeyboardOptions = KeyboardOptions(
    capitalization = KeyboardCapitalization.None,
    autoCorrectEnabled = false,
    imeAction = ImeAction.Done,
)

/**
 * Turns the keyboard's suggestions off for the field in [content]. [KeyboardOptions] has
 * nothing for it, so the flag goes straight into the [EditorInfo]. The field stays plain
 * text, not a password or ASCII-only one: playlist names have accents (`:branch maré-baixa`).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CommandKeyboard(content: @Composable () -> Unit) {
    InterceptPlatformTextInput(
        interceptor = { request, next ->
            next.startInputMethod { info ->
                request.createInputConnection(info).also {
                    info.inputType = info.inputType or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                }
            }
        },
        content = content,
    )
}

/**
 * The last line of the screen (docs/design.md §3): the resting eco, or the
 * `:` input field, like vim's command line.
 */
@Composable
fun EchoLine(triadState: TriadState, router: CommandRouter, modifier: Modifier = Modifier, locked: Boolean = false) {
    val tokens = IshellTheme.tokens
    val density = IshellTheme.density

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(tokens.bar)
            .heightIn(min = IshellDensity.MIN_TOUCH_DP.dp)
            .pointerInput(triadState) {
                detectVerticalDragGestures { change, dragAmount ->
                    if (dragAmount < -8f && !triadState.isEditing) {
                        triadState.beginEditing()
                        change.consume()
                    }
                }
            }
            .clickable(enabled = !triadState.isEditing) { triadState.beginEditing() }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (triadState.isEditing) {
            // Take focus as soon as the line opens: without it, keys typed after the
            // tap went to whatever row still had focus (a space "clicked" it).
            val inputFocus = remember { FocusRequester() }
            LaunchedEffect(inputFocus) { inputFocus.requestFocus() }
            BasicText(":", style = TextStyle(color = tokens.accent, fontFamily = IshellFontFamily, fontSize = density.textSp()))
            var field by remember { mutableStateOf(TextFieldValue()) }
            CommandKeyboard {
                BasicTextField(
                    // Text that didn't come from this field ([TriadState.type]) leaves the cursor at its end.
                    value = field.takeIf { it.text == triadState.inputText }
                        ?: TextFieldValue(triadState.inputText, TextRange(triadState.inputText.length)),
                    onValueChange = { field = it; triadState.inputText = it.text },
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .focusRequester(inputFocus)
                        .semantics { contentDescription = "entrada de comando" },
                    textStyle = TextStyle(color = tokens.fg, fontFamily = IshellFontFamily, fontSize = density.textSp()),
                    singleLine = true,
                    cursorBrush = SolidColor(tokens.accent),
                    keyboardOptions = CommandKeyboardOptions,
                    keyboardActions = KeyboardActions(onDone = { triadState.submit(router) }),
                )
            }
        } else if (locked) {
            val style = TextStyle(color = tokens.warn, fontFamily = IshellFontFamily, fontSize = density.textSp())
            BasicText("-- LOCKED -- segure ", style = style)
            BarGlyphIcon(BarGlyph.Lock, tokens.warn, Modifier.size(textSizeDp(1)))
            BasicText(" 1s", style = style)
        } else {
            val echo = triadState.echo
            BasicText(
                text = echoText(echo, tokens),
                modifier = Modifier
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .clearAndSetSemantics { contentDescription = echo.announcement },
                style = TextStyle(
                    color = when {
                        echo.isError -> tokens.err
                        echo.isWarn -> tokens.warn
                        echo.isOk -> tokens.ok
                        else -> tokens.dim
                    },
                    fontFamily = IshellFontFamily,
                    fontSize = density.textSp(),
                ),
            )
        }
    }
}
