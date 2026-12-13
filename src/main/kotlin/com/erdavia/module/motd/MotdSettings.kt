package com.erdavia.module.motd

import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredInt
import com.erdavia.util.ConfigurationUtil.requiredStringList
import taboolib.module.configuration.Configuration

data class MotdSettings(
    val enabled: Boolean,
    val entries: List<String>,
    val maxPlayers: Int,
) {

    companion object {

        fun from(config: Configuration): MotdSettings {
            val entries = config.requiredStringList("motds")
                .map(String::trim)
                .filter(String::isNotEmpty)
            require(entries.isNotEmpty()) { "motd.yml path 'motds' must contain at least one entry." }

            return MotdSettings(
                enabled = config.requiredBoolean("enabled"),
                entries = entries,
                maxPlayers = config.requiredInt("max-players"),
            )
        }
    }
}
