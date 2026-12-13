package com.erdavia.module.badge

data class BadgeDefinition(
    val id: String,
    var name: String,
    var lore: MutableList<String>,
    var rarity: String,
    var obtainMethod: String,
    var customModelData: Int?,
)

data class BadgeRarity(
    val id: String,
    val displayName: String,
    val color: String,
)
