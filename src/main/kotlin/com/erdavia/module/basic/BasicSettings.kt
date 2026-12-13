package com.erdavia.module.basic

import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredDouble
import com.erdavia.util.ConfigurationUtil.requiredString
import com.erdavia.util.ConfigurationUtil.requiredStringList
import taboolib.module.configuration.Configuration
import java.util.Locale

data class BasicSettings(
    val enabled: Boolean,
    val customHelp: List<String>,
    val deathMessage: String,
    val voidProtect: Boolean,
    val voidProtectMinY: Double,
    val preventBlockBreak: Boolean,
    val firstJoinToSpawn: Boolean,
    val respawnAtSpawn: Boolean,
    val coloredSigns: Boolean,
    val projectileCleanup: Boolean,
    val allowCraft: Boolean,
    val allowCraftDisplay: Boolean,
    val blockedInventories: Set<String>,
    val blockedInteractions: List<String>,
    val blockedFeatures: Set<String>,
    val blockedTeleportCauses: Set<String>,
    val commandFilterEnabled: Boolean,
    val allowedCommands: Set<String>,
    val unknownCommandMessage: String,
) {

    fun blocksFeature(name: String): Boolean = name.uppercase(Locale.ROOT) in blockedFeatures

    fun blocksTeleport(name: String): Boolean = name.uppercase(Locale.ROOT) in blockedTeleportCauses

    companion object {

        fun from(config: Configuration): BasicSettings {
            return BasicSettings(
                enabled = config.requiredBoolean("enabled"),
                customHelp = config.requiredStringList("custom-help"),
                deathMessage = config.requiredString("death-message"),
                voidProtect = config.requiredBoolean("void-protect"),
                voidProtectMinY = config.requiredDouble("void-protect-min-y"),
                preventBlockBreak = config.requiredBoolean("prevent-block-break-non-bypass"),
                firstJoinToSpawn = config.requiredBoolean("first-join-to-spawn"),
                respawnAtSpawn = config.requiredBoolean("respawn-at-spawn"),
                coloredSigns = config.requiredBoolean("colored-signs"),
                projectileCleanup = config.requiredBoolean("projectile-cleanup"),
                allowCraft = config.requiredBoolean("allow-craft"),
                allowCraftDisplay = config.requiredBoolean("allow-craft-display"),
                blockedInventories = config.requiredStringList("block-inventory").normalizedSet(),
                blockedInteractions = config.requiredStringList("block-interact")
                    .map { it.trim().uppercase(Locale.ROOT) }
                    .filter(String::isNotEmpty),
                blockedFeatures = config.requiredStringList("block-features").normalizedSet(),
                blockedTeleportCauses = config.requiredStringList("block-teleport").normalizedSet(),
                commandFilterEnabled = config.requiredBoolean("command-filter.enabled"),
                allowedCommands = config.requiredStringList("command-filter.allowed-commands")
                    .map { it.trim().removePrefix("/").lowercase(Locale.ROOT) }
                    .filter(String::isNotEmpty)
                    .toSet(),
                unknownCommandMessage = config.requiredString("command-filter.blocked-message"),
            )
        }

        private fun List<String>.normalizedSet(): Set<String> {
            return map { it.trim().uppercase(Locale.ROOT) }
                .filter(String::isNotEmpty)
                .toSet()
        }
    }
}
