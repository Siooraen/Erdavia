package com.erdavia.module.player

import com.erdavia.util.CommandUtil.localized
import org.bukkit.entity.Player
import org.bukkit.event.entity.EntityDamageByEntityEvent
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.entity.EntityPickupItemEvent
import org.bukkit.event.player.PlayerCommandPreprocessEvent
import org.bukkit.event.player.PlayerInteractEvent
import taboolib.common.platform.event.EventPriority
import taboolib.common.platform.event.SubscribeEvent
import taboolib.common.platform.function.submit

/** The profile picker and its chat prompt have an empty, transient inventory. */
internal object ProfileSelectionGuard {
    @SubscribeEvent(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onDamage(event: EntityDamageEvent) {
        val victim = event.entity as? Player
        val attacker = (event as? EntityDamageByEntityEvent)?.damager as? Player
        if (victim != null && PlayerModule.requiresProfileSelection(victim) ||
            attacker != null && PlayerModule.requiresProfileSelection(attacker)) {
            event.isCancelled = true
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onPickup(event: EntityPickupItemEvent) {
        val player = event.entity as? Player ?: return
        if (PlayerModule.requiresProfileSelection(player)) event.isCancelled = true
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    fun onInteract(event: PlayerInteractEvent) {
        if (PlayerModule.requiresProfileSelection(event.player)) event.isCancelled = true
    }

    @SubscribeEvent
    fun onCommand(event: PlayerCommandPreprocessEvent) {
        val player = event.player
        if (!PlayerModule.requiresProfileSelection(player)) return
        event.isCancelled = true
        player.localized("player.profile.selection-required")
        PlayerProfileInputController.cancel(player.uniqueId)
        submit(delay = 1L) {
            if (player.isOnline && PlayerModule.requiresProfileSelection(player)) {
                PlayerProfileMenu.openRequired(player)
            }
        }
    }
}
