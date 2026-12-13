package com.erdavia.util

import taboolib.module.configuration.Configuration
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Loads user-editable YAML without TabooLib's automatic timestamped backup side effect.
 *
 * The normal TabooLib file loader is appropriate for managed plugin configs, but it creates
 * a second-based `.bak` file when parsing fails. Item files are user content and are scanned
 * repeatedly, so parsing their text directly keeps a malformed file isolated and produces a
 * deterministic error for the caller.
 */
object ConfigurationFileLoader {

    fun load(file: File): Configuration {
        require(file.isFile) { "Configuration file '${file.absolutePath}' is missing." }
        require(file.canRead()) { "Configuration file '${file.absolutePath}' is not readable." }
        return Configuration.loadFromString(file.readText(StandardCharsets.UTF_8))
    }
}
