package com.erdavia.module.item

import com.erdavia.module.item.type.EquipmentCategory
import com.erdavia.module.item.type.EquipmentKind
import com.erdavia.module.item.type.ItemCategory

enum class ItemAdminTextTarget {
    COMMON,
    IDENTIFIED,
    UNIDENTIFIED,
}

enum class ItemAdminDisplayTarget {
    IDENTIFIED,
    UNIDENTIFIED,
}

enum class ItemAdminRangeTarget(val node: String) {
    STATS("stats"),
    PROPERTIES("properties"),
}

data class ItemAdminDisplaySnapshot(
    val override: Boolean,
    val template: String?,
    val name: String?,
    val pages: List<List<String>>,
    val material: String?,
    val customModelData: Int?,
)

data class ItemAdminRangeSnapshot(
    val id: String,
    val fixed: Boolean,
    val value: Double?,
    val minimum: Double?,
    val maximum: Double?,
)

data class ItemAdminBaseStatSnapshot(
    val id: String,
    val value: Double,
    val maximum: Double,
)

data class ItemAdminRequirementSnapshot(
    val level: Int,
    val classes: Set<String>,
    val skillPoints: Map<String, Int>,
)

data class ItemAdminItemSnapshot(
    val id: String,
    val category: ItemCategory,
    val language: String,
    val name: String,
    val description: List<String>,
    val descriptionConfigured: Boolean,
    val descriptionEnabled: Boolean,
    val material: String,
    val rarity: String,
    val customModelData: Int?,
    val generateUuid: Boolean,
    val materialDisplayTemplate: String?,
    val equipmentCategory: EquipmentCategory?,
    val equipmentType: EquipmentKind?,
    val attackSpeed: String?,
    val requiresIdentification: Boolean,
    val identified: ItemAdminDisplaySnapshot?,
    val unidentified: ItemAdminDisplaySnapshot?,
    val baseStats: List<ItemAdminBaseStatSnapshot>,
    val requirements: ItemAdminRequirementSnapshot,
    val ranges: List<ItemAdminRangeSnapshot>,
)
