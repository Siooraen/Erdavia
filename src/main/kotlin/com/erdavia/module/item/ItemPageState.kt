package com.erdavia.module.item

import org.bukkit.entity.Player
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Tracks the packet-only Lore page selected by a player for a managed item. */
object ItemPageState {

    private val pages = ConcurrentHashMap<UUID, ConcurrentHashMap<String, Int>>()

    fun current(player: Player?, data: ManagedItemData, pageCount: Int): Int {
        if (player == null || pageCount <= 1) return 0
        val key = key(data)
        return pages[player.uniqueId]?.get(key)?.coerceIn(0, pageCount - 1) ?: 0
    }

    fun next(player: Player, data: ManagedItemData, pageCount: Int) {
        if (pageCount <= 1) return
        val state = pages.computeIfAbsent(player.uniqueId) { ConcurrentHashMap() }
        val key = key(data)
        state[key] = ((state[key] ?: 0) + 1) % pageCount
    }

    fun clear(playerId: UUID) {
        pages.remove(playerId)
    }

    private fun key(data: ManagedItemData): String =
        data.uniqueId?.toString() ?: "${data.itemId}:${data.crafted?.equipmentType?.id.orEmpty()}"
}
