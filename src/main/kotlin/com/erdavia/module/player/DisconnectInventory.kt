package com.erdavia.module.player

import org.bukkit.craftbukkit.entity.CraftPlayer
import org.bukkit.entity.Player as BukkitPlayer
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.inventory.ItemStack
import taboolib.common.platform.event.EventPriority
import taboolib.common.platform.event.SubscribeEvent
import java.util.UUID

/**
 * On Paper a disconnected container closes before PlayerQuitEvent, while the player's own
 * cursor is dropped after that event. Transfer ownership exactly once before either drop.
 */
internal object DisconnectInventory {
    // getReason is Paper-specific and absent from the Bukkit compile stubs.
    private val reason by lazy { InventoryCloseEvent::class.java.getMethod("getReason") }
    private val carried = mutableMapOf<UUID, ItemStack>()

    @SubscribeEvent(priority = EventPriority.LOWEST)
    fun onClose(event: InventoryCloseEvent) {
        val player = event.player as? BukkitPlayer ?: return
        if (!PlayerModule.hasAttachedProfile(player) || player.itemOnCursor.type.isAir) return
        // A socket can close between ticks. Paper may invalidate the open menu (CANT_USE)
        // before it reaches the explicit DISCONNECT close path.
        val disconnected = (player as CraftPlayer).handle.connection.isDisconnected
        if (!disconnected && (reason.invoke(event) as Enum<*>).name != "DISCONNECT") return
        carried[player.uniqueId] = player.itemOnCursor.clone()
        player.setItemOnCursor(null)
    }

    /** Return items to free slots first. A full inventory retains the remainder in the saved cursor slot. */
    fun collect(player: BukkitPlayer): ItemStack? {
        val cursor = carried.remove(player.uniqueId) ?: player.itemOnCursor.takeUnless { it.type.isAir }?.clone()
            ?: return null
        player.setItemOnCursor(null)
        return player.inventory.addItem(cursor).values.singleOrNull()
    }

    fun forget(playerId: UUID) {
        carried.remove(playerId)
    }
}
