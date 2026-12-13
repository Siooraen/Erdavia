package com.erdavia.util

import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.color
import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredInt
import com.erdavia.util.ConfigurationUtil.requiredIntegerList
import com.erdavia.util.ConfigurationUtil.requiredSection
import com.erdavia.util.ConfigurationUtil.requiredString
import com.erdavia.util.ConfigurationUtil.requiredStringList
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import taboolib.module.configuration.Configuration

data class ConfiguredIcon(val material: Material, val model: Int?, val name: String, val lore: List<String>) {
    fun item(viewer: Player, vararg replacements: Pair<String, Any?>): ItemStack {
        fun render(value: String): String = color(replacements.fold(LanguageModule.resolve(viewer, value)) {
            text, (key, replacement) -> text.replace("{$key}", replacement?.toString().orEmpty())
        })
        return ItemStack(material).also { item ->
            val meta = checkNotNull(item.itemMeta)
            meta.setDisplayName(render(name))
            meta.lore = lore.flatMap { render(it).lines() }
            meta.setModelData(model)
            item.itemMeta = meta
        }
    }

    companion object {
        fun read(config: Configuration, path: String): ConfiguredIcon {
            val material = Material.matchMaterial(config.requiredString("$path.material"))
                ?: error("Unknown material at $path.material")
            require(!material.isAir && material.isItem) { "Menu icon must be a non-air item: $path" }
            val model = config.requiredInt("$path.custom-model-data")
            require(model >= 0)
            return ConfiguredIcon(material, model.takeIf { it > 0 }, config.requiredString("$path.name"),
                config.requiredStringList("$path.lore"))
        }
    }
}

data class ConfiguredButton(
    val id: String,
    val slot: Int,
    val action: String,
    val targetPage: Int?,
    val icon: ConfiguredIcon,
    val sound: UiSoundSettings,
)

data class ConfiguredChest(
    val title: String,
    val rows: Int,
    val contentSlots: List<Int>,
    val buttons: List<ConfiguredButton>,
) {
    companion object {
        fun read(config: Configuration, path: String, actions: Set<String>): ConfiguredChest {
            val rows = config.requiredInt("$path.rows")
            require(rows in 1..6)
            val slots = config.requiredIntegerList("$path.content-slots")
            require(slots.distinct().size == slots.size && slots.all { it in 0 until rows * 9 })
            val buttons = config.requiredSection("$path.buttons").getKeys(false).mapNotNull { key ->
                val p = "$path.buttons.$key"
                if (!config.requiredBoolean("$p.enabled")) return@mapNotNull null
                val action = config.requiredString("$p.action")
                require(action in actions) { "Unknown button action '$action' at $p" }
                val slot = config.requiredInt("$p.slot")
                require(slot in 0 until rows * 9 && slot !in slots) { "Button overlaps storage or is out of range: $p" }
                val page = if (action == "jump") config.requiredInt("$p.page").also { require(it > 0) } else null
                ConfiguredButton(key, slot, action, page, ConfiguredIcon.read(config, p),
                    if (config.getConfigurationSection("$p.sound") != null) UiSoundSettings.read(config, "$p.sound") else UiSoundSettings.DISABLED)
            }
            require(buttons.map { it.slot }.distinct().size == buttons.size) { "Duplicate menu button slots at $path" }
            return ConfiguredChest(config.requiredString("$path.title"), rows, slots, buttons)
        }
    }
}
