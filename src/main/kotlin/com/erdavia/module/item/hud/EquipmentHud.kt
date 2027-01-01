package com.erdavia.module.item.hud

import com.erdavia.module.item.*
import com.erdavia.module.item.type.EquipmentCategory
import com.erdavia.module.item.type.EquipmentKind
import com.erdavia.module.item.hud.HudText.HEADER_INSET
import com.erdavia.module.item.hud.HudText.LABEL_X
import com.erdavia.module.item.hud.HudText.Face
import com.erdavia.module.item.hud.HudText.GOLD
import com.erdavia.module.item.hud.HudText.GRAY
import com.erdavia.module.item.hud.HudText.GREEN
import com.erdavia.module.item.hud.HudText.IVORY
import com.erdavia.module.item.hud.HudText.RED
import com.erdavia.module.item.hud.HudText.WIDTH
import com.erdavia.module.item.hud.HudText.plain
import com.erdavia.module.item.hud.HudText.row
import com.erdavia.module.item.hud.HudText.divider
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
    private data class HeaderIcon(val index: Int, val left: Int, val advance: Int)

    companion object {
        val skills = listOf("AGILITY", "STRENGTH", "VITALITY", "INTELLIGENCE", "DEXTERITY")
            .withIndex().associate { it.value to it.index }
        // Match the visible 20 px square, compensating for each bitmap's transparent columns.
        private val icons = mapOf(
            EquipmentKind.BOW to HeaderIcon(0, -1, 22),
            EquipmentKind.SPEAR to HeaderIcon(1, -1, 21),
            EquipmentKind.SWORD to HeaderIcon(2, -1, 21),
            EquipmentKind.WAND to HeaderIcon(3, -2, 23),
            EquipmentKind.DAGGER to HeaderIcon(4, -1, 22),
            EquipmentKind.TOTEM to HeaderIcon(5, -1, 22),
            EquipmentKind.CROSSBOW to HeaderIcon(6, -3, 24),
            EquipmentKind.HELMET to HeaderIcon(7, -1, 23),
            EquipmentKind.CHESTPLATE to HeaderIcon(8, 0, 21),
            EquipmentKind.LEGGINGS to HeaderIcon(9, -1, 21),
            EquipmentKind.BOOTS to HeaderIcon(10, -1, 22),
            EquipmentKind.NECKLACE to HeaderIcon(11, 0, 20),
            EquipmentKind.BRACELET to HeaderIcon(12, -1, 23),
            EquipmentKind.RING to HeaderIcon(13, 0, 21),
        )
        private val tiers = listOf("common", "unique", "rare", "legendary", "epic", "peerless", "crafted")
    }

    private val id = viewer.uniqueId
    private val settings = ItemModule.settings
    private val display = settings.display
    private val stats = ItemModule.rolledStats(gear, data)
    private val overall = ItemRoller.overallPercentage(stats)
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
    private val mainIcon = icons.getValue(gear.equipmentType)
    private val tier = tiers.indexOf(rarity.id.lowercase(Locale.ROOT))
    private val tint = ItemModule.hud.colors.getValue(rarity.id)

    private val titleFace = if (gear.equipmentCategory == EquipmentCategory.WEAPON) Face.WEAPON_TITLE else Face.BODY
    private val weapon = titleFace == Face.WEAPON_TITLE
    private val titles = ItemVisuals.wrap(
        plain(local(gear.name)), ItemModule.visuals, if (overall == null) WIDTH - 2 * HEADER_INSET else WIDTH - HEADER_INSET - 12 - HudText.TOTAL_WIDTH - 5, titleFace::advance,
    )

    // Only Lore contains sprites. The selected-item overlay reuses the name.
    private fun subheader() = row {
        art(mainIcon.left, mainIcon.index, mainIcon.advance, if (weapon) 0xF7FBFA else 0xF7FBFB)
        overall?.let {
            val raisedTitle = HudText.raised(tint) != tint
            total(HEADER_INSET + width(titles.last(), titleFace) + 5, it, raisedTitle, titles.size > 1)
        }
        val name = plain(local(rarity.displayName))
        val type = LanguageModule.text(id, "item.equipment-types.${gear.equipmentType.id}")
        subtitle(HEADER_INSET, name, type, tint)
        if (tier >= 0 && HEADER_INSET + width(name + " / " + type) <= WIDTH - 12) art(WIDTH - 10, 16 + tier, 10, 0xF7FBFD)
    }

    private fun baseRows() = buildList {
        gear.attackSpeed?.let { speed ->
            val speedKey = "item.hud.speeds.$speed"
            val value = LanguageModule.definition(viewer).messages[speedKey] ?: local(settings.attackSpeeds.getValue(speed))
            add(row {
                bodyIcon("attack-speed")
                val title = message("speed")
                label(LABEL_X, title)
                label(LABEL_X + 3 + width(title), value, GOLD)
            })
        }
        val byId = gear.baseStats.associateBy { it.statId }
        for ((key, metadata) in settings.baseStats) {
            val base = byId[key] ?: continue
            val title = plain(local(metadata.displayName))
            val value = if (base.maximum == base.value) base.value.toInt().toString()
                else "${base.value.toInt()}-${base.maximum.toInt()}"
            add(row {
                bodyIcon(key)
                label(LABEL_X, title)
                label(LABEL_X + 3 + width(title), value + metadata.valueSuffix, if (base.value < 0) RED else GREEN, Face.BODY)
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
            val fixed = if (stat.range.fixed) message("fixed") else null
            val value = ItemLoreRenderer.displayStatValue(stat)
            val gap = maxOf(34, width(value, Face.BODY) + 3)

            val fits = width(title) + 3 + (fixed?.let { width(it) } ?: HudText.STAT_WIDTH) + gap <= WIDTH
            if (!fits) ItemVisuals.wrap(title, ItemModule.visuals, WIDTH, Face.BODY::advance)
                .forEach { add(row { label(0, it) }) }
            add(row {
                if (fits) label(0, title)
                if (fixed != null) right(fixed, 0x606060, gap)
                else put(WIDTH - gap - HudText.STAT_WIDTH, HudText.bar(ItemRoller.percentage(stat)), HudText.STAT_WIDTH)
                right(value, IVORY)
            })
        }
    }

    val pageCount = if (description.isEmpty()) 1 else 2

    fun apply(meta: ItemMeta) {
        val page = ItemPageState.current(viewer, data, pageCount)
        val lines = mutableListOf<Component>()
        titles.drop(1).forEach { name -> lines += row { label(HEADER_INSET, name, HudText.raised(tint), titleFace) } }
        lines += subheader()
        if (page == 0) {
            val start = lines.size
            for (section in listOf(baseRows(), requirements(), statRows())) {
                if (section.isEmpty()) continue
                if (lines.size > start) lines += divider
                lines += section
            }
        } else {
            lines += row { bodyIcon("recipe"); label(LABEL_X, message("description"), GOLD) }
            description.forEach { line -> lines += row { label(0, line) } }
        }
        if (pageCount > 1 || data.rerolls != null) lines += row {
            data.rerolls?.let { label(0, LanguageModule.text(id, "item.hud.rerolls", "amount" to it), GRAY, Face.BODY) }
            pagination(page, pageCount)
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE)
        ItemModule.visuals.themes[rarity.id]?.let { meta.setTooltipStyle(it) }
        meta.displayName(HudText.title(titles.first(), tint, titleFace, HEADER_INSET))
        meta.lore(lines)
    }
}
