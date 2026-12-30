package com.erdavia.module.item.hud

import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.ShadowColor
import net.kyori.adventure.text.format.TextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Material
import org.bukkit.NamespacedKey
import com.erdavia.module.language.LanguageModule
import com.erdavia.util.ConfigurationUtil.requiredString
import com.erdavia.util.ConfigurationUtil.requiredStringList
import com.erdavia.util.ConfigurationUtil.requiredSection
import taboolib.module.configuration.Configuration
import org.bukkit.inventory.ItemFlag
import org.bukkit.inventory.ItemStack


/** The art font uses 1:1 bitmaps. Its last column is marked, so advance = width + 1. */
internal object RelicSample {
    private val textFont = Key.key("minecraft:default")
    private val art = Key.key("erdavia:relic")
    private val offset = Key.key("erdavia:offset")
    private const val GOLD = 0xF4CB7A
    private const val IVORY = 0xEBE7D5
    private val icons = listOf("blade","staff","attack","flame","star","drop","line")
    private val digits = "0123456789+-%/s.,"
    // Labels are appended to art/spacing components, so never inherit their font.
    private fun label(s: String, color: Int) = Component.text(s, TextColor.color(color)).font(textFont)
        .decoration(TextDecoration.ITALIC, false).shadowColor(ShadowColor.none())

    private fun move(px: Int): Component {
        require(px in -511..511)
        val code = if (px < 0) 0xF200 else 0xF210
        return Component.text(buildString {
            for (bit in 0..8) if (kotlin.math.abs(px) and (1 shl bit) != 0) append((code + bit).toChar())
        }).font(offset)
    }

    private fun glyph(id: Int, width: Int, x: Int, y: Int): Component {
        require(x in 0..255 && y in -128..127)
        return label((0xF000 + id).toChar().toString(), 0xFD0000 + (x shl 8) + y + 128)
            .font(art).append(move(-width - 1))
    }

    private fun icon(key: String, x: Int, y: Int = 0): Component {
        val id = icons.indexOf(key)
        require(id >= 0) { "Unknown icon: $key" }
        val width = when (id) { 0, 1 -> 27; 6 -> 176; else -> 11 }
        return glyph(id, width, x, y)
    }

    private fun value(s: String): Component {
        require(s.length in 1..12 && s.all { it in digits }) { "Invalid stat: $s" }
        val result = Component.text()
        s.forEachIndexed { i, char ->
            result.append(glyph(32 + digits.indexOf(char), 7, 175 - (s.length - i) * 6, 0))
        }
        return result.build()
    }

    fun create(c: Configuration, root: String, locale: String): ItemStack {
        val strings = LanguageModule.definition(locale).messages
        fun resolve(s: String) = if (s.startsWith("@lang:")) strings.getValue(s.drop(6)) else s
        fun field(k: String) = resolve(c.requiredString("$root.$k"))
        val item = ItemStack(Material.valueOf(field("material")))
        val meta = requireNotNull(item.itemMeta)
        meta.setTooltipStyle(NamespacedKey("erdavia", "relic"))
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES)
        meta.displayName(move(32).append(label(field("name"), GOLD)))
        val q = c.getInt("$root.quality", -1).also { require(it in 0..100) }
        val lines = mutableListOf(
            icon(field("icon"), 1, -10).append(move(32)).append(label(field("type"), IVORY)),
            move(90).append(HudText.quality(q)).append(move(-143)).append(label(field("quality-label"), GOLD)),
            icon("line", 0).append(move(176))
        )
        for (key in c.requiredSection("$root.stats").getKeys(false)) {
            val path = "stats.$key"
            lines += icon(field("$path.icon"), 1, -1).append(value(field("$path.value")))
                .append(move(16)).append(label(field("$path.label"), IVORY))
        }
        lines += icon("line", 0).append(move(176))
        lines += icon("star", 1, -1).append(move(16)).append(label(field("skill"), GOLD))
        lines += c.requiredStringList("$root.description").map { move(16).append(label(resolve(it), 0x9CAFC6)) }
        meta.lore(lines)
        item.itemMeta = meta
        return item
    }
}
