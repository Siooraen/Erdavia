package com.erdavia.module.item.type

enum class ItemCategory(
    val id: String,
    val directoryName: String,
    val defaultGenerateUuid: Boolean,
) {
    EQUIPMENT("EQUIPMENT", "equipment", true),
    MATERIAL("MATERIAL", "material", false),
}

/** The public equipment families used by templates and future systems. */
enum class EquipmentCategory(val id: String) {
    WEAPON("WEAPON"),
    ARMOR("ARMOR"),
    ACCESSORY("ACCESSORY"),
}

/** Concrete equipment kinds. Every kind belongs to exactly one family. */
enum class EquipmentKind(val id: String, val category: EquipmentCategory) {
    BOW("BOW", EquipmentCategory.WEAPON),
    SPEAR("SPEAR", EquipmentCategory.WEAPON),
    SWORD("SWORD", EquipmentCategory.WEAPON),
    WAND("WAND", EquipmentCategory.WEAPON),
    DAGGER("DAGGER", EquipmentCategory.WEAPON),
    TOTEM("TOTEM", EquipmentCategory.WEAPON),
    CROSSBOW("CROSSBOW", EquipmentCategory.WEAPON),
    HELMET("HELMET", EquipmentCategory.ARMOR),
    CHESTPLATE("CHESTPLATE", EquipmentCategory.ARMOR),
    LEGGINGS("LEGGINGS", EquipmentCategory.ARMOR),
    BOOTS("BOOTS", EquipmentCategory.ARMOR),
    NECKLACE("NECKLACE", EquipmentCategory.ACCESSORY),
    BRACELET("BRACELET", EquipmentCategory.ACCESSORY),
    RING("RING", EquipmentCategory.ACCESSORY),
}
