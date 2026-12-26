package com.erdavia.module.friend

import java.util.UUID

/** Owned by FriendModule's lock. Persist canonical pairs and index both endpoints for reads. */
internal class FriendGraph(initial: Collection<FriendPair> = emptyList()) {
    private val pairs = linkedSetOf<FriendPair>()
    private val neighbors = mutableMapOf<UUID, MutableSet<UUID>>()

    init {
        initial.forEach(::add)
    }

    fun contains(owner: UUID, other: UUID): Boolean = neighbors[owner]?.contains(other) == true
    fun friendsOf(owner: UUID): List<UUID> = neighbors[owner].orEmpty().toList()
    fun count(owner: UUID): Int = neighbors[owner]?.size ?: 0
    fun snapshot(): Set<FriendPair> = pairs.toSet()

    fun add(pair: FriendPair) {
        if (!pairs.add(pair)) return
        neighbors.getOrPut(pair.first, ::linkedSetOf).add(pair.second)
        neighbors.getOrPut(pair.second, ::linkedSetOf).add(pair.first)
    }

    fun remove(pair: FriendPair): Boolean {
        if (!pairs.remove(pair)) return false
        unlink(pair.first, pair.second)
        unlink(pair.second, pair.first)
        return true
    }

    private fun unlink(owner: UUID, other: UUID) {
        val friends = neighbors.getValue(owner)
        friends.remove(other)
        if (friends.isEmpty()) neighbors.remove(owner)
    }
}
