package com.erdavia.module.item

import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.color
import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredInt
import com.erdavia.util.ConfigurationUtil.requiredSection
import com.erdavia.util.ConfigurationUtil.requiredString
import org.bukkit.ChatColor
import org.bukkit.NamespacedKey
import org.bukkit.inventory.meta.ItemMeta
import taboolib.module.configuration.Configuration
import java.util.Locale
import java.util.UUID

/** Resource keys and typography belong to presentation, never to serialized item data. */
data class ItemVisualSettings(
    val enabled: Boolean,
    val themes: Map<String, NamespacedKey>,
    val icons: Map<String, String>,
    val textFallbacks: Map<String, String>,
    val defaultIcon: String,
    val maximumWidth: Int,
    val maximumLines: Int,
    val asciiWidths: List<Int>,
    val unicodeWidth: Int,
    val glyphWidth: Int,
    val footer: String,
) {
    companion object {
        fun from(config: Configuration): ItemVisualSettings {
            val icons = config.requiredSection("icons").getKeys(false).associateWith { key ->
                config.requiredString("icons.$key").also { glyph ->
                    require(glyph.length == 1 && glyph[0].code in 0xE000..0xF8FF) {
                        "item-visuals.yml icons.$key must be a private-use glyph."
                    }
                }
            }
            val fallbacks = icons.keys.associateWith { config.requiredString("text-fallbacks.$it") }
            val defaultIcon = config.requiredString("default-icon").also { require(it in icons) }
            val themes = config.requiredSection("themes").getKeys(false).associate { key ->
                key.uppercase(Locale.ROOT) to requireNotNull(NamespacedKey.fromString(config.requiredString("themes.$key"))) {
                    "Invalid tooltip style for $key."
                }
            }
            val widths = config.getIntegerList("layout.ascii-widths")
            require(widths.size == 95 && widths.all { it in 1..16 }) { "Expected widths for ASCII 32..126." }
            return ItemVisualSettings(
                config.requiredBoolean("enabled"), themes, icons, fallbacks, defaultIcon,
                config.requiredInt("layout.maximum-width").also { require(it in 80..600) },
                config.requiredInt("layout.maximum-lines").also { require(it in 4..30) },
                widths,
                config.requiredInt("layout.unicode-width").also { require(it in 1..32) },
                config.requiredInt("layout.glyph-width").also { require(it in 1..32) },
                config.requiredString("layout.footer"),
            )
        }
    }
}

/** A deliberately small token language: no HTML, links, scripts or arbitrary font markup. */
internal object ItemVisuals {
    private val iconToken = Regex("\\[icon:([a-zA-Z0-9_-]+)]")

    fun text(value: String): String {
        val settings = ItemModule.visuals
        val legacy = if ('&' in value) color(value) else value
        if ("[icon:" !in legacy) return legacy
        return iconToken.replace(legacy) { match ->
            val key = match.groupValues[1].lowercase(Locale.ROOT).takeIf { it in settings.icons } ?: settings.defaultIcon
            val glyph = settings.icons.getValue(key)
            if (!settings.enabled) color(settings.textFallbacks.getValue(key)) else {
                val restore = ChatColor.getLastColors(legacy.substring(0, match.range.first)).ifEmpty { "§r" }
                "§r§f$glyph$restore"
            }
        }
    }

    fun pages(logicalPages: List<List<String>>): List<List<String>> {
        val settings = ItemModule.visuals
        return logicalPages.flatMap { page ->
            val lines = page.flatMap { wrap(text(it), settings) }
            if (lines.isEmpty()) listOf(emptyList()) else lines.chunked(settings.maximumLines)
        }.ifEmpty { listOf(emptyList()) }
    }

    fun apply(meta: ItemMeta, rarity: String, lines: List<String>, page: Int, total: Int, viewer: UUID?) {
        val settings = ItemModule.visuals
        if (settings.enabled) settings.themes[rarity.uppercase(Locale.ROOT)]?.let { meta.setTooltipStyle(it) }
        meta.lore = if (total > 1) lines + text(
            LanguageModule.resolve(viewer, settings.footer)
                .replace("{page}", (page + 1).toString()).replace("{pages}", total.toString()),
        ) else lines
    }

    /** Pixel advances, including bold, formatting and code points; never split a surrogate pair. */
    internal fun wrap(
        value: String,
        settings: ItemVisualSettings,
        limit: Int = settings.maximumWidth,
        measure: ((Int) -> Int)? = null,
    ): List<String> {
        if (value.isEmpty()) return listOf("")
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        var width = 0
        var index = 0
        var bold = false
        while (index < value.length) {
            if (value[index] == '§' && index + 1 < value.length) {
                val code = value[index + 1].lowercaseChar()
                if (code == 'l') bold = true
                if (code in "0123456789abcdefrx") bold = false
                val length = if (code == 'x' && index + 14 <= value.length) 14 else 2
                current.append(value, index, index + length)
                index += length
                continue
            }
            val cp = value.codePointAt(index)
            val advance = (measure?.invoke(cp) ?: when (cp) {
                in 32..126 -> settings.asciiWidths[cp - 32]
                in 0xE000..0xF8FF -> settings.glyphWidth
                else -> settings.unicodeWidth
            }) + if (bold && cp != 32) 1 else 0
            if (width + advance > limit && width > 0) {
                val completed = current.toString()
                lines += completed
                current = StringBuilder(ChatColor.getLastColors(completed))
                width = 0
            }
            current.appendCodePoint(cp)
            width += advance
            index += Character.charCount(cp)
        }
        lines += current.toString()
        return lines
    }
}
