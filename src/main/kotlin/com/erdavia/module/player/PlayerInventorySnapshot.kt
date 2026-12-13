package com.erdavia.module.player

import com.erdavia.util.ItemStackSerialization
import org.bukkit.entity.Player as BukkitPlayer

data class PlayerInventorySnapshot(
    val heldSlot: Int,
    val storage: List<String>,
    val armor: List<String>,
    val offHand: String,
    val cursor: String = "",
) {
    init {
        require(heldSlot in 0..8) { "Held inventory slot must be between 0 and 8." }
        require(storage.size == STORAGE_SIZE) { "Player storage inventory must contain $STORAGE_SIZE slots." }
        require(armor.size == ARMOR_SIZE) { "Player armor inventory must contain $ARMOR_SIZE slots." }
    }

    companion object {
        const val STORAGE_SIZE = 36
        const val ARMOR_SIZE = 4

        val EMPTY = PlayerInventorySnapshot(
            heldSlot = 0,
            storage = List(STORAGE_SIZE) { "" },
            armor = List(ARMOR_SIZE) { "" },
            offHand = "",
        )

        fun capture(player: BukkitPlayer): PlayerInventorySnapshot {
            val inventory = player.inventory
            return PlayerInventorySnapshot(
                heldSlot = inventory.heldItemSlot,
                storage = inventory.storageContents.map(ItemStackSerialization::encode),
                armor = inventory.armorContents.map(ItemStackSerialization::encode),
                offHand = ItemStackSerialization.encode(inventory.itemInOffHand),
                cursor = ItemStackSerialization.encode(player.itemOnCursor),
            )
        }
    }

    fun apply(player: BukkitPlayer) {
        val inventory = player.inventory
        inventory.clear()
        inventory.storageContents = storage.map(ItemStackSerialization::decode).toTypedArray()
        inventory.armorContents = armor.map(ItemStackSerialization::decode).toTypedArray()
        inventory.setItemInOffHand(ItemStackSerialization.decode(offHand))
        inventory.heldItemSlot = heldSlot
        player.setItemOnCursor(ItemStackSerialization.decode(cursor))
        player.updateInventory()
    }
}
