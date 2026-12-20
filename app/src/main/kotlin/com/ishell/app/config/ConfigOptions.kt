// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.config

import com.ishell.app.config.IshellConfig.StepRange
import com.ishell.app.lyrics.LyricsStyle
import com.ishell.player.VizStyle

/**
 * One `config.toml` key: where it lives (`[section] key`), how `:set`
 * spells and parses its value, and how it is stored in TOML. The single
 * table both [ConfigCodec] (file) and [ConfigCommands] (`:set`) read, so a
 * key can never be valid in one and unknown in the other.
 */
sealed class ConfigOption(val key: String, val section: String) {
    /** The value as `:set` writes it (`compact`, `14`, `off`) — also what mode `C` shows, minus [display]'s unit. */
    abstract fun token(config: IshellConfig): String

    /** The value as mode `C` shows it next to `=`; same as [token] unless the key has a unit (`80%`, `30s`). */
    open fun display(config: IshellConfig): String = token(config)

    /** Applies a `:set key=raw` value, or `null` if [raw] isn't valid for this key. */
    abstract fun parse(config: IshellConfig, raw: String): IshellConfig?

    abstract fun toToml(config: IshellConfig): TomlValue

    /** Applies a value read from `config.toml`, or `null` if it has the wrong type or is out of range. */
    abstract fun fromToml(config: IshellConfig, value: TomlValue): IshellConfig?

    /** One of a fixed list of words, picked in a [com.ishell.app.ui.components.RofiPicker]. */
    class Choice<E>(
        key: String,
        section: String,
        val values: List<E>,
        val tokenOf: (E) -> String,
        val get: (IshellConfig) -> E,
        val set: (IshellConfig, E) -> IshellConfig,
    ) : ConfigOption(key, section) {
        val tokens: List<String> get() = values.map(tokenOf)
        override fun token(config: IshellConfig): String = tokenOf(get(config))
        override fun parse(config: IshellConfig, raw: String): IshellConfig? =
            values.firstOrNull { tokenOf(it) == raw.trim().lowercase() }?.let { set(config, it) }
        override fun toToml(config: IshellConfig): TomlValue = TomlValue.Str(token(config))
        override fun fromToml(config: IshellConfig, value: TomlValue): IshellConfig? =
            (value as? TomlValue.Str)?.let { parse(config, it.value) }
    }

    /** An integer walked by a [com.ishell.app.ui.components.Stepper]; `:set` accepts only values on [range]'s grid. */
    class Ranged(
        key: String,
        section: String,
        val range: StepRange,
        /** Unit shown after the value in mode `C` (`%`, `s`) and optionally accepted after it by `:set`. */
        val unit: String,
        val get: (IshellConfig) -> Int,
        val set: (IshellConfig, Int) -> IshellConfig,
    ) : ConfigOption(key, section) {
        override fun token(config: IshellConfig): String = get(config).toString()
        override fun display(config: IshellConfig): String = "${get(config)}$unit"
        override fun parse(config: IshellConfig, raw: String): IshellConfig? {
            val number = raw.trim().let { if (unit.isNotEmpty()) it.removeSuffix(unit) else it }.toIntOrNull()
            return number?.takeIf(range::accepts)?.let { set(config, it) }
        }
        override fun toToml(config: IshellConfig): TomlValue = TomlValue.Integer(get(config).toLong())
        override fun fromToml(config: IshellConfig, value: TomlValue): IshellConfig? =
            (value as? TomlValue.Integer)?.value?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
                ?.takeIf(range::accepts)?.let { set(config, it) }

        fun canDecrement(config: IshellConfig): Boolean = range.canDecrement(get(config))
        fun canIncrement(config: IshellConfig): Boolean = range.canIncrement(get(config))
        fun decrement(config: IshellConfig): IshellConfig = set(config, range.decrement(get(config)))
        fun increment(config: IshellConfig): IshellConfig = set(config, range.increment(get(config)))
    }

    /** `on`/`off` inline; stored as a TOML boolean. */
    class Toggle(
        key: String,
        section: String,
        val get: (IshellConfig) -> Boolean,
        val set: (IshellConfig, Boolean) -> IshellConfig,
    ) : ConfigOption(key, section) {
        override fun token(config: IshellConfig): String = if (get(config)) "on" else "off"
        override fun parse(config: IshellConfig, raw: String): IshellConfig? = when (raw.trim().lowercase()) {
            "on", "true" -> set(config, true)
            "off", "false" -> set(config, false)
            else -> null
        }
        override fun toToml(config: IshellConfig): TomlValue = TomlValue.Bool(get(config))
        override fun fromToml(config: IshellConfig, value: TomlValue): IshellConfig? =
            (value as? TomlValue.Bool)?.let { set(config, it.value) }
    }

    /** Free text, checked (and trimmed) by [normalize]; set only by `:set`, mode `C` has no row for it. */
    class Text(
        key: String,
        section: String,
        val normalize: (String) -> String?,
        val get: (IshellConfig) -> String,
        val set: (IshellConfig, String) -> IshellConfig,
    ) : ConfigOption(key, section) {
        override fun token(config: IshellConfig): String = get(config)
        override fun parse(config: IshellConfig, raw: String): IshellConfig? = normalize(raw)?.let { set(config, it) }
        override fun toToml(config: IshellConfig): TomlValue = TomlValue.Str(get(config))
        override fun fromToml(config: IshellConfig, value: TomlValue): IshellConfig? =
            (value as? TomlValue.Str)?.let { parse(config, it.value) }
    }
}

/** Every key `:set` knows, in the order mode `C` lists them ([nick] has no row there: it belongs to the future profile). */
object ConfigOptions {
    const val LOOK = "look"
    const val PLAYLIST = "playlist"
    const val HISTORY = "history"
    const val LOCK = "lock"
    const val PROFILE = "profile"

    val theme = ConfigOption.Choice(
        "theme", LOOK, IshellConfig.Theme.entries, { it.token }, { it.theme }, { c, v -> c.copy(theme = v) },
    )
    val viz = ConfigOption.Choice("viz", LOOK, VizStyle.entries, { it.token }, { it.viz }, { c, v -> c.copy(viz = v) })
    val density = ConfigOption.Choice(
        "density", LOOK, IshellConfig.Density.entries, { it.token }, { it.density }, { c, v -> c.copy(density = v) },
    )
    val cover = ConfigOption.Choice(
        "cover", LOOK, IshellConfig.Cover.entries, { it.token }, { it.cover }, { c, v -> c.copy(cover = v) },
    )
    val wallpaper = ConfigOption.Choice(
        "wallpaper", LOOK, IshellConfig.Wallpaper.entries, { it.token }, { it.wallpaper }, { c, v -> c.copy(wallpaper = v) },
    )
    val playerWallpaper = ConfigOption.Choice(
        "player_wallpaper", LOOK, IshellConfig.Wallpaper.entries, { it.token }, { it.playerWallpaper }, { c, v -> c.copy(playerWallpaper = v) },
    )
    val playerCava = ConfigOption.Toggle("player_cava", LOOK, { it.playerCava }, { c, v -> c.copy(playerCava = v) })
    val wallpaperDim = ConfigOption.Ranged(
        "wallpaper_dim", LOOK, IshellConfig.WALLPAPER_DIM, "%", { it.wallpaperDimPercent }, { c, v -> c.copy(wallpaperDimPercent = v) },
    )
    val lyricsStyle = ConfigOption.Choice(
        "lyrics_style", LOOK, LyricsStyle.entries, { it.token }, { it.lyricsStyle }, { c, v -> c.copy(lyricsStyle = v) },
    )
    val font = ConfigOption.Ranged("font", LOOK, IshellConfig.FONT, "", { it.fontSp }, { c, v -> c.copy(fontSp = v) })
    val panes = ConfigOption.Ranged("panes", LOOK, IshellConfig.PANES, "%", { it.panesPercent }, { c, v -> c.copy(panesPercent = v) })
    val fullscreen = ConfigOption.Toggle("fullscreen", LOOK, { it.fullscreen }, { c, v -> c.copy(fullscreen = v) })
    val autosave = ConfigOption.Toggle("autosave", PLAYLIST, { it.autosave }, { c, v -> c.copy(autosave = v) })
    val autosaveInterval = ConfigOption.Ranged(
        "autosave_interval", PLAYLIST, IshellConfig.AUTOSAVE_INTERVAL, "s", { it.autosaveIntervalS }, { c, v -> c.copy(autosaveIntervalS = v) },
    )

    val history = ConfigOption.Toggle("history", HISTORY, { it.history }, { c, v -> c.copy(history = v) })
    val lockOnScreenOff = ConfigOption.Toggle(
        "lock_on_screen_off", LOCK, { it.lockOnScreenOff }, { c, v -> c.copy(lockOnScreenOff = v) },
    )
    val nick = ConfigOption.Text("nick", PROFILE, IshellConfig::nickOrNull, { it.nick }, { c, v -> c.copy(nick = v) })

    /**
     * Keys renamed since they first shipped: old name → option. [ConfigCodec]
     * reads the old name when the new one is absent, and drops it on save.
     */
    val renamed: Map<Pair<String, String>, ConfigOption> = mapOf((PLAYLIST to "intervalo") to autosaveInterval)

    val all: List<ConfigOption> = listOf(
        theme, density, viz, cover, wallpaper, playerWallpaper, playerCava, wallpaperDim, lyricsStyle, font, panes, fullscreen, autosave, autosaveInterval, history, lockOnScreenOff, nick,
    )

    fun byKey(key: String): ConfigOption? = all.firstOrNull { it.key == key }
}
