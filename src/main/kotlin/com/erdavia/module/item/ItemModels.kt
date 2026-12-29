package com.erdavia.module.item

import com.erdavia.module.item.type.EquipmentCategory
import com.erdavia.module.item.type.EquipmentKind
import com.erdavia.module.item.type.ItemCategory
import java.util.UUID

data class ItemRarity(
    val id: String,
    val displayName: String,
    val color: String,
)

data class StatDefinition(
    val id: String,
    val displayName: String,
    val color: String,
    val valueSuffix: String,
    val percentage: Boolean,
    val reverseColor: Boolean,
)

/** Display metadata for deterministic equipment attributes outside identification rolls. */
data class BaseStatDefinition(
    val id: String,
    val displayName: String,
    val color: String,
    val valueSuffix: String,
)

data class BaseStatValue(
    val statId: String,
    val value: Double,
    val maximum: Double = value,
)

data class EquipmentQuest(val name: String, val permission: String)

data class RequirementDefinition(
    val id: String,
    val displayName: String,
)

data class ItemRequirements(
    val level: Int,
    val classes: Set<String>,
    val skillPoints: Map<String, Int>,
) {
    val isEmpty: Boolean
        get() = level <= 0 && classes.isEmpty() && skillPoints.values.none { it > 0 }

    companion object {
        val EMPTY = ItemRequirements(0, emptySet(), emptyMap())
    }
}

data class StatRange(
    val statId: String,
    val minimum: Double,
    val maximum: Double,
    val fixed: Boolean,
)

data class MaterialPropertyRange(
    val propertyId: String,
    val minimum: Double,
    val maximum: Double,
    val fixed: Boolean,
)

data class ItemLorePageTemplate(
    val lore: List<String>,
)

data class IdentifiedItemTemplate(
    val id: String,
    val name: String,
    val pages: List<ItemLorePageTemplate>,
)

data class UnidentifiedItemTemplate(
    val id: String,
    val name: String,
    val material: String?,
    val customModelData: Int?,
    val pages: List<ItemLorePageTemplate>,
)

sealed interface ItemDefinition {
    val id: String
    val category: ItemCategory
    val name: String
    val description: List<String>
    val material: String
    val rarity: String
    val customModelData: Int?
    val generateUuid: Boolean
    val requirements: ItemRequirements
}

data class EquipmentItemDefinition(
    override val id: String,
    override val name: String,
    override val description: List<String>,
    override val material: String,
    override val rarity: String,
    override val customModelData: Int?,
    override val generateUuid: Boolean,
    override val requirements: ItemRequirements,
    val equipmentCategory: EquipmentCategory,
    val equipmentType: EquipmentKind,
    val attackSpeed: String?,
    val requiresIdentification: Boolean,
    val identifiedDisplay: IdentifiedItemTemplate,
    val unidentifiedDisplay: UnidentifiedItemTemplate?,
    val baseStats: List<BaseStatValue>,
    val stats: List<StatRange>,
    val quest: EquipmentQuest? = null,
) : ItemDefinition {
    override val category: ItemCategory = ItemCategory.EQUIPMENT
}

data class MaterialItemDefinition(
    override val id: String,
    override val name: String,
    override val description: List<String>,
    override val material: String,
    override val rarity: String,
    override val customModelData: Int?,
    override val generateUuid: Boolean,
    override val requirements: ItemRequirements,
    val displayTemplate: String,
    val properties: List<MaterialPropertyRange>,
) : ItemDefinition {
    override val category: ItemCategory = ItemCategory.MATERIAL
}

data class ManagedItemData(
    val schemaVersion: Int,
    val itemId: String,
    val uniqueId: UUID?,
    val identified: Boolean,
    val rerolls: Int?,
    val rolls: Map<String, Int>,
    val crafted: CraftedItemData? = null,
)

data class CraftedItemData(
    val equipmentType: EquipmentKind,
    val statRanges: List<StatRange>,
    val materialIds: List<String>,
    val requirements: ItemRequirements,
)

data class RolledStat(
    val definition: StatDefinition,
    val range: StatRange,
    val roll: Int,
    val value: Double,
)

sealed class IdentificationResult {
    data class Success(val data: ManagedItemData) : IdentificationResult()
    object NotManaged : IdentificationResult()
    object MissingDefinition : IdentificationResult()
    object NotEquipment : IdentificationResult()
    object NotRequired : IdentificationResult()
}
