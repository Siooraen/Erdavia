package com.erdavia.module.item.hud

import com.erdavia.module.item.EquipmentItemDefinition
import com.erdavia.module.item.ItemSettings
import com.erdavia.module.language.LanguageModule
import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredInt
import com.erdavia.util.ConfigurationUtil.requiredSection
import com.erdavia.util.ConfigurationUtil.requiredStringList
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import taboolib.module.configuration.Configuration

internal class HudSettings(config: Configuration, settings: ItemSettings) {
    private val enabled = config.requiredBoolean("enabled")
    private val requirePack = config.requiredBoolean("require-server-pack")
    val pageSize = config.requiredInt("content-lines").also { require(it in 12..24) }
    private val templates = config.requiredStringList("templates").toSet()
    private val crafted = config.requiredBoolean("crafted")
    val skills = config.requiredStringList("skills").also {
        require(it.size == 5 && it.toSet() == EquipmentHud.skills.keys) { "Invalid item-hud.yml skill order" }
    }
    val statOrder = settings.stats.keys.withIndex().associate { it.value to it.index }
    val colors = settings.rarities.mapValues { (_, tier) -> HudText.tint(tier.color) }
    private val samples = config.requiredSection("samples").getKeys(false).associateWith { id ->
        LanguageModule.languageIds().associateWith { locale ->
            RelicSample.create(config, "samples.$id", locale)
        }
    }
    val sampleIds get() = samples.keys

    fun sample(id: String, player: Player): ItemStack? =
        samples[id]?.get(LanguageModule.selected(player))?.clone()

    init {
        require("demo" in samples) { "item-hud.yml requires samples.demo" }
        if (enabled) require(skills.all { it in settings.requirements.skills }) { "Missing HUD skill in item.yml" }
    }

    fun accepts(player: Player, definition: EquipmentItemDefinition, isCrafted: Boolean): Boolean =
        enabled && (!requirePack || player.hasResourcePack()) &&
            (if (isCrafted) crafted else definition.identifiedDisplay.id in templates)
}
