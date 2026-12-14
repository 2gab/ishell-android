// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.config

import com.ishell.app.command.Echo

/**
 * What `:set key=valor` and `:set key?` do (docs/design.md §6.9), kept out
 * of [com.ishell.app.command.CommandRouter] so it's testable against a plain
 * [IshellConfig] without a [ConfigStore] or files.
 *
 * Mode `C`'s rows call the router with the very same text (`set
 * density=compact`), so a tap and a typed command echo identically.
 *
 * `theme` and `viz` go through here too: `:theme name` / `:viz name` are
 * parsed as `:set theme=name` / `:set viz=name`.
 */
class ConfigCommands(
    private val current: () -> IshellConfig,
    private val update: ((IshellConfig) -> IshellConfig) -> IshellConfig,
) {
    fun set(key: String, value: String): Echo {
        val option = ConfigOptions.byKey(key) ?: return unknownOption(key)
        if (option.parse(current(), value) == null) return invalidArgument(key, value)
        // Parsed again inside update so it applies to whatever is current at that instant.
        val applied = update { config -> option.parse(config, value) ?: config }
        return changed(option, applied)
    }

    fun query(key: String): Echo {
        val option = ConfigOptions.byKey(key) ?: return unknownOption(key)
        val value = option.token(current())
        return Echo(": $key=$value", "$key é $value")
    }

    /** The echo for a change made by tapping a row/Stepper/toggle in mode `C`, same text `:set` would show. */
    fun changed(option: ConfigOption, config: IshellConfig): Echo {
        val token = option.token(config)
        return Echo(": set ${option.key}=$token", "${option.key} ${option.display(config)}")
    }

    companion object {
        fun unknownOption(key: String): Echo = Echo(
            commandText = "E518: Unknown option: $key",
            announcement = "opção desconhecida: $key",
            isError = true,
        )

        fun invalidArgument(key: String, value: String): Echo = Echo(
            commandText = "E474: Invalid argument: $key=$value",
            announcement = "valor inválido para $key: $value",
            isError = true,
        )
    }
}
