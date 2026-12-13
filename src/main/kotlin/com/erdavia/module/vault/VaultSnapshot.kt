package com.erdavia.module.vault

/** Encoded canonical items, never packet-rendered display copies. Slots are logical indices. */
data class VaultSnapshot(
    val slotCount: Int = 0,
    val pages: List<List<String>> = listOf(List(slotCount) { "" }),
) {
    init {
        require(slotCount in 0..54) { "Invalid vault slot count." }
        require(pages.isNotEmpty()) { "Vault must have at least one unlocked page." }
        require(pages.all { it.size == slotCount }) { "Vault page size differs from its slot count." }
    }

    fun resized(size: Int): VaultSnapshot {
        require(size >= slotCount) { "Vault capacity cannot shrink." }
        return copy(slotCount = size, pages = pages.map { it + List(size - it.size) { "" } })
    }

    fun withPage(index: Int, items: List<String>): VaultSnapshot {
        require(index in pages.indices) { "Vault page is not unlocked." }
        require(items.size == slotCount)
        return copy(pages = pages.mapIndexed { i, page -> if (i == index) items.toList() else page })
    }

    fun unlock(): VaultSnapshot = copy(pages = pages + listOf(List(slotCount) { "" }))
}

enum class VaultKind { SHARED, PRIVATE }
