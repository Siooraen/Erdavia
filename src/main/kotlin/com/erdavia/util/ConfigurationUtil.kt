package com.erdavia.util

import taboolib.module.configuration.Configuration
import taboolib.library.configuration.ConfigurationSection

/** Strict configuration access. Missing required paths are configuration errors. */
object ConfigurationUtil {

    fun Configuration.requiredString(path: String): String {
        requirePresent(path)
        return requireNotNull(getString(path)) { "Configuration '$name' path '$path' must be a string." }
    }

    fun Configuration.requiredBoolean(path: String): Boolean {
        val value = requiredValue(path)
        require(value is Boolean) { "Configuration '$name' path '$path' must be a boolean." }
        return value
    }

    fun Configuration.requiredInt(path: String): Int {
        val value = requiredValue(path)
        require(value is Number) { "Configuration '$name' path '$path' must be an integer." }
        val result = value.toLong()
        require(value.toDouble() == result.toDouble() && result in Int.MIN_VALUE..Int.MAX_VALUE) {
            "Configuration '$name' path '$path' must be an integer in the Int range."
        }
        return result.toInt()
    }

    fun Configuration.requiredLong(path: String): Long {
        val value = requiredValue(path)
        require(value is Number) { "Configuration '$name' path '$path' must be an integer." }
        val result = value.toLong()
        require(value.toDouble() == result.toDouble()) {
            "Configuration '$name' path '$path' must be an integer in the Long range."
        }
        return result
    }

    fun Configuration.requiredDouble(path: String): Double {
        val value = requiredValue(path)
        require(value is Number) { "Configuration '$name' path '$path' must be a number." }
        return value.toDouble()
    }

    fun Configuration.requiredStringList(path: String): List<String> {
        val value = requiredValue(path)
        require(value is List<*> && value.all { it is String }) {
            "Configuration '$name' path '$path' must be a list of strings."
        }
        return value.filterIsInstance<String>()
    }

    fun Configuration.requiredIntegerList(path: String): List<Int> {
        val value = requiredValue(path)
        require(value is List<*>) { "Configuration '$name' path '$path' must be a list of integers." }
        return value.mapIndexed { index, element ->
            require(element is Number) {
                "Configuration '$name' path '$path[$index]' must be an integer."
            }
            val result = element.toLong()
            require(element.toDouble() == result.toDouble() && result in Int.MIN_VALUE..Int.MAX_VALUE) {
                "Configuration '$name' path '$path[$index]' must be an integer in the Int range."
            }
            result.toInt()
        }
    }

    fun Configuration.requiredMapList(path: String): List<Map<*, *>> {
        val value = requiredValue(path)
        require(value is List<*> && value.all { it is Map<*, *> }) {
            "Configuration '$name' path '$path' must be a list of maps."
        }
        return value.filterIsInstance<Map<*, *>>()
    }

    fun Configuration.requiredSection(path: String): ConfigurationSection {
        requirePresent(path)
        return requireNotNull(getConfigurationSection(path)) {
            "Configuration '$name' path '$path' must be a section."
        }
    }

    fun Configuration.optionalPositiveInt(path: String): Int? {
        if (get(path) == null) return null
        val value = requiredInt(path)
        require(value >= 0) { "Configuration '$name' path '$path' must be zero or a positive integer." }
        return value.takeIf { it > 0 }
    }

    private fun Configuration.requirePresent(path: String) {
        require(get(path) != null) { "Configuration '$name' is missing required path '$path'." }
    }

    private fun Configuration.requiredValue(path: String): Any {
        requirePresent(path)
        return requireNotNull(get(path))
    }
}
