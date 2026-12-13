package com.erdavia.module.item.type

import com.erdavia.module.item.ItemDefinition
import com.erdavia.module.item.ItemSettings
import com.erdavia.module.item.ItemRequirementParser
import com.erdavia.module.item.MaterialItemDefinition
import com.erdavia.module.item.MaterialPropertyRange
import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredDouble
import com.erdavia.util.ConfigurationUtil.requiredSection
import com.erdavia.util.ConfigurationUtil.requiredString
import taboolib.module.configuration.Configuration
import java.util.Locale

object MaterialItemType : ItemTypeHandler {

    override val category: ItemCategory = ItemCategory.MATERIAL
    private val placeholder = Regex("\\{([a-zA-Z0-9_-]+%?)}")

    override fun load(
        config: Configuration,
        itemId: String,
        path: String,
        settings: ItemSettings,
    ): ItemDefinition {
        val common = ItemDefinitionParser.common(config, itemId, path, settings, category)
        require(config.getConfigurationSection("$path.identification") == null) {
            "material items cannot declare identification"
        }
        require(config.getConfigurationSection("$path.stats") == null) {
            "material items must use properties instead of stats"
        }
        val properties = config.requiredSection("$path.properties").getKeys(false).map { rawId ->
            val id = rawId.lowercase(Locale.ROOT)
            require(id in settings.stats) { "unknown material property '$id'" }
            val propertyPath = "$path.properties.$rawId"
            val fixed = config.requiredBoolean("$propertyPath.fixed")
            if (fixed) {
                val value = config.requiredDouble("$propertyPath.value")
                MaterialPropertyRange(id, value, value, true)
            } else {
                val first = config.requiredDouble("$propertyPath.min")
                val second = config.requiredDouble("$propertyPath.max")
                require(first <= second) { "material property '$id' min must not exceed max" }
                MaterialPropertyRange(id, first, second, false)
            }
        }
        val propertyIds = properties.map(MaterialPropertyRange::propertyId).toSet()
        val allowedCommon = setOf(
            "name", "id", "lore", "description", "category", "category-id", "type", "type-id",
            "rarity", "rarity-id", "rarity-color", "uuid", "identified", "custom-model-data",
            "properties", "requirements",
        )
        val displayTemplate = config.requiredString("$path.display-template").lowercase(Locale.ROOT)
        require(displayTemplate in settings.display.materialTemplates) {
            "unknown material display template '$displayTemplate'"
        }
        val invalidPlaceholders = (listOf(common.name) + common.description)
            .flatMap { line -> placeholder.findAll(line).map { it.groupValues[1].lowercase(Locale.ROOT) }.toList() }
            .filter { key ->
                if (key in allowedCommon) return@filter false
                val suffix = listOf("-min", "-max", "-value").firstOrNull(key::endsWith)
                    ?: return@filter true
                key.removeSuffix(suffix) !in propertyIds || suffix == "-value" &&
                    properties.first { it.propertyId == key.removeSuffix(suffix) }.fixed.not()
            }
            .distinct()
        require(invalidPlaceholders.isEmpty()) {
            "material item '$itemId' contains unsupported placeholders: ${invalidPlaceholders.joinToString()}"
        }
        return MaterialItemDefinition(
            id = common.id,
            name = common.name,
            description = common.description,
            material = common.material,
            rarity = common.rarity,
            customModelData = common.customModelData,
            generateUuid = common.generateUuid,
            requirements = ItemRequirementParser.load(config, path, settings),
            displayTemplate = displayTemplate,
            properties = properties,
        )
    }
}
