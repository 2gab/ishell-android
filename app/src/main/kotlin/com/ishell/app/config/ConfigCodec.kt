// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.config

/**
 * Maps [IshellConfig] to and from a [TomlDocument]. Lenient on the way in —
 * a known key with a bad value falls back to its default with a warning,
 * an unknown key is simply carried along — and lossless on the way out:
 * [encode] only overwrites the keys it owns plus `schema_version`.
 */
object ConfigCodec {
    const val SCHEMA_KEY = "schema_version"

    /** [migrated]: the document used a renamed key ([ConfigOptions.renamed]), so it should be rewritten. */
    data class Decoded(val config: IshellConfig, val warnings: List<String>, val migrated: Boolean = false)

    fun decode(document: TomlDocument): Decoded {
        val warnings = mutableListOf<String>()
        when (val version = document[TomlDocument.ROOT, SCHEMA_KEY]) {
            // A hand-written file without the field is read as the current schema.
            null -> Unit
            is TomlValue.Integer -> when {
                version.value > IshellConfig.SCHEMA_VERSION ->
                    warnings += "config.toml é do schema ${version.value} (este app lê o ${IshellConfig.SCHEMA_VERSION}); só as chaves conhecidas foram lidas"
                version.value < 1 -> warnings += "$SCHEMA_KEY = ${version.value} inválido"
            }
            else -> warnings += "$SCHEMA_KEY não é um número"
        }

        var config = IshellConfig()
        var migrated = false
        ConfigOptions.renamed.forEach { (old, option) ->
            val legacy = document[old.first, old.second] ?: return@forEach
            migrated = true
            // The current name wins when a file somehow has both.
            if (document[option.section, option.key] != null) return@forEach
            val applied = option.fromToml(config, legacy)
            if (applied != null) {
                config = applied
            } else {
                warnings += "${old.first}.${old.second} inválido, usando ${option.token(IshellConfig())}"
            }
        }
        ConfigOptions.all.forEach { option ->
            val value = document[option.section, option.key] ?: return@forEach
            val applied = option.fromToml(config, value)
            if (applied != null) {
                config = applied
            } else {
                warnings += "${option.section}.${option.key} inválido, usando ${option.token(IshellConfig())}"
            }
        }
        return Decoded(config, warnings, migrated)
    }

    /**
     * [base] (the document last read from disk) with [config]'s keys written
     * over it. Unknown keys and sections in [base] are kept as they are; a
     * newer `schema_version` in [base] is never downgraded, since this app
     * only ever touched keys that schema also has.
     */
    fun encode(config: IshellConfig, base: TomlDocument = TomlDocument()): TomlDocument {
        val document = TomlDocument()
        val baseVersion = (base[TomlDocument.ROOT, SCHEMA_KEY] as? TomlValue.Integer)?.value ?: 0
        document[TomlDocument.ROOT, SCHEMA_KEY] = TomlValue.Integer(maxOf(baseVersion, IshellConfig.SCHEMA_VERSION.toLong()))
        base.tableNames.forEach { table ->
            document.addTable(table)
            base.table(table).forEach { (key, value) ->
                if (table == TomlDocument.ROOT && key == SCHEMA_KEY) return@forEach
                if ((table to key) in ConfigOptions.renamed) return@forEach
                document[table, key] = value
            }
        }
        ConfigOptions.all.forEach { option -> document[option.section, option.key] = option.toToml(config) }
        return document
    }
}
