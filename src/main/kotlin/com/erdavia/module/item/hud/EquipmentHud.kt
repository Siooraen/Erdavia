package com.erdavia.module.item.hud

import com.erdavia.module.item.*
import com.erdavia.module.item.hud.HudText.GOLD
import com.erdavia.module.item.hud.HudText.GRAY
import com.erdavia.module.item.hud.HudText.GREEN
import com.erdavia.module.item.hud.HudText.IVORY
import com.erdavia.module.item.hud.HudText.RED
import com.erdavia.module.item.hud.HudText.WIDTH
import com.erdavia.module.item.hud.HudText.plain
import com.erdavia.module.item.hud.HudText.row
import com.erdavia.module.item.hud.HudText.width
import com.erdavia.module.language.LanguageModule
import com.erdavia.module.player.PlayerModule
import net.kyori.adventure.text.Component
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemFlag
import org.bukkit.inventory.meta.ItemMeta
import java.util.Locale

/** Constructed only for the packet copy. No Bukkit item, player or page is cached here. */
internal class EquipmentHud(
    private val viewer: Player,
    private val gear: EquipmentItemDefinition,
    private val rarity: ItemRarity,
    private val data: ManagedItemData,
) {
    companion object {
        val skills = listOf("AGILITY", "STRENGTH", "VITALITY", "INTELLIGENCE", "DEXTERITY")
            .withIndex().associate { it.value to it.index }
        private val types = "bow spear sword wand dagger totem crossbow helmet chestplate leggings boots necklace bracelet ring".split(' ')
        private val tiers = listOf("common", "unique", "rare", "legendary", "fabled", "mythic", "crafted")
        private val advances = listOf(33, 33, 33, 31, 33, 33, 33, 31, 33, 29, 33, 31, 31, 31)
        private val divider = row { art(23, 43, 124) }
    }

    private val id = viewer.uniqueId
    private val settings = ItemModule.settings
    private val display = settings.display
    private val stats = ItemModule.rolledStats(gear, data)
    private val description = if (gear.description.isEmpty()) emptyList() else {
        val rendered = ItemLoreRenderer.renderEquipmentLore(
            listOf("{description}"), gear, rarity, data, display.baseStatsLore, display.baseStatLine,
            settings.baseStats, stats, display.statsLore, display.statLine, settings.stats.keys, id,
        )
        rendered.flatMap { ItemVisuals.wrap(ItemVisuals.text(it), ItemModule.visuals, WIDTH) }
            .filter { plain(it).isNotBlank() }
    }

    private fun local(value: String) = LanguageModule.resolve(id, value)
    private fun message(key: String) = LanguageModule.text(id, "item.hud.$key")
    private val kind = types.indexOf(gear.equipmentType.id.lowercase(Locale.ROOT))
    private val tier = tiers.indexOf(rarity.id.lowercase(Locale.ROOT))
    private val tint = ItemModule.hud.colors.getValue(rarity.id)

    private fun header() = row {
        if (kind >= 0) art(0, kind, advances[kind])
        label(35, plain(local(gear.name)), tint)
        if (tier >= 0) art(WIDTH - 12, 16 + tier, 12)
    }

    private fun subheader() = row {
        val name = plain(local(rarity.displayName))
        label(35, name, tint)
        label(35 + width(name), " / ", GRAY)
        label(35 + width(name) + width(" / "), LanguageModule.text(id, "item.equipment-types.${gear.equipmentType.id}"))
    }

    private fun baseRows() = buildList {
        gear.attackSpeed?.let { speed ->
            val speedKey = "item.hud.speeds.$speed"
            val value = LanguageModule.definition(viewer).messages[speedKey] ?: local(settings.attackSpeeds.getValue(speed))
            add(row {
                icon(0, "attack-speed")
                val title = message("speed")
                label(11, title)
                label(15 + width(title), value, GOLD)
            })
        }
        val byId = gear.baseStats.associateBy { it.statId }
        for ((key, metadata) in settings.baseStats) {
            val base = byId[key] ?: continue
            val title = plain(local(metadata.displayName))
            val value = if (base.maximum == base.value) base.value.toInt().toString()
                else "${base.value.toInt()}-${base.maximum.toInt()}"
            add(row {
                icon(0, key)
                label(11, title)
                label(15 + width(title), value + metadata.valueSuffix, if (base.value < 0) RED else GREEN)
            })
        }
    }

    private fun requirements() = buildList {
        val player = PlayerModule[id]
        val req = gear.requirements
        val order = ItemModule.hud.skills
        add(row {
            order.forEachIndexed { index, skill ->
                val dim = (req.skillPoints[skill] ?: 0) == 0
                art(5 + 34 * index, 32 + skills.getValue(skill) + (if (dim) 5 else 0), 23)
            }
        })
        add(Component.empty())
        add(row {
            order.forEachIndexed { index, skill ->
                val points = req.skillPoints[skill] ?: 0
                val ok = (player?.skillPoints(skill) ?: 0) >= points
                val value = points.toString()
                val x = 16 + 34 * index - (10 + width(value)) / 2
                if (points == 0) art(x, 42, 9) else icon(x, if (ok) "met" else "unmet")
                label(x + 11, value, when { points == 0 -> GRAY; ok -> GREEN; else -> RED })
            }
        })
        fun condition(title: String, value: String, ok: Boolean) = row {
            icon(0, if (ok) "met" else "unmet")
            label(11, message(title), 0xCDC8C1)
            right(value, if (ok) IVORY else RED)
        }
        if (req.classes.isNotEmpty()) {
            val value = req.classes.joinToString("/") { key ->
                settings.requirements.classes[key]?.displayName?.let { plain(local(it)) } ?: key
            }
            add(condition("class", value, player?.playerClass?.id in req.classes))
        }
        if (req.level > 0) add(condition("level", req.level.toString(), (player?.level ?: 0) >= req.level))
        gear.quest?.let { add(condition("quest", plain(local(it.name)), viewer.hasPermission(it.permission))) }
        for ((skill, points) in req.skillPoints) {
            if (skill !in order) add(row {
                val ok = (player?.skillPoints(skill) ?: 0) >= points
                icon(0, if (ok) "met" else "unmet")
                label(11, settings.requirements.skills[skill]?.displayName?.let(::local) ?: skill)
                right(points.toString(), if (ok) GREEN else RED)
            })
        }
    }

    private fun summary() = buildList {
        addAll(baseRows())
        if (isNotEmpty()) add(divider)
        addAll(requirements())
        if (stats.isNotEmpty()) add(divider)
        stats.sortedBy { ItemModule.hud.statOrder.getValue(it.definition.id) }.forEach { stat ->
            add(row {
                label(0, plain(local(stat.definition.displayName)))
                right(if (stat.range.fixed) message("fixed") else "${ItemRoller.percentage(stat)}%", GRAY, 40)
                right(ItemLoreRenderer.displayStatValue(stat), IVORY)
            })
        }
        ItemRoller.overallPercentage(stats)?.let { q ->
            add(divider)
            add(row {
                label(0, message("quality"), GOLD)
                put(46, HudText.quality(q), 85)
                right("$q%", tint)
            })
        }
    }

    private val pageSize = ItemModule.hud.pageSize
    private val primary = summary().chunked(pageSize)
    private val details = description.chunked(pageSize - 1)
    val pageCount = primary.size + details.size

    fun apply(meta: ItemMeta) {
        val page = ItemPageState.current(viewer, data, pageCount)
        val lines = mutableListOf(subheader(), Component.empty())
        if (page < primary.size) lines += primary[page] else {
            lines += row { icon(0, "recipe"); label(11, message("description"), GOLD) }
            details[page - primary.size].forEach { line -> lines += row { label(0, line) } }
        }
        if (pageCount > 1 || data.rerolls != null) lines += row {
            data.rerolls?.let { label(0, LanguageModule.text(id, "item.hud.rerolls", "amount" to it), GRAY) }
            if (pageCount > 1) {
                if (pageCount <= 4) repeat(pageCount) { art(WIDTH - 48 - (pageCount - it) * 7, if (page == it) 45 else 46, 6) }
                right("${page + 1} / $pageCount", tint, 16)
                art(WIDTH - 10, 44, 10)
            }
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE)
        ItemModule.visuals.themes[rarity.id]?.let { meta.setTooltipStyle(it) }
        meta.displayName(header())
        meta.lore(lines)
    }
}
