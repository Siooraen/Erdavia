package com.erdavia.module.friend

interface FriendStorage {
    fun load(): FriendSnapshot
    fun save(snapshot: FriendSnapshot)
}
