package com.erdavia.module.guild

import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.localized
import com.erdavia.util.ItemDisplayUtil
import com.erdavia.util.ItemStackSerialization
import org.bukkit.DyeColor
import org.bukkit.Material
import org.bukkit.block.banner.Pattern
import org.bukkit.block.banner.PatternType
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.BannerMeta

/** The draft belongs to the menu callbacks. Closing without confirmation never modifies the guild. */
object GuildBannerMenu {
    private data class Draft(var baseColor: DyeColor, val patterns: MutableList<Pattern>)

    fun open(player: Player) {
        if (!GuildModule.active) return player.localized("guild.disabled")
        if (!GuildModule.can(player.uniqueId, GuildPermission.EDIT_GUILD)) return player.localized("guild.no-permission")
        val guild = GuildModule.guild(player) ?: return player.localized("guild.not-member")
        val existing = guild.banner.takeIf(String::isNotBlank)?.let(ItemStackSerialization::decode)
        val color = existing?.type?.name?.removeSuffix("_BANNER")?.let { DyeColor.valueOf(it) }
            ?: GuildModule.settings.defaultBannerColor
        val patterns = (existing?.itemMeta as? BannerMeta)?.patterns.orEmpty().toMutableList()
        openEditor(player, Draft(color, patterns))
    }

    private fun openEditor(player: Player, draft: Draft) {
        val ui = GuildModule.settings.ui
        GuildMenu.screen(player, ui.banner) {
            button("base-color", "color" to colorName(player, draft.baseColor)) { openBaseColors(player, draft) }
            ui.banner.buttons["preview"]?.takeIf { it.enabled }?.let { put(it.slot, preview(draft, player, guild)) }
            button("confirm") {
                when (GuildModule.setBanner(player, ItemStackSerialization.encode(rawBanner(draft)))) {
                    GuildResult.Success -> {
                        player.localized("guild.banner-updated")
                        GuildMenu.open(player)
                    }
                    GuildResult.StorageFailure -> player.localized("guild.storage-failure")
                    else -> player.localized("guild.no-permission")
                }
            }
            ui.bannerLayerSlots.forEachIndexed { index, slot ->
                val pattern = draft.patterns.getOrNull(index)
                val item = GuildMenu.icon(
                    ui.layerIcon, player, guild, "layer" to index + 1,
                    "pattern" to pattern?.let { patternName(player, it.pattern) }.orEmpty(),
                    "color" to pattern?.let { colorName(player, it.color) }.orEmpty(),
                )
                if (index <= draft.patterns.size) put(slot, item) { openPatterns(player, draft, index) }
                else put(slot, item)
            }
            button("cancel") { GuildMenu.open(player) }
        }
    }

    private fun openBaseColors(player: Player, draft: Draft) {
        val ui = GuildModule.settings.ui.bannerColors
        GuildMenu.screen(player, ui) {
            GuildBannerCatalog.colors.zip(ui.contentSlots).forEach { (color, slot) ->
                put(slot, colorPreview(color, player, guild)) {
                    draft.baseColor = color
                    openEditor(player, draft)
                }
            }
            button("back") { openEditor(player, draft) }
        }
    }

    private fun openPatterns(player: Player, draft: Draft, layer: Int) {
        val ui = GuildModule.settings.ui.bannerPatterns
        GuildMenu.screen(player, ui, "layer" to layer + 1) {
            GuildBannerCatalog.patterns.filterNot { it == PatternType.BASE }.zip(ui.contentSlots).forEach { (type, slot) ->
                put(slot, patternPreview(type, player, guild)) { openPatternColors(player, draft, layer, type) }
            }
            if (layer in draft.patterns.indices) {
                button("clear", "layer" to layer + 1) {
                    draft.patterns.removeAt(layer)
                    openEditor(player, draft)
                }
            }
            button("back") { openEditor(player, draft) }
        }
    }

    private fun openPatternColors(player: Player, draft: Draft, layer: Int, type: PatternType) {
        val ui = GuildModule.settings.ui.bannerPatternColors
        GuildMenu.screen(player, ui, "layer" to layer + 1) {
            GuildBannerCatalog.colors.zip(ui.contentSlots).forEach { (color, slot) ->
                put(slot, colorPreview(color, player, guild, patternColor = true)) {
                    val pattern = Pattern(color, type)
                    if (layer in draft.patterns.indices) draft.patterns[layer] = pattern
                    else if (draft.patterns.size < 6) draft.patterns += pattern
                    openEditor(player, draft)
                }
            }
            button("back") { openPatterns(player, draft, layer) }
        }
    }

    private fun rawBanner(draft: Draft): ItemStack {
        val stack = ItemStack(Material.valueOf("${draft.baseColor.name}_BANNER"))
        val meta = stack.itemMeta as BannerMeta
        meta.patterns = draft.patterns.toList()
        ItemDisplayUtil.hideBannerData(meta)
        stack.itemMeta = meta
        return stack
    }

    private fun preview(draft: Draft, player: Player, guild: GuildSnapshot): ItemStack {
        val icon = GuildModule.settings.ui.banner.button("preview").icon
        return GuildMenu.bannerIcon(rawBanner(draft), icon, player, guild)
    }

    private fun patternPreview(type: PatternType, player: Player, guild: GuildSnapshot): ItemStack {
        val preview = ItemStack(Material.WHITE_BANNER).also {
            (it.itemMeta as? BannerMeta)?.let { meta ->
                meta.patterns = listOf(Pattern(DyeColor.BLACK, type))
                ItemDisplayUtil.hideBannerData(meta)
                it.itemMeta = meta
            }
        }
        return GuildMenu.bannerIcon(preview, GuildModule.settings.ui.bannerPatternIcon, player, guild,
            "pattern" to patternName(player, type))
    }

    private fun colorPreview(color: DyeColor, player: Player, guild: GuildSnapshot, patternColor: Boolean = false): ItemStack {
        val preview = ItemStack(Material.matchMaterial("${color.name}_BANNER") ?: Material.WHITE_BANNER)
        val icon = if (patternColor) GuildModule.settings.ui.bannerPatternColorIcon else GuildModule.settings.ui.bannerColorIcon
        return GuildMenu.bannerIcon(preview, icon, player, guild, "color" to colorName(player, color))
    }
    private fun colorName(player: Player, color: DyeColor): String = LanguageModule.text(player, GuildBannerCatalog.colorLanguageKey(color))
    private fun patternName(player: Player, pattern: PatternType): String = LanguageModule.text(player, GuildBannerCatalog.patternLanguageKey(pattern))
}
