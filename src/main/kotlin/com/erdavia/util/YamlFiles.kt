package com.erdavia.util

import org.bukkit.configuration.file.YamlConfiguration
import java.io.File

/** Avoid Bukkit's loadConfiguration(File), which returns an empty document on a parse failure. */
internal object YamlFiles {
    fun read(file: File): YamlConfiguration = parse(file, file.readText(Charsets.UTF_8))

    fun parse(file: File, text: String): YamlConfiguration = try {
        YamlConfiguration().apply { loadFromString(text) }
    } catch (ex: Exception) {
        throw IllegalArgumentException("Cannot read YAML '$file': ${ex.message}", ex)
    }

    fun write(file: File, yaml: YamlConfiguration) = AtomicFiles.replace(file) { yaml.save(it) }

    fun requiredBoolean(yaml: YamlConfiguration, path: String): Boolean =
        yaml.get(path) as? Boolean ?: error("Data path '$path' must be a boolean.")

    fun requiredString(yaml: YamlConfiguration, path: String): String =
        yaml.get(path) as? String ?: error("Data path '$path' must be a string.")

    fun requiredInt(yaml: YamlConfiguration, path: String): Int = Numbers.int(yaml.get(path), path)

    fun requiredLong(yaml: YamlConfiguration, path: String): Long = Numbers.long(yaml.get(path), path)

    fun requiredDouble(yaml: YamlConfiguration, path: String): Double = Numbers.finite(yaml.get(path), path)

    fun requiredStringList(yaml: YamlConfiguration, path: String): List<String> {
        val values = yaml.get(path)
        require(values is List<*> && values.all { it is String }) { "Data path '$path' must be a list of strings." }
        return values.filterIsInstance<String>()
    }

    fun requiredIntMap(yaml: YamlConfiguration, path: String): Map<String, Int> {
        val section = requireNotNull(yaml.getConfigurationSection(path)) { "Data path '$path' must be a section." }
        return section.getKeys(false).associateWith { key ->
            requiredInt(yaml, "$path.$key").also { require(it >= 0) { "'$path.$key' must be non-negative." } }
        }
    }
}
