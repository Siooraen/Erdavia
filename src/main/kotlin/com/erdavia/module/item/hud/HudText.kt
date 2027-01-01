package com.erdavia.module.item.hud

import com.erdavia.module.item.ItemModule
import com.erdavia.util.CommandUtil.color
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.format.ShadowColor
import net.kyori.adventure.text.format.TextColor
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.bukkit.ChatColor

/** Widths in GUI pixels, shared by the component layout and equipment.json. */
internal object HudText {
    const val WIDTH = 128
    const val HEADER_INSET = 24 // 20 px icon + 4 px gap
    const val ICON_LEFT = -1
    const val BODY_ICON_SIZE = 7
    const val LABEL_X = ICON_LEFT + BODY_ICON_SIZE + 2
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

    // The shader reverses these masks after lifting the title 1 px and subtitle 2 px.
    // Unknown custom colours keep the vanilla baseline for the entire line.
    private fun headerTint(rgb: Int) = when (rgb) {
        0xf4f4ef, 0x97e995, 0x92caff, 0xe0a6ff, 0xffdb81, 0xff6565, 0x00aaaa,
        0xd1d1cd, 0x77d8ad, 0xffca70 -> true
        else -> false
    }

    fun raised(rgb: Int): Int = when (rgb) {
        0xffffff, GREEN, RED, GRAY -> rgb xor 0x010203
        else -> if (headerTint(rgb)) rgb xor 0x010203 else rgb
    }

    // Balance the header inset on both sides so the selected name stays centered.
    fun title(value: String, rgb: Int, face: Face, padding: Int): Component {
        val inset = shift(padding)
        return Component.empty().decoration(TextDecoration.ITALIC, false)
            .shadowColor(ShadowColor.none()).append(inset)
            .append(Component.text(value, TextColor.color(raised(rgb))).font(vanilla)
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

    fun quality(percent: Int): Component =
        Component.text("\uE160", TextColor.color(0xFE6100 + percent.coerceIn(0, 100)))
            .font(meter)
            .decoration(TextDecoration.ITALIC, false).shadowColor(ShadowColor.none())

    const val STAT_WIDTH = 19
    const val TOTAL_WIDTH = 29

    // The green channel carries the distance from the Lore row to the title.
    fun bar(percent: Int, lift: Int = 0): Component =
        Component.text(if (lift > 0) "\uE162" else "\uE161",
            TextColor.color(0xFE6200 + (lift shl 8) + percent.coerceIn(0, 100)))
            .font(compactMeter).decoration(TextDecoration.ITALIC, false).shadowColor(ShadowColor.none())

    private fun shift(px: Int) = Component.text(buildString {
        for (bit in 0..8) if (kotlin.math.abs(px) and (1 shl bit) != 0) {
            append(((if (px < 0) 0xF200 else 0xF210) + bit).toChar())
        }
    }).font(spacing)

    private val bodyIcons = Key.key("erdavia:lore_body")
    private val smallIcons = Key.key("erdavia:lore_icons")

    class Row {
        private val builder = Component.text().decoration(TextDecoration.ITALIC, false).shadowColor(ShadowColor.none())
        private var pen = 0

        fun put(x: Int, element: Component, advance: Int) {
            // Only the first glyph may overhang into the tooltip padding.
            val left = if (pen == 0) x else maxOf(pen, x)
            if (left != pen) builder.append(shift(left - pen))
            builder.append(element)
            pen = left + advance
        }

        // The shader lifts the meter onto the preceding line; keep this row's pen unchanged.
        fun total(x: Int, percent: Int, raisedTitle: Boolean, wrapped: Boolean) {
            val lift = (if (wrapped) 10 else 12) + (if (raisedTitle) 1 else 0)
            builder.append(shift(x - pen)).append(bar(percent, lift)).append(shift(pen - x - TOTAL_WIDTH))
        }

        fun art(x: Int, index: Int, advance: Int, rgb: Int = 0xffffff) {
            put(x, Component.text((0xE200 + index).toChar().toString(), TextColor.color(rgb)).font(font), advance)
        }

        private fun glyph(key: String, font: Key, rgb: Int): TextComponent {
            val visuals = ItemModule.visuals
            val glyph = visuals.icons.getValue(if (key in visuals.icons) key else visuals.defaultIcon)
            return Component.text(glyph, TextColor.color(rgb)).font(font)
        }

        fun bodyIcon(key: String) {
            val icon = glyph(key, bodyIcons, 0xffffff)
            // Agility and vitality have one transparent trailing column.
            val advance = when (icon.content()) {
                "\uE101", "\uE103" -> BODY_ICON_SIZE
                else -> BODY_ICON_SIZE + 1
            }
            put(ICON_LEFT, icon, advance)
        }

        // The check/cross marks in the requirements grid retain their own compact metrics.
        fun icon(x: Int, key: String, rgb: Int = 0xffffff) =
            put(x, glyph(key, smallIcons, rgb), 7)

        fun label(x: Int, value: String, rgb: Int = IVORY, face: Face = Face.BODY) {
            val message = legacy.deserialize(color(value)).colorIfAbsent(TextColor.color(rgb))
            val text = message.font(vanilla)
            put(x, if (face == Face.WEAPON_TITLE) text.decorate(TextDecoration.BOLD) else text, width(value, face))
        }

        fun right(value: String, rgb: Int, margin: Int = 0, face: Face = Face.BODY) =
            label(maxOf(pen + 2, WIDTH - margin - width(value, face)), value, rgb, face)

        fun subtitle(x: Int, quality: String, type: String, tint: Int) {
            val mask = if (headerTint(tint)) 0x030102 else 0
            if (quality.isEmpty()) return label(x, type, IVORY xor mask)
            label(x, quality, tint xor mask)
            if (type.isNotEmpty()) {
                val separator = x + width(quality)
                label(separator, " / ", GRAY xor mask)
                label(separator + width(" / "), type, IVORY xor mask)
            }
        }

        fun pagination(page: Int, count: Int) {
            if (count < 2) return
            repeat(count) { index ->
                art(WIDTH - 9 - (count - index) * 7, if (index == page) 45 else 46, 6)
            }
            art(WIDTH - 7, 44, 7, 0xF7FBFC)
        }

        fun build(): Component = builder.build()
    }

    val divider = row { art((WIDTH - 77) / 2, 43, 77) }

    fun row(body: Row.() -> Unit): Component = Row().apply(body).build()
}
