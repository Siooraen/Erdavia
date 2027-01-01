package com.erdavia.module.item.hud

import com.erdavia.util.ConfigurationUtil.requiredInt
import com.erdavia.util.ConfigurationUtil.requiredSection
import com.erdavia.util.ConfigurationUtil.requiredString
import com.erdavia.util.ConfigurationUtil.requiredStringList
import taboolib.module.configuration.Configuration

internal enum class Trade { SMITHING, WOODWORKING, ARMORING, TAILORING, JEWELCRAFTING, ALCHEMY, COOKING }
internal enum class Quality(val tint: Int) { COMMON(0xd1d1cd), FINE(0x77d8ad), SUPERIOR(0xffca70) }

internal data class Supply(
    val ingredient: Boolean,
    val quality: Quality,
    val icon: Int,
    val jobs: List<Trade>,
    val gathering: String?,
    val level: Int,
    val source: String,
    val description: List<String>,
    val durability: Int,
    val seconds: Int,
    val area: String?,
    val efficiency: Int,
    val skillOverrides: Map<String, Int>,
)

internal class CraftDisplay(c: Configuration, skills: Set<String>) {
    val order = c.requiredStringList("display.crafting.order").map(Trade::valueOf).also {
        require(it.size == Trade.entries.size && it.toSet().size == it.size)
    }
    val gathering = c.requiredStringList("display.gathering.order").also {
        require(it.size == 4 && it.toSet() == setOf("MINING", "WOODCUTTING", "HARVESTING", "FISHING"))
    }
    val columns = c.requiredInt("display.crafting.columns").also { require(it in 1..4) }
    val spacing = c.requiredInt("display.crafting.spacing").also { require(it in 0..12) }
    val gray = c.requiredString("display.crafting.name-color").removePrefix("#").toInt(16)
    val areas = listOf("above", "below", "left", "right", "adjacent", "not_adjacent", "diagonal", "all", "same_row", "same_column")
    private val icons = listOf("ore", "wood", "plant", "fish", "core", "silk")
    val supplies = c.requiredSection("items").getKeys(false).associateWith { id ->
        val p = "items.$id"
        fun number(key: String) = if (c.contains("$p.$key")) c.requiredInt("$p.$key") else 0
        val kind = c.requiredString("$p.kind")
        require(kind in setOf("MATERIAL", "INGREDIENT"))
        val jobs = c.requiredStringList("$p.trades").map(Trade::valueOf).toSet()
        require(jobs.isNotEmpty())
        val skill = if (kind == "MATERIAL") c.requiredString("$p.gathering").also { require(it in gathering) } else null
        val area = c.getString("$p.area")?.also { require(it in areas) }
        val overrides = c.getConfigurationSection("$p.skill-deltas")?.getKeys(false).orEmpty().associateWith { key ->
            require(key in skills) { "Unknown skill $key in $p.skill-deltas" }
            c.requiredInt("$p.skill-deltas.$key")
        }
        Supply(kind == "INGREDIENT", Quality.valueOf(c.requiredString("$p.quality")),
            icons.indexOf(c.requiredString("$p.icon")).also { require(it >= 0) },
            order.filter { it in jobs }, skill, c.requiredInt("$p.level").also { require(it > 0) },
            c.requiredString("$p.source"), c.getStringList("$p.description"),
            number("durability"), number("seconds"), area, number("efficiency"), overrides)
    }
}
