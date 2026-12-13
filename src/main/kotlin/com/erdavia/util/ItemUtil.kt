package com.erdavia.util

import com.erdavia.util.CommandUtil.localized
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack

/**
 * Reusable operations for items held by players.
 */
object ItemUtil {

    fun editLore(player: Player, operation: (MutableList<String>) -> Boolean) {
        val item = player.validHeldItem() ?: return
        val meta = item.itemMeta ?: return
        val lines = meta.lore?.toMutableList() ?: mutableListOf()
        if (!operation(lines)) return
        meta.lore = lines
        item.itemMeta = meta
        player.localized("basic.lore.updated")
    }

    fun Player.validHeldItem(): ItemStack? {
        val item = inventory.itemInMainHand
        if (item.type.isAir) {
            localized("basic.lore.hold-item")
            return null
        }
        return item
    }
}
