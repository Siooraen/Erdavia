package com.erdavia.module.player

import org.bukkit.Bukkit
import org.bukkit.entity.Player

/**
 * Coordinates a live inventory change and a separate market or guild write on the main thread.
 * Each file is replaced atomically. If the second write fails, compensate the first before returning.
 * This is not a crash journal for a power failure between two independent files.
 */
internal object InventoryTransaction {
    fun commit(player: Player, change: () -> Unit, publish: () -> Unit) {
        check(Bukkit.isPrimaryThread()) { "Inventory changes must run on the server thread." }
        val data = PlayerModule.get(player)
        val original = PlayerInventorySnapshot.capture(player)
        val balance = data.currency
        var saved = false
        try {
            change()
            data.setInventorySnapshot(PlayerInventorySnapshot.capture(player))
            data.setHealth(player.health)
            PlayerModule.save(data)
            saved = true
            publish()
        } catch (ex: Exception) {
            data.setCurrency(balance)
            data.setInventorySnapshot(original)
            if (saved) runCatching { PlayerModule.save(data) }.onFailure(ex::addSuppressed)
            runCatching { original.apply(player) }.onFailure(ex::addSuppressed)
            throw ex
        }
    }
}
