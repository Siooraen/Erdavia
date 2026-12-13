package com.erdavia.module.player

import com.erdavia.util.ConfiguredChest
import com.erdavia.util.ConfiguredIcon
import com.erdavia.util.ConfigurationUtil.requiredInt
import com.erdavia.util.ConfigurationUtil.requiredLong
import taboolib.module.configuration.Configuration

data class ProfileTrashSettings(
    val retentionMillis: Long,
    val maximumEntries: Int,
    val cleanupPeriodTicks: Long,
    val entrySlot: Int,
    val entryIcon: ConfiguredIcon,
    val profileIcon: ConfiguredIcon,
    val menu: ConfiguredChest,
) {
    companion object {
        fun read(config: Configuration): ProfileTrashSettings {
            val root = "profiles.ui.trash"
            val seconds = config.requiredLong("$root.retention-seconds")
            require(seconds in 1..315360000L)
            val maximum = config.requiredInt("$root.maximum-count")
            require(maximum in 1..10000)
            val period = config.requiredLong("$root.cleanup-period-ticks")
            require(period >= 20L)
            val menu = ConfiguredChest.read(config, "$root.ui", setOf("previous", "next", "back"))
            require(menu.contentSlots.isNotEmpty())
            return ProfileTrashSettings(seconds * 1000L, maximum, period,
                config.requiredInt("$root.entry-slot"),
                ConfiguredIcon.read(config, "$root.entry-icon"),
                ConfiguredIcon.read(config, "$root.profile-icon"), menu)
        }
    }
}
