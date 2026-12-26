package com.erdavia.module.player

import org.bukkit.Bukkit
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Small read model for name lookup, the friend list and expiry scheduling.
 * Never retains an offline player's inventory, vault or full account.
 */
internal object AccountDirectory {
    data class Entry(val name: String, val profile: PlayerProfileSummary?, val nextExpiry: Long?)

    private val entries = ConcurrentHashMap<UUID, Entry>()

    fun record(account: Player) {
        entries[account.uniqueId] = account.directoryEntry()
    }

    fun retain(ids: Set<UUID>) {
        entries.keys.retainAll(ids)
    }

    fun clear() = entries.clear()

    fun due(now: Long): List<UUID> = entries.mapNotNull { (id, entry) ->
        id.takeIf { (entry.nextExpiry ?: Long.MAX_VALUE) <= now }
    }

    fun name(id: UUID): String = Bukkit.getPlayer(id)?.name ?: entries[id]?.name ?: id.toString()

    fun profile(id: UUID): PlayerProfileSummary? {
        val online = PlayerModule[id]
        return online?.currentProfile() ?: entries[id]?.profile
    }

    fun resolve(input: String): UUID? {
        val name = input.trim()
        if (name.isEmpty()) return null
        Bukkit.getPlayerExact(name)?.let { return it.uniqueId }
        return entries.entries.firstOrNull { it.value.name.equals(name, ignoreCase = true) }?.key
    }

    fun suggestions(): List<String> = (Bukkit.getOnlinePlayers().map { it.name } + entries.values.map { it.name })
        .distinctBy { it.lowercase(Locale.ROOT) }.sorted()
}
