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
    const val WIDTH = 168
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

    fun width(value: String): Int {
        val config = ItemModule.visuals
        val s = plain(value)
        var x = 0
        var index = 0
        while (index < s.length) {
            val cp = s.codePointAt(index)
            x += when (cp) {
                in 32..126 -> config.asciiWidths[cp - 32]
                in 0xE000..0xF8FF -> config.glyphWidth
                else -> config.unicodeWidth
            }
            index += Character.charCount(cp)
        }
        return x
    }

    fun quality(percent: Int): Component = Component.text("\uE160", TextColor.color(0xFE6100 + percent.coerceIn(0, 100)))
        .font(meter).decoration(TextDecoration.ITALIC, false).shadowColor(ShadowColor.none())

    private fun shift(px: Int) = Component.text(buildString {
        for (bit in 0..8) if (kotlin.math.abs(px) and (1 shl bit) != 0) {
            append(((if (px < 0) 0xF200 else 0xF210) + bit).toChar())
        }
    }).font(spacing)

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

        fun icon(x: Int, key: String) {
            val visuals = ItemModule.visuals
            val glyph = visuals.icons.getValue(if (key in visuals.icons) key else visuals.defaultIcon)
            put(x, Component.text(glyph, TextColor.color(0xffffff)), visuals.glyphWidth)
        }

        fun label(x: Int, value: String, rgb: Int = IVORY) {
            val message = legacy.deserialize(color(value)).colorIfAbsent(TextColor.color(rgb))
            put(x, message, width(value))
        }

        fun right(value: String, rgb: Int, margin: Int = 0) =
            label(maxOf(pen + 2, WIDTH - margin - width(value)), value, rgb)

        fun build(): Component = builder.build()
    }

    fun row(body: Row.() -> Unit): Component = Row().apply(body).build()
}
