package com.erdavia.module.item.hud

import com.erdavia.module.item.*
import com.erdavia.module.item.type.EquipmentCategory
import com.erdavia.module.item.hud.HudText.Face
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
        private val tiers = listOf("common", "unique", "rare", "legendary", "epic", "peerless", "crafted")
        private val advances = listOf(20, 19, 19, 19, 20, 20, 19, 18, 19, 17, 19, 18, 18, 18)
        private val divider = row { art((WIDTH - 77) / 2, 43, 77) }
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
        rendered.flatMap { ItemVisuals.wrap(ItemVisuals.text(it), ItemModule.visuals, WIDTH, Face.BODY::advance) }
            .filter { plain(it).isNotBlank() }
    }

    private fun local(value: String) = LanguageModule.resolve(id, value)
    private fun message(key: String) = LanguageModule.text(id, "item.hud.$key")
    private val kind = types.indexOf(gear.equipmentType.id.lowercase(Locale.ROOT))
    private val tier = tiers.indexOf(rarity.id.lowercase(Locale.ROOT))
    private val tint = ItemModule.hud.colors.getValue(rarity.id)

    private val titleFace = if (gear.equipmentCategory == EquipmentCategory.WEAPON) Face.WEAPON_TITLE else Face.BODY
    private val weapon = titleFace == Face.WEAPON_TITLE
    private val inset = if (weapon) 24 else 21
    private val titles = ItemVisuals.wrap(
        plain(local(gear.name)), ItemModule.visuals, WIDTH - 2 * inset, titleFace::advance,
    )

    // Only Lore contains sprites. The selected-item overlay reuses the name.
    private fun subheader() = row {
        if (kind >= 0) art(if (weapon) 1 else 0, kind, advances[kind])
        val name = plain(local(rarity.displayName))
        val type = LanguageModule.text(id, "item.equipment-types.${gear.equipmentType.id}")
        val mask = if (weapon) HudText.weaponSubtitleMask(tint) else 0
        label(inset, name, tint xor mask)
        label(inset + width(name), " / ", GRAY xor mask)
        label(inset + width(name) + width(" / "), type, IVORY xor mask)
        if (tier >= 0 && inset + width(name + " / " + type) <= WIDTH - 12) art(WIDTH - 10, 16 + tier, 10)
    }

    private fun baseRows() = buildList {
        gear.attackSpeed?.let { speed ->
            val speedKey = "item.hud.speeds.$speed"
            val value = LanguageModule.definition(viewer).messages[speedKey] ?: local(settings.attackSpeeds.getValue(speed))
            add(row {
                icon(0, "attack-speed")
                val title = message("speed")
                label(9, title)
                label(12 + width(title), value, GOLD)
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
                label(9, title)
                label(12 + width(title), value + metadata.valueSuffix, if (base.value < 0) RED else GREEN, Face.BODY)
            })
        }
    }

    private fun requirements() = buildList {
        val player = PlayerModule[id]
        val req = gear.requirements
        val order = ItemModule.hud.skills
        if (order.any { (req.skillPoints[it] ?: 0) != 0 }) {
            add(row {
                order.forEachIndexed { index, skill ->
                    val dim = (req.skillPoints[skill] ?: 0) == 0
                    art(5 + 26 * index, 32 + skills.getValue(skill) + (if (dim) 5 else 0), 15)
                }
            })
            add(Component.empty())
            add(row {
                order.forEachIndexed { index, skill ->
                    val points = req.skillPoints[skill] ?: 0
                    val ok = (player?.skillPoints(skill) ?: 0) >= points
                    val value = points.toString()
                    val tint = when { points == 0 -> GRAY; ok -> GREEN; else -> RED }
                    val offset = 8
                    val x = 12 + 26 * index - (offset + width(value, Face.BODY)) / 2
                    if (points == 0) art(x, 42, 7, HudText.raised(0xffffff)) else icon(x, if (ok) "met" else "unmet", HudText.raised(0xffffff))
                    label(x + offset, value, HudText.raised(tint))
                }
            })
        }
        fun condition(title: String, value: String, ok: Boolean) {
            val caption = message(title)
            val tint = if (ok) IVORY else RED
            val fits = 14 + width(caption) + width(value, Face.BODY) <= WIDTH
            add(row {
                icon(0, if (ok) "met" else "unmet")
                label(9, caption, 0xCDC8C1)
                if (fits) right(value, tint)
            })
            if (!fits) ItemVisuals.wrap(value, ItemModule.visuals, WIDTH - 9, Face.BODY::advance)
                .forEach { add(row { right(it, tint) }) }
        }
        if (req.classes.isNotEmpty()) {
            val value = req.classes.joinToString("/") { key ->
                settings.requirements.classes[key]?.displayName?.let { plain(local(it)) } ?: key
            }
            condition("class", value, player?.playerClass?.id in req.classes)
        }
        if (req.level > 0) condition("level", req.level.toString(), (player?.level ?: 0) >= req.level)
        gear.quest?.let { condition("quest", plain(local(it.name)), viewer.hasPermission(it.permission)) }
        for ((skill, points) in req.skillPoints) {
            if (skill !in order && points != 0) add(row {
                val ok = (player?.skillPoints(skill) ?: 0) >= points
                icon(0, if (ok) "met" else "unmet")
                label(9, settings.requirements.skills[skill]?.displayName?.let(::local) ?: skill)
                right(points.toString(), if (ok) GREEN else RED)
            })
        }
    }

    private fun statRows() = buildList {
        stats.sortedBy { ItemModule.hud.statOrder.getValue(it.definition.id) }.forEach { stat ->
            val title = plain(local(stat.definition.displayName))
            val roll = if (stat.range.fixed) message("fixed") else "${ItemRoller.percentage(stat)}%"
            val value = ItemLoreRenderer.displayStatValue(stat)
            val gap = maxOf(34, width(value, Face.BODY) + 3)

            val fits = width(title) + 3 + width(roll) + gap <= WIDTH
            if (!fits) ItemVisuals.wrap(title, ItemModule.visuals, WIDTH, Face.BODY::advance)
                .forEach { add(row { label(0, it) }) }
            add(row {
                if (fits) label(0, title)
                right(roll, GRAY, gap)
                right(value, IVORY)
            })
        }
    }

    private fun qualityRows(): List<Component> {
        val q = ItemRoller.overallPercentage(stats) ?: return emptyList()
        return listOf(row {
            label(0, message("quality"), GOLD)
            put(36, HudText.quality(q, compact = true), 64)
            right("$q%", tint)
        })
    }

    // Keep each short section intact, especially the icons and their point values.
    // A separator belongs only between two sections on the same page.
    private val pageSize = (ItemModule.hud.pageSize - titles.lastIndex).coerceAtLeast(4)
    private val primary = buildList<List<Component>> {
        var page = mutableListOf<Component>()
        for (section in listOf(baseRows(), requirements(), statRows(), qualityRows())) {
            for (part in section.chunked(pageSize)) {
                if (page.isNotEmpty() && page.size + 1 + part.size > pageSize) {
                    add(page)
                    page = mutableListOf()
                }
                if (page.isNotEmpty()) page.add(divider)
                page.addAll(part)
            }
        }
        if (page.isNotEmpty() || isEmpty()) add(page)
    }
    private val details = description.chunked(pageSize - 1)
    val pageCount = primary.size + details.size

    fun apply(meta: ItemMeta) {
        val page = ItemPageState.current(viewer, data, pageCount)
        val lines = mutableListOf<Component>()
        titles.drop(1).forEach { name -> lines += row { label(inset, name, tint, titleFace) } }
        lines += subheader()
        if (page < primary.size) lines += primary[page] else {
            lines += row { icon(0, "recipe"); label(9, message("description"), GOLD) }
            details[page - primary.size].forEach { line -> lines += row { label(0, line) } }
        }
        if (pageCount > 1 || data.rerolls != null) lines += row {
            data.rerolls?.let { label(0, LanguageModule.text(id, "item.hud.rerolls", "amount" to it), GRAY, Face.BODY) }
            if (pageCount > 1) {
                val dots = minOf(pageCount, 7)
                val first = (page - dots / 2).coerceIn(0, pageCount - dots)
                repeat(dots) { index ->
                    art(WIDTH - 9 - (dots - index) * 7, if (first + index == page) 45 else 46, 6)
                }
                art(WIDTH - 7, 44, 7)
            }
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE)
        ItemModule.visuals.themes[rarity.id]?.let { meta.setTooltipStyle(it) }
        meta.displayName(HudText.title(titles.first(), tint, titleFace, inset))
        meta.lore(lines)
    }
}
