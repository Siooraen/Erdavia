package com.erdavia.module.vault

import com.erdavia.util.ConfiguredChest
import com.erdavia.util.ConfiguredIcon
import com.erdavia.util.UiSoundSettings
import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredInt
import com.erdavia.util.ConfigurationUtil.requiredLong
import com.erdavia.util.ConfigurationUtil.requiredString
import taboolib.module.configuration.Configuration
import java.util.Locale

data class VaultPageSettings(val maximum: Int, val costs: Map<Int, Long>)

data class VaultSettings(
    val enabled: Boolean,
    val defaultKind: VaultKind,
    val shared: VaultPageSettings,
    val private: VaultPageSettings,
    val ui: ConfiguredChest,
    val unlockNextIcon: ConfiguredIcon,
    val maximumNextIcon: ConfiguredIcon,
    val confirmation: ConfiguredChest,
    val sounds: Map<String, UiSoundSettings>,
) {
    fun pages(kind: VaultKind): VaultPageSettings = if (kind == VaultKind.SHARED) shared else private

    companion object {
        fun read(config: Configuration): VaultSettings {
            fun pages(path: String): VaultPageSettings {
                val maximum = config.requiredInt("$path.maximum-pages")
                require(maximum in 1..10000) { "$path.maximum-pages must be between 1 and 10000." }
                val costs = (2..maximum).associateWith { page ->
                    config.requiredLong("$path.page-costs.$page").also {
                        require(it >= 0) { "$path.page-costs.$page must not be negative." }
                    }
                }
                return VaultPageSettings(maximum, costs)
            }
            val shared = pages("shared")
            val private = pages("private")
            val ui = ConfiguredChest.read(config, "ui", setOf("previous", "next", "jump", "switch"))
            require(ui.contentSlots.isNotEmpty()) { "Vault requires at least one storage slot." }
            val next = ui.buttons.singleOrNull { it.action == "next" }
                ?: error("Vault UI requires exactly one enabled next button.")
            require(ui.buttons.count { it.action == "previous" } <= 1) {
                "Vault UI may contain at most one previous button."
            }
            require(ui.buttons.count { it.action == "switch" } <= 1) {
                "Vault UI may contain at most one switch button."
            }
            val nextPath = "ui.buttons.${next.id}"
            val confirmation = ConfiguredChest.read(config, "purchase-ui", setOf("confirm", "cancel"))
            require(confirmation.buttons.any { it.action == "confirm" } &&
                confirmation.buttons.any { it.action == "cancel" }) { "Purchase UI requires confirm and cancel buttons." }
            val soundKeys = listOf("previous", "next-page", "unlock-page", "maximum-page", "jump", "switch", "purchase-confirm", "purchase-cancel")
            val sounds = soundKeys.associateWith { key -> UiSoundSettings.read(config, "ui.sounds.$key") }
            return VaultSettings(config.requiredBoolean("enabled"),
                VaultKind.valueOf(config.requiredString("default-kind").uppercase(Locale.ROOT)),
                shared, private, ui,
                ConfiguredIcon.read(config, "$nextPath.unlock-icon"),
                ConfiguredIcon.read(config, "$nextPath.maximum-icon"),
                confirmation, sounds)
        }
    }
}
