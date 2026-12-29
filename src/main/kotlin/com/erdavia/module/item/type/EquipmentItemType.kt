package com.erdavia.module.item.type

import com.erdavia.module.item.EquipmentItemDefinition
import com.erdavia.module.item.EquipmentQuest
import com.erdavia.module.item.BaseStatValue
import com.erdavia.module.item.IdentifiedItemTemplate
import com.erdavia.module.item.ItemDefinition
import com.erdavia.module.item.ItemSettings
import com.erdavia.module.item.ItemRequirementParser
import com.erdavia.module.item.StatRange
import com.erdavia.module.item.UnidentifiedItemTemplate
import com.erdavia.module.item.ItemLorePageTemplate
import com.erdavia.module.item.type.EquipmentCategory
import com.erdavia.util.ConfigurationUtil.optionalPositiveInt
import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredDouble
import com.erdavia.util.ConfigurationUtil.requiredMapList
import com.erdavia.util.ConfigurationUtil.requiredString
import org.bukkit.Material
import com.erdavia.util.ConfigurationUtil.requiredSection
import taboolib.module.configuration.Configuration
import java.util.Locale

object EquipmentItemType : ItemTypeHandler {

    override val category: ItemCategory = ItemCategory.EQUIPMENT

    override fun load(
        config: Configuration,
        itemId: String,
        path: String,
        settings: ItemSettings,
    ): ItemDefinition {
        val common = ItemDefinitionParser.common(config, itemId, path, settings, category)
        val kindId = config.requiredString("$path.equipment.type")
            .uppercase(Locale.ROOT)
        val kind = EquipmentKind.entries.firstOrNull { it.id == kindId }
            ?: error("unknown equipment-type '$kindId'")
        val configuredCategory = config.getString("$path.equipment.category")?.uppercase(Locale.ROOT)
            ?.let { value -> EquipmentCategory.entries.firstOrNull { it.id == value } }
        require(configuredCategory == null || configuredCategory == kind.category) {
            "equipment item '$itemId' category does not match equipment type '$kindId'."
        }
        val requiresIdentification = config.requiredBoolean("$path.requires-identification")
        val displayTemplate = config.getString("$path.display-template")?.lowercase(Locale.ROOT)
            ?: "default"
        val identified = if (requiresIdentification) {
            resolveIdentified(config, path, common, settings, true)
        } else {
            settings.display.identifiedTemplates[displayTemplate]
                ?: error("unknown identified template '$displayTemplate'")
        }
        val attackSpeed = if (kind.category == EquipmentCategory.WEAPON) {
            val id = (config.getString("$path.attack-speed")
                ?: config.getString("$path.equipment.attack-speed")
                ?: "NORMAL").uppercase(Locale.ROOT)
            require(id in settings.attackSpeeds) { "unknown attack speed '$id'" }
            id
        } else {
            null
        }
        return EquipmentItemDefinition(
            id = common.id,
            name = common.name,
            description = common.description,
            material = common.material,
            rarity = common.rarity,
            customModelData = common.customModelData,
            generateUuid = common.generateUuid,
            requirements = ItemRequirementParser.load(config, path, settings),
            equipmentCategory = kind.category,
            equipmentType = kind,
            attackSpeed = attackSpeed,
            requiresIdentification = requiresIdentification,
            identifiedDisplay = identified,
            unidentifiedDisplay = if (requiresIdentification) {
                resolveUnidentified(config, path, common.id, settings)
            } else {
                null
            },
            baseStats = loadBaseStats(config, path, settings),
            stats = loadStats(config, path, settings),
            quest = if (config.contains("$path.requirements.quest")) EquipmentQuest(
                config.requiredString("$path.requirements.quest.name").also { require(it.isNotBlank()) },
                config.requiredString("$path.requirements.quest.permission").also { require(it.isNotBlank()) },
            ) else null,
        )
    }

    private fun resolveIdentified(
        config: Configuration,
        itemPath: String,
        common: CommonItemFields,
        settings: ItemSettings,
        requiresIdentification: Boolean,
    ): IdentifiedItemTemplate {
        if (!requiresIdentification) {
            return settings.display.identifiedTemplates["default"]
                ?: error("item.yml must define templates.identified.default")
        }
        val path = "$itemPath.identification.identified"
        if (config.requiredBoolean("$path.override")) {
            return IdentifiedItemTemplate(
                id = "override:${common.id}",
                name = config.requiredString("$path.name"),
                pages = loadOverridePages(config, path),
            )
        }
        val templateId = config.requiredString("$path.template").lowercase(Locale.ROOT)
        return settings.display.identifiedTemplates[templateId]
            ?: error("unknown identified template '$templateId'")
    }

    private fun resolveUnidentified(
        config: Configuration,
        itemPath: String,
        itemId: String,
        settings: ItemSettings,
    ): UnidentifiedItemTemplate {
        val path = "$itemPath.identification.unidentified"
        if (config.requiredBoolean("$path.override")) {
            val materialName = config.requiredString("$path.material").uppercase(Locale.ROOT)
            val material = materialName.takeUnless { it == "SOURCE" }
            require(material == null || Material.matchMaterial(material) != null) {
                "unknown unidentified material '$materialName'"
            }
            return UnidentifiedItemTemplate(
                id = "override:$itemId",
                name = config.requiredString("$path.name"),
                material = material,
                customModelData = config.optionalPositiveInt("$path.custom-model-data"),
                pages = loadOverridePages(config, path),
            )
        }
        val templateId = config.requiredString("$path.template").lowercase(Locale.ROOT)
        return settings.display.unidentifiedTemplates[templateId]
            ?: error("unknown unidentified template '$templateId'")
    }

    private fun loadOverridePages(config: Configuration, path: String): List<ItemLorePageTemplate> {
        val pagePath = "$path.pages"
        return config.requiredMapList(pagePath).mapIndexed { index, page ->
            val lines = page["lore"]
            require(lines is List<*> && lines.all { it is String }) {
                "Configuration '$pagePath[$index].lore' must be a list of strings."
            }
            ItemLorePageTemplate(lines.filterIsInstance<String>())
        }.also { require(it.isNotEmpty()) { "Configuration '$pagePath' must not be empty." } }
    }

    private fun loadBaseStats(
        config: Configuration,
        itemPath: String,
        settings: ItemSettings,
    ): List<BaseStatValue> {
        return config.requiredSection("$itemPath.base-stats").getKeys(false).map { rawId ->
            val id = rawId.lowercase(Locale.ROOT)
            require(id in settings.baseStats) { "unknown equipment base stat '$id'" }
            val path = "$itemPath.base-stats.$rawId"
            if (config.getConfigurationSection(path) == null) BaseStatValue(id, config.requiredDouble(path))
            else {
                val min = config.requiredDouble("$path.min")
                val max = config.requiredDouble("$path.max")
                require(min <= max) { "$path.min must not exceed max" }
                BaseStatValue(id, min, max)
            }
        }
    }

    private fun loadStats(config: Configuration, itemPath: String, settings: ItemSettings): List<StatRange> {
        return config.requiredSection("$itemPath.stats").getKeys(false).map { rawId ->
            val id = rawId.lowercase(Locale.ROOT)
            require(id in settings.stats) { "unknown stat '$id'" }
            val path = "$itemPath.stats.$rawId"
            val fixed = config.requiredBoolean("$path.fixed")
            if (fixed) {
                val value = config.requiredDouble("$path.value")
                StatRange(id, value, value, true)
            } else {
                val first = config.requiredDouble("$path.min")
                val second = config.requiredDouble("$path.max")
                require(first <= second) { "stat '$id' min must not exceed max" }
                StatRange(id, first, second, false)
            }
        }
    }
}
