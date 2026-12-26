package com.erdavia.module.language

import org.yaml.snakeyaml.DumperOptions
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import org.yaml.snakeyaml.representer.Representer

/** A fresh, safe parser per loading session. Language documents allow mappings and string leaves only. */
internal class LanguageYaml {
    private val yaml = run {
        val options = LoaderOptions().apply { isAllowDuplicateKeys = false }
        val dump = DumperOptions()
        Yaml(SafeConstructor(options), Representer(dump), dump, options)
    }

    fun read(text: String, source: String): Map<String, String> {
        val root = try {
            yaml.load<Any?>(text)
        } catch (ex: Exception) {
            throw IllegalArgumentException("Cannot parse '$source': ${ex.message}", ex)
        }
        require(root is Map<*, *>) { "Expected a YAML mapping in '$source'." }
        val values = linkedMapOf<String, String>()
        fun visit(node: Map<*, *>, prefix: String, depth: Int) {
            require(depth < 32) { "Excessive nesting in '$source'." }
            for ((key, value) in node) {
                require(key is String && key.isNotBlank() || key is Int) {
                    "Invalid language key '$key' in '$source'. Quote boolean keys."
                }
                val path = "$prefix$key"
                when (value) {
                    is Map<*, *> -> visit(value, "$path.", depth + 1)
                    is String -> require(values.put(path, value) == null) { "Duplicate '$path' in '$source'." }
                    else -> error("Language key '$path' in '$source' must be a string.")
                }
            }
        }
        visit(root, "", 0)
        return values
    }
}
