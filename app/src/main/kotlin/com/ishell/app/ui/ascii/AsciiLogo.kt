// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.ui.ascii

import android.content.Context

/** The four tones of the logo, by the marker that switches to each in the art: the spiral, then the three waves. */
enum class AsciiTone { Spiral, Wave1, Wave2, Wave3 }

/** A stretch of one line in one tone; `null` for the blank before a line's first marker. */
data class AsciiRun(val text: String, val tone: AsciiTone?)

/**
 * The logo as text (docs/design.md §9), read from `assets/ascii/`. Markers
 * `{1}`..`{4}` switch the tone of what follows them and take no column of
 * their own; the theme's colors are only chosen when it's drawn.
 */
data class AsciiLogo(val lines: List<List<AsciiRun>>) {

    /** Width of the widest line, in characters. */
    val columns: Int = lines.maxOfOrNull { line -> line.sumOf { it.text.length } } ?: 0

    companion object {
        private val MARKER = Regex("""\{([1-4])\}""")

        /** Anything that isn't exactly a marker (`{5}`, a lone `{`) is art and stays. A line starts with no tone. */
        fun parse(text: String): AsciiLogo {
            val lines = text.removeSuffix("\n").split('\n').map { raw ->
                val line = raw.removeSuffix("\r")
                buildList {
                    var tone: AsciiTone? = null
                    var from = 0
                    for (marker in MARKER.findAll(line)) {
                        if (marker.range.first > from) add(AsciiRun(line.substring(from, marker.range.first), tone))
                        tone = AsciiTone.entries[marker.groupValues[1].toInt() - 1]
                        from = marker.range.last + 1
                    }
                    if (from < line.length) add(AsciiRun(line.substring(from), tone))
                }
            }
            return AsciiLogo(if (text.isEmpty()) emptyList() else lines)
        }
    }
}

/** The two drawings the app ships, each read from its asset once per process. */
enum class AsciiLogoSize(private val asset: String) {
    /** 32 columns: the home's `now playing`. */
    Small("ascii/ishell-small.txt"),

    /** 40 columns: mode `C`'s `[sobre]`. */
    Large("ascii/ishell-large.txt"),
    ;

    @Volatile
    private var loaded: AsciiLogo? = null

    fun load(context: Context): AsciiLogo = loaded ?: synchronized(this) {
        loaded ?: AsciiLogo.parse(context.assets.open(asset).bufferedReader().use { it.readText() }).also { loaded = it }
    }
}
