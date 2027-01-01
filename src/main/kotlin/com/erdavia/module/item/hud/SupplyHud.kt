package com.erdavia.module.item.hud

import com.erdavia.module.item.*
import com.erdavia.module.item.hud.HudText.Face
import com.erdavia.module.item.hud.HudText.plain
import com.erdavia.module.item.hud.HudText.width
import com.erdavia.module.item.hud.HudText.row
import com.erdavia.module.item.hud.HudText.divider
import com.erdavia.module.item.hud.HudText.WIDTH
import com.erdavia.module.item.hud.HudText.HEADER_INSET
import com.erdavia.module.item.hud.HudText.BODY_ICON_SIZE
import com.erdavia.module.item.hud.HudText.ICON_LEFT
import com.erdavia.module.item.hud.HudText.LABEL_X
import com.erdavia.module.item.hud.HudText.GRAY
import com.erdavia.module.item.hud.HudText.GREEN
import com.erdavia.module.item.hud.HudText.RED
import com.erdavia.module.item.hud.HudText.GOLD
import com.erdavia.module.item.hud.HudText.IVORY
import com.erdavia.module.language.LanguageModule
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextColor
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemFlag
import org.bukkit.inventory.meta.ItemMeta

/** Projects the two display pages on a packet copy. Never changes crafting inputs. */
internal class SupplyHud(
    private val player: Player,
    private val item: MaterialItemDefinition,
    private val data: ManagedItemData,
    private val rarity: ItemRarity,
    private val style: Supply,
) {
    private val layout = ItemModule.craftDisplay
    private val lines = mutableListOf<Component>()
    private fun msg(key: String) = LanguageModule.text(player.uniqueId, "supply.$key")
    private fun local(value: String) = plain(LanguageModule.resolve(player.uniqueId, value))
    private fun wrap(text: String, limit: Int = WIDTH) =
        ItemVisuals.wrap(text, ItemModule.visuals, limit, Face.BODY::advance)

    private fun HudText.Row.sprite(x: Int, index: Int, advance: Int) =
        put(x, sprites[index], advance)

    private fun pair(name: String, value: String, color: Int) {
        if (width(value) > WIDTH - 24) {
            wrap(name).forEach { lines += row { label(0, it) } }
            lines += row { right(value, color) }
            return
        }
        val parts = wrap(name, WIDTH - width(value) - 3)
        parts.dropLast(1).forEach { lines += row { label(0, it) } }
        lines += row { label(0, parts.lastOrNull() ?: name); right(value, color) }
    }

    private fun trades() {
        lines += row { label(0, msg("jobs"), layout.gray) }
        var cells = HudText.Row()
        var x = 0
        var count = 0
        for (job in style.jobs) {
            val name = msg(job.name)
            val size = LABEL_X + width(name)
            if (count == layout.columns || x + size > WIDTH) {
                lines += cells.build()
                cells = HudText.Row()
                count = 0
                x = 0
            }
            // Bitmap advances depend on the last non-empty column, not the canvas width.
            val advance = when (job) {
                Trade.SMITHING -> BODY_ICON_SIZE - 1
                Trade.TAILORING, Trade.JEWELCRAFTING -> BODY_ICON_SIZE
                else -> BODY_ICON_SIZE + 1
            }
            val left = x + ICON_LEFT - if (job == Trade.TAILORING) 1 else 0
            cells.sprite(left, job.ordinal, advance)
            cells.label(x + LABEL_X, name, layout.gray)
            x += size + layout.spacing
            count++
        }
        lines += cells.build()
        lines += divider
        pair(msg(style.gathering ?: "crafting"), "Lv." + style.level, GREEN)
    }

    private fun details() {
        var groups = 0
        fun section() {
            lines += if (groups++ == 0) divider else Component.empty()
        }
        if (style.durability != 0 || style.seconds != 0) {
            section()
            fun change(key: String, delta: Int, unit: String) {
                if (delta != 0) pair(msg(key), signed(delta) + unit, if (delta > 0) GREEN else RED)
            }
            change("durability", style.durability, "")
            change("duration", style.seconds, "s")
        }
        val points = (item.requirements.skillPoints + style.skillOverrides).filterValues { it != 0 }
        if (points.isNotEmpty()) {
            section()
            for ((skill, delta) in points) {
                val name = local(ItemModule.settings.requirements.skills.getValue(skill).displayName)
                pair(msg("requirement").replace("%skill%", name), signed(delta), if (delta > 0) RED else GREEN)
            }
        }
        if (item.properties.isNotEmpty()) {
            section()
            for (prop in item.properties) {
                val stat = ItemModule.settings.stats.getValue(prop.propertyId)
                val value = if (prop.fixed) ItemLoreRenderer.formatConfiguredValue(prop.minimum, stat)
                    else ItemLoreRenderer.formatConfiguredRange(prop.minimum, prop.maximum, stat)
                pair(local(stat.displayName), value, IVORY)
            }
        }
        style.area?.let { direction ->
            lines += divider
            val index = layout.areas.indexOf(direction)
            val amount = signed(style.efficiency) + "%"
            val text = wrap(msg(direction), WIDTH - 22 - width(amount))
            lines += row {
                sprite(0, 40 + index * 6 + (if (direction == "left") 3 else 2), 12)
                label(16, text.first())
                right(amount, if (style.efficiency > 0) GREEN else RED)
            }
            text.drop(1).forEach { lines += row { label(16, it) } }
        }
    }

    fun apply(meta: ItemMeta) {
        val page = ItemPageState.current(player, data, 2)
        val tier = style.quality
        val title = plain(ItemLoreRenderer.renderMaterialName("{name}", item, rarity, data, player.uniqueId))
        // Stars are drawn from the first Lore row so the hotbar name remains text-only.
        val titles = wrap(title, STAR_X - HEADER_INSET - 3)
        meta.displayName(HudText.title(titles.first(), tier.tint, Face.BODY, HEADER_INSET))
        titles.drop(1).forEachIndexed { index, line ->
            lines += row {
                label(HEADER_INSET, line, HudText.raised(tier.tint))
                if (index == 0) sprite(STAR_X, 10 + tier.ordinal, 32)
            }
        }
        val quality = msg(tier.name)
        val kind = msg(if (style.ingredient) "ingredient" else "material")
        val compact = width("$quality / $kind") <= (if (titles.size == 1) STAR_X - 3 else WIDTH) - HEADER_INSET
        lines += row {
            sprite(0, 20 + tier.ordinal * 6 + style.icon, 21)
            subtitle(HEADER_INSET, quality, if (compact) kind else "", tier.tint)
            if (titles.size == 1) sprite(STAR_X, 10 + tier.ordinal, 32)
        }
        if (!compact) lines += row { subtitle(HEADER_INSET, "", kind, tier.tint) }
        if (page == 0) {
            trades()
            if (style.ingredient) details()
        } else {
            lines += row { label(0, msg("source"), GOLD) }
            wrap(local(style.source)).forEach { lines += row { label(0, it) } }
            if (style.ingredient && style.description.isNotEmpty()) {
                lines += divider
                style.description.flatMap { wrap(local(it)) }.forEach { lines += row { label(0, it, GRAY) } }
            }
        }
        lines += row { pagination(page, 2) }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE)
        meta.setTooltipStyle(NamespacedKey.fromString("erdavia:craft_" + tier.name.lowercase()))
        meta.lore(lines)
    }

    companion object {
        private const val STAR_X = WIDTH - 31
        private val font = Key.key("erdavia:craft")
        // Lore inherits dark purple. White preserves the RGB of each bitmap glyph.
        private val sprites = List(100) {
            val rgb = if (it in 10..12) 0xF7FBF9 else 0xFFFFFF // lift stars to the title
            Component.text((0xe700 + it).toChar().toString(), TextColor.color(rgb)).font(font)
        }
        private fun signed(value: Int) = if (value > 0) "+$value" else value.toString()
    }
}
