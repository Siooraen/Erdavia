package com.erdavia.module.item

import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.color
import com.erdavia.util.CommandUtil.localized
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import taboolib.common.platform.function.warning

object ItemAdminUi {

    fun icon(material: Material, name: String, lore: List<String> = emptyList()): ItemStack {
        return ItemStack(material).also { item ->
            val meta = item.itemMeta ?: return@also
            meta.setDisplayName(color(name))
            meta.lore = lore.map(::color)
            item.itemMeta = meta
        }
    }

    fun text(player: Player, key: String, vararg replacements: Pair<String, Any?>): String {
        return LanguageModule.text(player, key, *replacements)
    }

    fun reportFailure(player: Player, error: Throwable) {
        warning(
            LanguageModule.defaultText(
                "logs.item-admin-operation-failed",
                "player" to player.name,
                "error" to (error.message ?: error.javaClass.simpleName),
            ),
        )
        player.localized("item.admin.messages.operation-failed")
    }
}
