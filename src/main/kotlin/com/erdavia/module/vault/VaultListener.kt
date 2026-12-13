package com.erdavia.module.vault

import com.erdavia.module.player.PlayerModule
import org.bukkit.Location
import org.bukkit.event.block.*
import org.bukkit.event.entity.EntityChangeBlockEvent
import org.bukkit.event.entity.EntityExplodeEvent
import org.bukkit.event.inventory.InventoryMoveItemEvent
import org.bukkit.event.inventory.InventoryOpenEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.inventory.EquipmentSlot
import taboolib.common.platform.event.EventPriority
import taboolib.common.platform.event.SubscribeEvent
import taboolib.common.platform.function.submit

object VaultListener {
    private fun registered(location: Location?): Boolean =
        VaultModule.active && location != null && VaultModule.blocks.kind(location) != null

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    fun interact(event: PlayerInteractEvent) {
        val block = event.clickedBlock ?: return
        if (!registered(block.location)) return
        event.isCancelled = true
        if (event.action != Action.RIGHT_CLICK_BLOCK || event.hand != EquipmentSlot.HAND) return
        val kind = VaultModule.blocks.kind(block.location) ?: return
        val player = event.player
        submit(delay = 1) {
            if (player.isOnline && registered(block.location) && player.world == block.world &&
                player.location.distanceSquared(block.location) <= 64 &&
                !PlayerModule.requiresProfileSelection(player)) VaultModule.openFromEntry(player, kind)
        }
    }

    @SubscribeEvent fun quit(event: PlayerQuitEvent) { VaultMenu.forget(event.player) }
    // Cover drag separately: it must never bypass the controlled transfer transaction.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    fun drag(event: InventoryDragEvent) {
        if (VaultMenu.owns(event.whoClicked.uniqueId, event.view.topInventory)) event.isCancelled = true
    }
    @SubscribeEvent fun breakBlock(event: BlockBreakEvent) { if (registered(event.block.location)) event.isCancelled = true }
    @SubscribeEvent fun burn(event: BlockBurnEvent) { if (registered(event.block.location)) event.isCancelled = true }
    @SubscribeEvent fun fade(event: BlockFadeEvent) { if (registered(event.block.location)) event.isCancelled = true }
    @SubscribeEvent fun change(event: EntityChangeBlockEvent) { if (registered(event.block.location)) event.isCancelled = true }
    @SubscribeEvent fun entityExplode(event: EntityExplodeEvent) { event.blockList().removeIf { registered(it.location) } }
    @SubscribeEvent fun blockExplode(event: BlockExplodeEvent) {
        if (registered(event.block.location)) event.isCancelled = true
        event.blockList().removeIf { registered(it.location) }
    }
    @SubscribeEvent fun extend(event: BlockPistonExtendEvent) {
        if (event.blocks.any { registered(it.location) || registered(it.getRelative(event.direction).location) }) event.isCancelled = true
    }
    @SubscribeEvent fun retract(event: BlockPistonRetractEvent) {
        if (event.blocks.any { registered(it.location) || registered(it.getRelative(event.direction).location) }) event.isCancelled = true
    }
    @SubscribeEvent fun hopper(event: InventoryMoveItemEvent) {
        if (registered(event.source.location) || registered(event.destination.location)) event.isCancelled = true
    }
    @SubscribeEvent fun physicalInventory(event: InventoryOpenEvent) {
        if (registered(event.inventory.location)) event.isCancelled = true
    }
}
