package com.erdavia.module.item

import com.erdavia.module.language.LanguageModule
import java.util.UUID
import kotlin.math.roundToInt

object ItemLoreRenderer {

    private val placeholder = Regex("\\{([a-zA-Z0-9_-]+%?)}")
    private val commonPlaceholders = setOf(
        "name", "id", "lore", "description", "category", "category-id", "type", "type-id",
        "equipment-type", "equipment-type-id", "equipment-category", "equipment-category-id", "attack-speed",
        "rarity", "rarity-id", "rarity-color", "uuid",
        "identified", "rerolls", "custom-model-data", "base-stats", "all-base-stats",
        "stats", "all-stats", "properties", "requirements", "overall%",
    )

    fun renderEquipmentName(
        template: String,
        definition: EquipmentItemDefinition,
        rarity: ItemRarity,
        data: ManagedItemData,
        viewerId: UUID?,
    ): String = replaceCommon(template, definition, rarity, data, viewerId)

    fun renderEquipmentLore(
        template: List<String>,
        definition: EquipmentItemDefinition,
        rarity: ItemRarity,
        data: ManagedItemData,
        baseStatsTemplate: List<String>,
        baseStatLine: String,
        baseStatDefinitions: Map<String, BaseStatDefinition>,
        stats: List<RolledStat>,
        statsTemplate: List<String>,
        statLine: String,
        knownStatIds: Set<String>,
        viewerId: UUID?,
    ): List<String> {
        val baseStatsById = definition.baseStats.associateBy(BaseStatValue::statId)
        val statsById = stats.associateBy { it.definition.id }
        val requirements = ItemRequirementRenderer.render(definition.requirements, viewerId)
        return template.flatMap { line ->
            when {
                line.contains("{rerolls}") && data.rerolls == null -> emptyList()
                line.contains("{requirements}") -> requirements.mapNotNull { requirementLine ->
                    renderEquipmentLine(
                        line.replace("{requirements}", requirementLine),
                        definition,
                        rarity,
                        data,
                        baseStatsById,
                        baseStatDefinitions,
                        statsById,
                        knownStatIds,
                        viewerId,
                    )
                }
                line.contains("{base-stats}") -> renderEquipmentBaseStats(
                    baseStatsTemplate,
                    definition,
                    rarity,
                    data,
                    baseStatsById,
                    baseStatDefinitions,
                    baseStatLine,
                    statsById,
                    knownStatIds,
                    viewerId,
                ).mapNotNull { expanded ->
                    renderEquipmentLine(
                        line.replace("{base-stats}", expanded),
                        definition,
                        rarity,
                        data,
                        baseStatsById,
                        baseStatDefinitions,
                        statsById,
                        knownStatIds,
                        viewerId,
                    )
                }
                line.contains("{stats}") -> renderEquipmentStats(
                    statsTemplate,
                    definition,
                    rarity,
                    data,
                    baseStatsById,
                    baseStatDefinitions,
                    stats,
                    statsById,
                    knownStatIds,
                    statLine,
                    viewerId,
                ).mapNotNull { expanded ->
                    renderEquipmentLine(
                        line.replace("{stats}", expanded),
                        definition,
                        rarity,
                        data,
                        baseStatsById,
                        baseStatDefinitions,
                        statsById,
                        knownStatIds,
                        viewerId,
                    )
                }
                line.contains("{lore}") || line.contains("{description}") -> definition.description.mapNotNull { itemLine ->
                    renderEquipmentLine(
                        line.replace("{lore}", itemLine).replace("{description}", itemLine),
                        definition,
                        rarity,
                        data,
                        baseStatsById,
                        baseStatDefinitions,
                        statsById,
                        knownStatIds,
                        viewerId,
                    )
                }
                line.contains("{all-base-stats}") -> definition.baseStats.mapNotNull { baseStat ->
                    val metadata = baseStatDefinitions[baseStat.statId] ?: return@mapNotNull null
                    renderEquipmentLine(
                        line.replace("{all-base-stats}", replaceBaseStat(baseStatLine, baseStat, metadata, viewerId)),
                        definition,
                        rarity,
                        data,
                        baseStatsById,
                        baseStatDefinitions,
                        statsById,
                        knownStatIds,
                        viewerId,
                    )
                }
                line.contains("{all-stats}") -> stats.mapNotNull { stat ->
                    renderEquipmentLine(
                        line.replace("{all-stats}", replaceStat(statLine, stat, viewerId)),
                        definition,
                        rarity,
                        data,
                        baseStatsById,
                        baseStatDefinitions,
                        statsById,
                        knownStatIds,
                        viewerId,
                    )
                }
                else -> listOfNotNull(
                    renderEquipmentLine(
                        line,
                        definition,
                        rarity,
                        data,
                        baseStatsById,
                        baseStatDefinitions,
                        statsById,
                        knownStatIds,
                        viewerId,
                    ),
                )
            }
        }
    }

    fun renderMaterialName(
        template: String,
        definition: MaterialItemDefinition,
        rarity: ItemRarity,
        data: ManagedItemData,
        viewerId: UUID?,
    ): String = replaceCommon(template, definition, rarity, data, viewerId)

    fun renderMaterialLore(
        template: List<String>,
        definition: MaterialItemDefinition,
        rarity: ItemRarity,
        data: ManagedItemData,
        propertyLine: String,
        propertyDefinitions: Map<String, StatDefinition>,
        viewerId: UUID?,
    ): List<String> {
        val properties = definition.properties.associateBy(MaterialPropertyRange::propertyId)
        val requirements = ItemRequirementRenderer.render(definition.requirements, viewerId)
        return template.flatMap { line ->
            when {
                line.contains("{uuid}") && data.uniqueId == null -> emptyList()
                line.contains("{requirements}") -> requirements.mapNotNull { requirementLine ->
                    renderMaterialLine(
                        line.replace("{requirements}", requirementLine),
                        definition,
                        rarity,
                        data,
                        properties,
                        propertyDefinitions,
                        viewerId,
                    )
                }
                line.contains("{lore}") || line.contains("{description}") -> definition.description.mapNotNull { itemLine ->
                    renderMaterialLine(
                        line.replace("{lore}", itemLine).replace("{description}", itemLine),
                        definition,
                        rarity,
                        data,
                        properties,
                        propertyDefinitions,
                        viewerId,
                    )
                }
                line.contains("{properties}") -> definition.properties.mapNotNull { range ->
                    val stat = propertyDefinitions[range.propertyId] ?: return@mapNotNull null
                    val expanded = replaceMaterialProperty(propertyLine, range, stat, viewerId)
                    renderMaterialLine(
                        line.replace("{properties}", expanded),
                        definition,
                        rarity,
                        data,
                        properties,
                        propertyDefinitions,
                        viewerId,
                    )
                }
                else -> listOfNotNull(
                    renderMaterialLine(line, definition, rarity, data, properties, propertyDefinitions, viewerId),
                )
            }
        }
    }

    private fun renderEquipmentStats(
        template: List<String>,
        definition: EquipmentItemDefinition,
        rarity: ItemRarity,
        data: ManagedItemData,
        baseStatsById: Map<String, BaseStatValue>,
        baseStatDefinitions: Map<String, BaseStatDefinition>,
        stats: List<RolledStat>,
        statsById: Map<String, RolledStat>,
        knownStatIds: Set<String>,
        statLine: String,
        viewerId: UUID?,
    ): List<String> = template.flatMap { line ->
        if (line.contains("{all-stats}")) {
            stats.mapNotNull { stat ->
                renderEquipmentLine(
                    line.replace("{all-stats}", replaceStat(statLine, stat, viewerId)),
                    definition,
                    rarity,
                    data,
                    baseStatsById,
                    baseStatDefinitions,
                    statsById,
                    knownStatIds,
                    viewerId,
                )
            }
        } else {
            listOfNotNull(
                renderEquipmentLine(
                    line,
                    definition,
                    rarity,
                    data,
                    baseStatsById,
                    baseStatDefinitions,
                    statsById,
                    knownStatIds,
                    viewerId,
                ),
            )
        }
    }

    private fun renderEquipmentBaseStats(
        template: List<String>,
        definition: EquipmentItemDefinition,
        rarity: ItemRarity,
        data: ManagedItemData,
        baseStatsById: Map<String, BaseStatValue>,
        baseStatDefinitions: Map<String, BaseStatDefinition>,
        baseStatLine: String,
        statsById: Map<String, RolledStat>,
        knownStatIds: Set<String>,
        viewerId: UUID?,
    ): List<String> = template.flatMap { line ->
        if (line.contains("{all-base-stats}")) {
            definition.baseStats.mapNotNull { baseStat ->
                val metadata = baseStatDefinitions[baseStat.statId] ?: return@mapNotNull null
                renderEquipmentLine(
                    line.replace("{all-base-stats}", replaceBaseStat(baseStatLine, baseStat, metadata, viewerId)),
                    definition,
                    rarity,
                    data,
                    baseStatsById,
                    baseStatDefinitions,
                    statsById,
                    knownStatIds,
                    viewerId,
                )
            }
        } else {
            listOfNotNull(
                renderEquipmentLine(
                    line,
                    definition,
                    rarity,
                    data,
                    baseStatsById,
                    baseStatDefinitions,
                    statsById,
                    knownStatIds,
                    viewerId,
                ),
            )
        }
    }

    private fun renderEquipmentLine(
        line: String,
        definition: EquipmentItemDefinition,
        rarity: ItemRarity,
        data: ManagedItemData,
        baseStatsById: Map<String, BaseStatValue>,
        baseStatDefinitions: Map<String, BaseStatDefinition>,
        statsById: Map<String, RolledStat>,
        knownStatIds: Set<String>,
        viewerId: UUID?,
    ): String? {
        val localizedLine = LanguageModule.resolve(viewerId, line)
        if (localizedLine.contains("{uuid}") && data.uniqueId == null) return null
        if (localizedLine.contains("{attack-speed}") && definition.attackSpeed == null) return null
        if (localizedLine.contains("{overall%}") && ItemRoller.overallPercentage(statsById.values) == null) return null
        val statIds = placeholder.findAll(localizedLine)
            .mapNotNull { dynamicStatId(it.groupValues[1], knownStatIds) }
            .toSet()
        if (statIds.any { it !in statsById }) return null
        val baseStatIds = placeholder.findAll(localizedLine)
            .mapNotNull { dynamicBaseStatId(it.groupValues[1], baseStatDefinitions.keys) }
            .toSet()
        if (baseStatIds.any { it !in baseStatsById }) return null
        val common = replaceCommon(localizedLine, definition, rarity, data, viewerId)
        return placeholder.replace(common) { match ->
            val key = match.groupValues[1].lowercase()
            if (key == "overall%") return@replace "${ItemRoller.overallPercentage(statsById.values)}%"
            val baseStatId = dynamicBaseStatId(key, baseStatDefinitions.keys)
            if (baseStatId != null) {
                val baseStat = baseStatsById[baseStatId] ?: return@replace match.value
                val metadata = baseStatDefinitions[baseStatId] ?: return@replace match.value
                return@replace displayBaseStatValue(baseStat, metadata)
            }
            val statId = dynamicStatId(key, knownStatIds) ?: return@replace match.value
            val stat = statsById[statId] ?: return@replace match.value
            if (key.endsWith('%')) "${ItemRoller.percentage(stat)}%" else displayStatValue(stat)
        }
    }

    private fun renderMaterialLine(
        line: String,
        definition: MaterialItemDefinition,
        rarity: ItemRarity,
        data: ManagedItemData,
        properties: Map<String, MaterialPropertyRange>,
        propertyDefinitions: Map<String, StatDefinition>,
        viewerId: UUID?,
    ): String? {
        val localizedLine = LanguageModule.resolve(viewerId, line)
        if (localizedLine.contains("{uuid}") && data.uniqueId == null) return null
        val propertyKeys = placeholder.findAll(localizedLine).mapNotNull { match ->
            val key = match.groupValues[1].lowercase()
            val suffix = listOf("-min", "-max", "-value").firstOrNull(key::endsWith) ?: return@mapNotNull null
            key.removeSuffix(suffix) to suffix
        }.toList()
        if (propertyKeys.any { (id, suffix) -> id !in properties || suffix == "-value" && properties[id]?.fixed != true }) {
            return null
        }
        val common = replaceCommon(localizedLine, definition, rarity, data, viewerId)
        return placeholder.replace(common) { match ->
            val key = match.groupValues[1].lowercase()
            val suffix = listOf("-min", "-max", "-value").firstOrNull(key::endsWith)
                ?: return@replace match.value
            val id = key.removeSuffix(suffix)
            val range = properties[id] ?: return@replace match.value
            val stat = propertyDefinitions[id] ?: return@replace match.value
            val value = when (suffix) {
                "-min" -> range.minimum
                "-max" -> range.maximum
                else -> range.minimum
            }
            formatConfiguredValue(value, stat)
        }
    }

    private fun replaceCommon(
        line: String,
        definition: ItemDefinition,
        rarity: ItemRarity,
        data: ManagedItemData,
        viewerId: UUID?,
    ): String {
        var rendered = LanguageModule.resolve(viewerId, line)
        repeat(MAX_COMMON_PASSES) {
            if ('{' !in rendered) return rendered
            val next = replaceCommonPass(rendered, definition, rarity, data, viewerId)
            if (next == rendered) return rendered
            rendered = next
        }
        return rendered
    }

    private fun replaceCommonPass(
        line: String,
        definition: ItemDefinition,
        rarity: ItemRarity,
        data: ManagedItemData,
        viewerId: UUID?,
    ): String = placeholder.replace(line) { match ->
        when (match.groupValues[1].lowercase()) {
            "name" -> LanguageModule.resolve(viewerId, definition.name)
            "id" -> definition.id
            "category" -> LanguageModule.text(viewerId, "item.categories.${definition.category.id}")
            "category-id" -> definition.category.id
            "type", "equipment-type" -> when (definition) {
                is EquipmentItemDefinition -> LanguageModule.text(
                    viewerId,
                    "item.equipment-types.${definition.equipmentType.id}",
                )
                is MaterialItemDefinition -> LanguageModule.text(viewerId, "item.categories.${definition.category.id}")
            }
            "type-id", "equipment-type-id" -> when (definition) {
                is EquipmentItemDefinition -> definition.equipmentType.id
                is MaterialItemDefinition -> definition.category.id
            }
            "equipment-category" -> when (definition) {
                is EquipmentItemDefinition -> LanguageModule.text(
                    viewerId,
                    "item.equipment-categories.${definition.equipmentCategory.id}",
                )
                is MaterialItemDefinition -> ""
            }
            "equipment-category-id" -> (definition as? EquipmentItemDefinition)?.equipmentCategory?.id.orEmpty()
            "attack-speed" -> (definition as? EquipmentItemDefinition)?.attackSpeed
                ?.let { ItemModule.settings.attackSpeeds[it] }
                ?.let { LanguageModule.resolve(viewerId, it) }
                .orEmpty()
            "rarity" -> LanguageModule.resolve(viewerId, rarity.displayName)
            "rarity-id" -> rarity.id
            "rarity-color" -> rarity.color
            "uuid" -> data.uniqueId?.toString().orEmpty()
            "identified" -> data.identified.toString()
            "rerolls" -> data.rerolls?.toString().orEmpty()
            "custom-model-data" -> definition.customModelData?.toString().orEmpty()
            else -> match.value
        }
    }

    private fun replaceStat(template: String, stat: RolledStat, viewerId: UUID?): String =
        placeholder.replace(LanguageModule.resolve(viewerId, template)) { match ->
        when (match.groupValues[1].lowercase()) {
            "stat-id" -> stat.definition.id
            "stat-name" -> LanguageModule.resolve(viewerId, stat.definition.displayName)
            "stat-color" -> stat.definition.color
            "value" -> displayValue(stat)
            "min" -> formatConfiguredValue(stat.range.minimum, stat.definition)
            "max" -> formatConfiguredValue(stat.range.maximum, stat.definition)
            "suffix" -> stat.definition.valueSuffix
            "roll" -> ItemRoller.percentage(stat).toString()
            "roll-raw" -> stat.roll.toString()
            else -> match.value
        }
    }

    private fun replaceMaterialProperty(
        template: String,
        range: MaterialPropertyRange,
        stat: StatDefinition,
        viewerId: UUID?,
    ): String = placeholder.replace(LanguageModule.resolve(viewerId, template)) { match ->
        when (match.groupValues[1].lowercase()) {
            "property-id" -> range.propertyId
            "property-name" -> LanguageModule.resolve(viewerId, stat.displayName)
            "property-color" -> stat.color
            "min" -> formatConfiguredValue(range.minimum, stat)
            "max" -> formatConfiguredValue(range.maximum, stat)
            "value" -> if (range.fixed) formatConfiguredValue(range.minimum, stat) else
                formatConfiguredRange(range.minimum, range.maximum, stat)
            "suffix" -> stat.valueSuffix
            else -> match.value
        }
    }

    private fun replaceBaseStat(
        template: String,
        baseStat: BaseStatValue,
        definition: BaseStatDefinition,
        viewerId: UUID?,
    ): String = placeholder.replace(LanguageModule.resolve(viewerId, template)) { match ->
        when (match.groupValues[1].lowercase()) {
            "base-stat-id" -> definition.id
            "base-stat-name" -> LanguageModule.resolve(viewerId, definition.displayName)
            "base-stat-color" -> definition.color
            "value" -> formatBaseStatValue(baseStat, definition, includeSuffix = false)
            "value-raw" -> baseStat.value.toInt().toString()
            "suffix" -> definition.valueSuffix
            else -> match.value
        }
    }

    private fun displayValue(stat: RolledStat): String {
        val value = if (stat.definition.percentage) {
            (stat.value * 100).roundToInt()
        } else {
            stat.value.toInt()
        }
        return formatSignedValue(value, stat.definition, includeSuffix = false)
    }

    internal fun displayStatValue(stat: RolledStat): String {
        return displayValue(stat) + stat.definition.valueSuffix
    }

    private fun displayBaseStatValue(value: BaseStatValue, definition: BaseStatDefinition): String {
        return formatBaseStatValue(value, definition, includeSuffix = true)
    }

    private fun formatBaseStatValue(
        stat: BaseStatValue,
        definition: BaseStatDefinition,
        includeSuffix: Boolean,
    ): String {
        val integer = stat.value.toInt()
        val colors = ItemModule.settings.display.valueColors
        val color = if (integer >= 0) colors.positive else colors.negative
        val sign = if (integer >= 0) "+" else "-"
        val magnitude = if (integer < 0) -integer.toLong() else integer.toLong()
        val suffix = if (includeSuffix) definition.valueSuffix else ""
        if (stat.maximum != stat.value) return "$color$integer-${stat.maximum.toInt()}$suffix"
        return "$color$sign$magnitude$suffix"
    }

    internal fun formatConfiguredValue(value: Double, stat: StatDefinition): String {
        return formatSignedValue(value.toInt(), stat, includeSuffix = true)
    }

    /**
     * Formats both endpoints independently. This is deliberately not a plain
     * string interpolation: each endpoint must retain its own sign, suffix and
     * reverse-color semantics, while the separator inherits the first endpoint's
     * value color just like Minecraft item Lore range displays.
     */
    internal fun formatConfiguredRange(
        minimum: Double,
        maximum: Double,
        stat: StatDefinition,
    ): String {
        val first = formatConfiguredValue(minimum, stat)
        val second = formatConfiguredValue(maximum, stat)
        return "$first - $second"
    }

    private fun formatSignedValue(value: Int, stat: StatDefinition, includeSuffix: Boolean): String {
        val nonNegative = value >= 0
        val usePositiveColor = if (stat.reverseColor) !nonNegative else nonNegative
        val colors = ItemModule.settings.display.valueColors
        val color = if (usePositiveColor) colors.positive else colors.negative
        val sign = if (nonNegative) "+" else "-"
        val magnitude = if (value < 0) -value.toLong() else value.toLong()
        val suffix = if (includeSuffix) stat.valueSuffix else ""
        return "$color$sign$magnitude$suffix"
    }

    private fun dynamicStatId(keyValue: String, knownStatIds: Set<String>): String? {
        val key = keyValue.lowercase()
        if (key in commonPlaceholders) return null
        return key.removeSuffix("%").takeIf { it in knownStatIds }
    }

    private fun dynamicBaseStatId(keyValue: String, knownBaseStatIds: Set<String>): String? {
        val key = keyValue.lowercase()
        if (!key.startsWith("base-") || key in commonPlaceholders) return null
        return key.removePrefix("base-").takeIf { it in knownBaseStatIds }
    }

    private const val MAX_COMMON_PASSES = 4
}
