package com.erdavia.module.item.type

import com.erdavia.module.item.ItemDefinition
import com.erdavia.module.item.ItemSettings
import com.erdavia.util.ConfigurationUtil.optionalPositiveInt
import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredString
import com.erdavia.util.ConfigurationUtil.requiredStringList
import org.bukkit.Material
import taboolib.module.configuration.Configuration
import java.util.Locale

interface ItemTypeHandler {
    val category: ItemCategory

    fun load(
        config: Configuration,
        itemId: String,
        path: String,
        settings: ItemSettings,
    ): ItemDefinition
}

internal data class CommonItemFields(
    val id: String,
    val name: String,
    val description: List<String>,
    val material: String,
    val rarity: String,
    val customModelData: Int?,
    val generateUuid: Boolean,
)

internal object ItemDefinitionParser {

    private val itemIdPattern = Regex("[a-z0-9_-]{1,48}")

    fun common(
        config: Configuration,
        itemId: String,
        path: String,
        settings: ItemSettings,
        category: ItemCategory,
    ): CommonItemFields {
        val id = itemId.lowercase(Locale.ROOT)
        require(itemIdPattern.matches(id)) { "id '$id' must match ${itemIdPattern.pattern}" }
        require(config.get("$path.lore") == null) {
            "item '$id' uses removed path '$path.lore'; use description and a display template instead."
        }
        val material = config.requiredString("$path.material").uppercase(Locale.ROOT)
        require(Material.matchMaterial(material) != null) { "unknown material '$material'" }
        val rarity = config.requiredString("$path.rarity").uppercase(Locale.ROOT)
        require(rarity in settings.rarities) { "unknown rarity '$rarity'" }
        return CommonItemFields(
            id = id,
            name = config.requiredString("$path.name"),
            description = parseDescription(config, path, settings),
            material = material,
            rarity = rarity,
            customModelData = config.optionalPositiveInt("$path.custom-model-data"),
            generateUuid = config.get("$path.generate-uuid")?.let { config.getBoolean("$path.generate-uuid") }
                ?: category.defaultGenerateUuid,
        )
    }

    private fun parseDescription(
        config: Configuration,
        path: String,
        settings: ItemSettings,
    ): List<String> {
        val descriptionPath = "$path.description"
        val raw = config.get(descriptionPath)
        if (raw == null) return settings.description.defaultLines.takeIf { settings.description.enabled }.orEmpty()
        if (raw is Boolean) return if (raw) settings.description.defaultLines else emptyList()
        val section = config.getConfigurationSection(descriptionPath)
        if (section != null) {
            val enabled = config.requiredBoolean("$descriptionPath.enabled")
            if (!enabled) return emptyList()
            return if (config.get("$descriptionPath.lines") == null) {
                settings.description.defaultLines
            } else {
                config.requiredStringList("$descriptionPath.lines")
            }
        }
        if (raw is String) return listOf(raw)
        if (raw is List<*> && raw.all { it is String }) return raw.filterIsInstance<String>()
        error("Configuration '$descriptionPath' must be a boolean, string, list, or section.")
    }
}
