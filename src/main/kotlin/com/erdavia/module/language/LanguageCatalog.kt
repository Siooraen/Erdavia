package com.erdavia.module.language

import java.io.File
import java.util.Locale

/** Named parameters are expanded once. A value supplied by a player is never parsed as a template. */
internal class MessageTemplate(private val source: String) {
    private data class Token(val start: Int, val end: Int, val name: String)

    private val tokens = if ('{' in source) {
        placeholder.findAll(source).map { Token(it.range.first, it.range.last + 1, it.groupValues[1]) }.toList()
    } else emptyList()

    fun format(values: Array<out Pair<String, Any?>>): String {
        if (values.isEmpty() || tokens.isEmpty()) return source
        return buildString(source.length) {
            var position = 0
            for (token in tokens) {
                append(source, position, token.start)
                val value = values.firstOrNull { it.first == token.name }
                if (value == null) append(source, token.start, token.end) else append(value.second?.toString().orEmpty())
                position = token.end
            }
            append(source, position, source.length)
        }
    }

    private companion object {
        val placeholder = Regex("""\{([A-Za-z0-9_.%-]+)}""")
    }
}

class LanguageDefinition internal constructor(
    val id: String,
    val displayName: String,
    val aliases: Set<String>,
    val messages: Map<String, String>,
    internal val itemFile: File,
) {
    private val templates = messages.mapValues { MessageTemplate(it.value) }
    private val itemSections = buildSet {
        for (key in messages.keys) {
            if (!key.startsWith(ITEM_PREFIX)) continue
            var dot = key.lastIndexOf('.')
            while (dot >= ITEM_PREFIX.length) {
                if (!add(key.substring(0, dot))) break
                dot = key.lastIndexOf('.', dot - 1)
            }
        }
    }

    internal fun containsItemPath(key: String) = key in messages || key in itemSections

    internal fun format(key: String, values: Array<out Pair<String, Any?>>): String =
        templates[key]?.format(values) ?: error("Language '$id' is missing required text key '$key'.")

    internal fun withItemMessages(changes: Map<String, String>): LanguageDefinition {
        val merged = messages.filterKeys { !it.startsWith(ITEM_PREFIX) } + changes
        return LanguageDefinition(id, displayName, aliases, merged, itemFile)
    }

    internal companion object {
        const val ITEM_PREFIX = "item.custom."
    }
}

/** Fully validated before publication. Lookup and rendering never touch the filesystem. */
internal class LanguageCatalog(val defaultId: String, val languages: Map<String, LanguageDefinition>) {
    val ids = languages.keys.toList()
    val suggestions = languages.values.flatMap { listOf(it.id) + it.aliases }.distinct()
    private val index = buildMap {
        for (language in languages.values) {
            for (key in language.aliases + language.id) {
                val normalized = normalize(key)
                require(normalized.isNotBlank()) { "Blank alias in '${language.id}'." }
                val previous = put(normalized, language.id)
                require(previous == null || previous == language.id) {
                    "Language alias '$key' is shared by '$previous' and '${language.id}'."
                }
            }
        }
    }

    init {
        val reference = requireNotNull(languages[defaultId]) { "Unknown default-language '$defaultId'." }
        val keys = reference.messages.keys
        require(keys.isNotEmpty()) { "Language '$defaultId' is empty." }
        require(languages.values.map { it.itemFile }.distinct().size == languages.size) {
            "Language definitions cannot share the same writable item file."
        }
        languages.values.forEach { language ->
            val actual = language.messages.keys
            require(keys == actual) {
                "Language '${language.id}' differs from '$defaultId'. Missing=${(keys - actual).take(10)}, " +
                    "extra=${(actual - keys).take(10)}"
            }
        }
    }

    fun canonicalId(input: String): String? = index[normalize(input)]

    fun selected(stored: String?): LanguageDefinition =
        stored?.let(languages::get) ?: languages.getValue(defaultId)

    fun requireKeys(keys: Collection<String>) {
        val missing = keys.filterNot(languages.getValue(defaultId).messages::containsKey)
        require(missing.isEmpty()) { "Missing required translations: ${missing.take(15)}" }
    }

    fun withItemMessages(changes: Map<String, Map<String, String>>): LanguageCatalog {
        return LanguageCatalog(defaultId, languages.mapValues { (id, definition) ->
            changes[id]?.let(definition::withItemMessages) ?: definition
        })
    }

    private fun normalize(value: String) = value.trim().replace('-', '_').lowercase(Locale.ROOT)
}
