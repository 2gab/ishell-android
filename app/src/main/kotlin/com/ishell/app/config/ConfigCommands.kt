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
 * @param readOnly keys mode `C` shows but this etapa can't change yet
 *   (`theme`, `viz` — etapa C2), mapped to their current value: `:set key?`
 *   answers them; `:set key=…` only accepts the value they already have.
 *   `viz=<valid style>` never reaches here — the parser turns it into
 *   `Command.SetViz`, which already existed before mode `C`.
 */
class ConfigCommands(
    private val current: () -> IshellConfig,
    private val update: ((IshellConfig) -> IshellConfig) -> IshellConfig,
    private val readOnly: Map<String, () -> String> = emptyMap(),
) {
    fun set(key: String, value: String): Echo {
        val option = ConfigOptions.byKey(key)
        if (option == null) {
            val fixed = readOnly[key] ?: return unknownOption(key)
            return if (value.trim() == fixed()) {
                Echo(": set $key=${fixed()}", "$key ${fixed()}")
            } else {
                invalidArgument(key, value)
            }
        }
        if (option.parse(current(), value) == null) return invalidArgument(key, value)
        // Parsed again inside update so it applies to whatever is current at that instant.
        val applied = update { config -> option.parse(config, value) ?: config }
        return changed(option, applied)
    }

    fun query(key: String): Echo {
        val option = ConfigOptions.byKey(key)
        val value = when {
            option != null -> option.token(current())
            key in readOnly -> readOnly.getValue(key)()
            else -> return unknownOption(key)
        }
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
