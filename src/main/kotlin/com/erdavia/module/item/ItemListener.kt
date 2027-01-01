package com.erdavia.module.item

import org.bukkit.event.inventory.InventoryCreativeEvent
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.GameMode
import org.bukkit.entity.Villager
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerResourcePackStatusEvent
import org.bukkit.inventory.EquipmentSlot
import taboolib.common.platform.event.SubscribeEvent

object ItemListener {

    @SubscribeEvent
    fun onInventoryClick(event: InventoryClickEvent) {
        if (!ItemModule.isActive) return
        val player = event.whoClicked as? org.bukkit.entity.Player ?: return
        if (event.click == ClickType.SWAP_OFFHAND) {
            val item = event.currentItem
            val data = ItemModule.data(item)
            val pageCount = item?.let { ItemViewRenderer.pageCount(it, player) } ?: 0
            if (data != null && pageCount > 1) {
                event.isCancelled = true
                ItemPageState.next(player, data, pageCount)
                ItemModule.hud.pageTurnSound?.play(player)
                ItemModule.refreshPlayerView(player)
                return
            }
        }
        // Creative inventory changes are sent with ServerboundSetCreativeModeSlotPacket.
        // Its Bukkit event extends InventoryClickEvent, but the event cursor is the new
        // target-slot value rather than a server-managed carried stack. Calling
        // updateInventory one tick later would resend the server's empty cursor and
        // delete the item the client has just picked up.
        if (event is InventoryCreativeEvent) return
        ItemModule.schedulePlayerViewRefresh(player)
    }

    @SubscribeEvent
    fun onInventoryDrag(event: InventoryDragEvent) {
        if (!ItemModule.isActive) return
        val player = event.whoClicked as? org.bukkit.entity.Player ?: return
        // Creative inventory updates are client-authoritative as well. A delayed
        // full inventory sync would overwrite the carried stack with the server's
        // empty cursor, just like a creative click.
        if (player.gameMode == GameMode.CREATIVE) return
        ItemModule.schedulePlayerViewRefresh(player)
    }

    @SubscribeEvent
    fun onCreativeItem(event: InventoryCreativeEvent) {
        if (!ItemModule.isActive || ItemModule.data(event.cursor) == null) return
        event.cursor = BukkitItemCodec.sanitizeClientCopy(event.cursor)
    }

    @SubscribeEvent
    fun onIdentifierInteract(event: PlayerInteractEntityEvent) {
        if (!ItemModule.isActive || !ItemModule.settings.identifier.npcEnabled) return
        if (event.hand != EquipmentSlot.HAND) return
        val villager = event.rightClicked as? Villager ?: return
        if (!IdentifierService.isIdentifier(villager)) return
        event.isCancelled = true
        IdentifierMenu.open(event.player)
    }

    @SubscribeEvent
    fun onPackChange(event: PlayerResourcePackStatusEvent) {
        if (ItemModule.isActive) ItemModule.schedulePlayerViewRefresh(event.player)
    }

    @SubscribeEvent
    fun onQuit(event: PlayerQuitEvent) {
        IdentifierMenu.close(event.player)
        ItemPageState.clear(event.player.uniqueId)
    }
}
