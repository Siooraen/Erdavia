package com.erdavia.module.item.hud

import com.erdavia.module.item.ItemModule
import com.erdavia.util.CommandUtil.color
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.ShadowColor
import net.kyori.adventure.text.format.TextColor
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.bukkit.ChatColor

/** Widths in GUI pixels, shared by the component layout and equipment.json. */
internal object HudText {
    const val WIDTH = 128
    const val IVORY = 0xE6E1D3
    const val GRAY = 0xA29FA5
    const val GOLD = 0xD9BE91
    const val GREEN = 0x83DFB0
    const val RED = 0xF38B88
    private val font = Key.key("erdavia:equipment")
    private val spacing = Key.key("erdavia:offset")
    private val meter = Key.key("erdavia:quality")
    private val legacy = LegacyComponentSerializer.legacySection()

    fun tint(value: String) = legacy.deserialize(color(value) + "*").color()?.value() ?: IVORY

    fun plain(value: String) = ChatColor.stripColor(color(value)).orEmpty()

    // Minecraft default font advances, including the inter-character gap.
    private val vanilla = Key.key("minecraft:default")

    enum class Face {
        BODY, WEAPON_TITLE;

        fun advance(cp: Int): Int {
            val normal = when (cp) {
                in 0xE000..0xF8FF -> ItemModule.visuals.glyphWidth
                in 32..126 -> when (cp.toChar()) {
                    '!', 39.toChar(), ',', '.', ':', ';', 'i', '|' -> 2
                    96.toChar(), 'l' -> 3
                    ' ', '"', '(', ')', '*', 'I', '[', ']', 't', '{', '}' -> 4
                    '<', '>', 'f', 'k' -> 5
                    '@', '~' -> 7
                    else -> 6
                }
                else -> 9
            }
            return if (this == WEAPON_TITLE) normal + 1 else normal
        }
    }

    // Reserved near-colours in rendertype_text.vsh lift only these GUI glyphs one pixel.
    // Preserve custom rarity colours, even when a client disables core shaders.
    fun raised(rgb: Int): Int = when (rgb) {
        0xffffff, 0x83dfb0, 0xf38b88, 0xa29fa5, 0xf4f4ef, 0x97e995, 0x92caff, 0xe0a6ff, 0xffdb81, 0xff6565, 0x00aaaa -> rgb xor 0x010203
        else -> rgb
    }

    // Keep the entire line on one baseline when the rarity uses a custom colour.
    fun weaponSubtitleMask(tint: Int): Int = when (tint) {
        0xf4f4ef, 0x97e995, 0x92caff, 0xe0a6ff, 0xffdb81, 0xff6565, 0x00aaaa -> 0x030102
        else -> 0
    }

    // Balance the header inset on both sides so the selected name stays centered.
    fun title(value: String, rgb: Int, face: Face, padding: Int): Component {
        val inset = shift(padding)
        return Component.empty().decoration(TextDecoration.ITALIC, false)
            .shadowColor(ShadowColor.none()).append(inset)
            .append(Component.text(value, TextColor.color(if (face == Face.WEAPON_TITLE) raised(rgb) else rgb)).font(vanilla)
                .decoration(TextDecoration.BOLD, face == Face.WEAPON_TITLE))
            .append(inset)
    }

    fun width(value: String, face: Face = Face.BODY): Int {
        val s = plain(value)
        var x = 0
        var index = 0
        while (index < s.length) {
            val cp = s.codePointAt(index)
            x += face.advance(cp)
            index += Character.charCount(cp)
        }
        return x
    }

    private val compactMeter = Key.key("erdavia:lore_meter")

    fun quality(percent: Int, compact: Boolean = false): Component =
        Component.text("\uE160", TextColor.color(0xFE6100 + percent.coerceIn(0, 100)))
            .font(if (compact) compactMeter else meter)
            .decoration(TextDecoration.ITALIC, false).shadowColor(ShadowColor.none())

    private fun shift(px: Int) = Component.text(buildString {
        for (bit in 0..8) if (kotlin.math.abs(px) and (1 shl bit) != 0) {
            append(((if (px < 0) 0xF200 else 0xF210) + bit).toChar())
        }
    }).font(spacing)

    private val smallIcons = Key.key("erdavia:lore_icons")

    class Row {
        private val builder = Component.text().decoration(TextDecoration.ITALIC, false).shadowColor(ShadowColor.none())
        private var pen = 0

        fun put(x: Int, element: Component, advance: Int) {
            val left = maxOf(pen, x)
            if (left > pen) builder.append(shift(left - pen))
            builder.append(element)
            pen = left + advance
        }

        fun art(x: Int, index: Int, advance: Int, rgb: Int = 0xffffff) {
            put(x, Component.text((0xE200 + index).toChar().toString(), TextColor.color(rgb)).font(font), advance)
        }

        fun icon(x: Int, key: String, rgb: Int = 0xffffff) {
            val visuals = ItemModule.visuals
            val glyph = visuals.icons.getValue(if (key in visuals.icons) key else visuals.defaultIcon)
            put(x, Component.text(glyph, TextColor.color(rgb)).font(smallIcons), 7)
        }

        fun label(x: Int, value: String, rgb: Int = IVORY, face: Face = Face.BODY) {
            val message = legacy.deserialize(color(value)).colorIfAbsent(TextColor.color(rgb))
            val text = message.font(vanilla)
            put(x, if (face == Face.WEAPON_TITLE) text.decorate(TextDecoration.BOLD) else text, width(value, face))
        }

        fun right(value: String, rgb: Int, margin: Int = 0, face: Face = Face.BODY) =
            label(maxOf(pen + 2, WIDTH - margin - width(value, face)), value, rgb, face)

        fun build(): Component = builder.build()
    }

    fun row(body: Row.() -> Unit): Component = Row().apply(body).build()
}
