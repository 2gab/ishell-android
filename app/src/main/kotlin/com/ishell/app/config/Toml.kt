// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.config

/** One TOML value of the subset `config.toml` uses: basic string, integer or boolean. */
sealed interface TomlValue {
    data class Str(val value: String) : TomlValue
    data class Integer(val value: Long) : TomlValue
    data class Bool(val value: Boolean) : TomlValue
}

/** A line [TomlParser] could not read; [line] is 1-based. */
class TomlParseException(val line: Int, message: String) : Exception("linha $line: $message")

/**
 * A parsed `config.toml`: table name → (key → value), both in file order.
 * The root table (keys before any `[section]`) is [ROOT]. Keys and sections
 * this app doesn't know about are kept verbatim, so a file written by a
 * newer version (or by hand) survives a round trip through an older one.
 * Comments are not preserved.
 */
class TomlDocument(tables: Map<String, Map<String, TomlValue>> = emptyMap()) {
    private val tables = LinkedHashMap<String, LinkedHashMap<String, TomlValue>>().apply {
        tables.forEach { (name, entries) -> put(name, LinkedHashMap(entries)) }
    }

    val tableNames: Set<String> get() = tables.keys

    fun table(name: String): Map<String, TomlValue> = tables[name].orEmpty()

    operator fun get(table: String, key: String): TomlValue? = tables[table]?.get(key)

    /** Creates [name] as an empty table if it doesn't exist yet (keeps its position if it does). */
    fun addTable(name: String) {
        tables.getOrPut(name) { LinkedHashMap() }
    }

    operator fun set(table: String, key: String, value: TomlValue) {
        tables.getOrPut(table) { LinkedHashMap() }[key] = value
    }

    fun copy(): TomlDocument = TomlDocument(tables)

    override fun equals(other: Any?): Boolean = other is TomlDocument && other.tables == tables
    override fun hashCode(): Int = tables.hashCode()
    override fun toString(): String = TomlWriter.write(this)

    companion object {
        const val ROOT = ""
    }
}

/**
 * Reads the TOML subset `config.toml` needs — `[section]` headers, and
 * `key = value` lines whose value is a basic `"string"`, an integer or
 * `true`/`false`, with `#` comments — and rejects anything else with a
 * [TomlParseException] instead of guessing. No dependency: a full TOML
 * library would be most of the APK's parsing code for seven keys.
 */
object TomlParser {
    private val BARE_KEY = Regex("[A-Za-z0-9_-]+")
    private val TABLE_NAME = Regex("[A-Za-z0-9_-]+(\\.[A-Za-z0-9_-]+)*")
    private val INTEGER = Regex("[+-]?(0|[1-9](_?[0-9])*)")
    private const val BOM = "\uFEFF"

    fun parse(text: String): TomlDocument {
        val document = TomlDocument()
        val seenTables = mutableSetOf(TomlDocument.ROOT)
        val seenKeys = mutableSetOf<Pair<String, String>>()
        var table = TomlDocument.ROOT

        text.removePrefix(BOM).lines().forEachIndexed { index, rawLine ->
            val lineNumber = index + 1
            val line = stripComment(rawLine, lineNumber).trim()
            if (line.isEmpty()) return@forEachIndexed

            if (line.startsWith("[")) {
                if (!line.endsWith("]") || line.startsWith("[[")) throw TomlParseException(lineNumber, "cabeçalho de seção inválido")
                val name = line.substring(1, line.length - 1).trim()
                if (!TABLE_NAME.matches(name)) throw TomlParseException(lineNumber, "nome de seção inválido: $name")
                if (!seenTables.add(name)) throw TomlParseException(lineNumber, "seção repetida: [$name]")
                table = name
                // An empty `[section]` still exists, and is written back.
                document.addTable(name)
                return@forEachIndexed
            }

            val equals = line.indexOf('=')
            if (equals < 0) throw TomlParseException(lineNumber, "esperava chave = valor")
            val key = line.substring(0, equals).trim()
            if (!BARE_KEY.matches(key)) throw TomlParseException(lineNumber, "chave inválida: $key")
            if (!seenKeys.add(table to key)) throw TomlParseException(lineNumber, "chave repetida: $key")
            document[table, key] = parseValue(line.substring(equals + 1).trim(), lineNumber)
        }
        return document
    }

    private fun parseValue(raw: String, line: Int): TomlValue = when {
        raw.isEmpty() -> throw TomlParseException(line, "valor vazio")
        raw == "true" -> TomlValue.Bool(true)
        raw == "false" -> TomlValue.Bool(false)
        raw.startsWith("\"") -> TomlValue.Str(parseBasicString(raw, line))
        INTEGER.matches(raw) -> TomlValue.Integer(
            raw.replace("_", "").toLongOrNull() ?: throw TomlParseException(line, "inteiro fora do intervalo: $raw"),
        )
        else -> throw TomlParseException(line, "valor não suportado: $raw")
    }

    private fun parseBasicString(raw: String, line: Int): String {
        val out = StringBuilder()
        var i = 1
        while (i < raw.length) {
            when (val c = raw[i]) {
                '"' -> {
                    if (i != raw.length - 1) throw TomlParseException(line, "texto depois da string")
                    return out.toString()
                }
                '\\' -> {
                    if (i + 1 >= raw.length) break
                    when (val escaped = raw[i + 1]) {
                        '"' -> out.append('"')
                        '\\' -> out.append('\\')
                        'n' -> out.append('\n')
                        't' -> out.append('\t')
                        'r' -> out.append('\r')
                        'u' -> {
                            val hex = raw.substring(i + 2, (i + 6).coerceAtMost(raw.length))
                            val code = hex.takeIf { it.length == 4 }?.toIntOrNull(16)
                                ?: throw TomlParseException(line, "escape \\u inválido")
                            out.append(code.toChar())
                            i += 4
                        }
                        else -> throw TomlParseException(line, "escape inválido: \\$escaped")
                    }
                    i += 2
                    continue
                }
                else -> {
                    if (c < ' ' && c != '\t') throw TomlParseException(line, "caractere de controle na string")
                    out.append(c)
                }
            }
            i++
        }
        throw TomlParseException(line, "string sem fim")
    }

    /** Drops a trailing `# comment`, ignoring any `#` inside a string. */
    private fun stripComment(line: String, lineNumber: Int): String {
        var inString = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                inString && c == '\\' -> i++
                c == '"' -> inString = !inString
                !inString && c == '#' -> return line.substring(0, i)
            }
            i++
        }
        if (inString) throw TomlParseException(lineNumber, "string sem fim")
        return line
    }
}

/** Writes a [TomlDocument] back as TOML: root keys first, then each `[section]` in order. */
object TomlWriter {
    fun write(document: TomlDocument): String = buildString {
        document.table(TomlDocument.ROOT).forEach { (key, value) -> appendLine("$key = ${format(value)}") }
        document.tableNames.filter { it != TomlDocument.ROOT }.forEach { name ->
            if (isNotEmpty()) appendLine()
            appendLine("[$name]")
            document.table(name).forEach { (key, value) -> appendLine("$key = ${format(value)}") }
        }
    }

    private fun format(value: TomlValue): String = when (value) {
        is TomlValue.Bool -> value.value.toString()
        is TomlValue.Integer -> value.value.toString()
        is TomlValue.Str -> buildString {
            append('"')
            value.value.forEach { c ->
                when {
                    c == '"' -> append("\\\"")
                    c == '\\' -> append("\\\\")
                    c == '\n' -> append("\\n")
                    c == '\t' -> append("\\t")
                    c == '\r' -> append("\\r")
                    c < ' ' -> append("\\u%04x".format(c.code))
                    else -> append(c)
                }
            }
            append('"')
        }
    }
}
