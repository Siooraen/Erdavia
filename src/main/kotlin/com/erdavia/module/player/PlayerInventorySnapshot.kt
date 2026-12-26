package com.erdavia.module.player

import com.erdavia.util.ItemStackSerialization
import org.bukkit.inventory.ItemStack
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

        fun capture(player: BukkitPlayer, cursor: ItemStack? = player.itemOnCursor): PlayerInventorySnapshot {
            val inventory = player.inventory
            return PlayerInventorySnapshot(
                heldSlot = inventory.heldItemSlot,
                storage = inventory.storageContents.map(ItemStackSerialization::encode),
                armor = inventory.armorContents.map(ItemStackSerialization::encode),
                offHand = ItemStackSerialization.encode(inventory.itemInOffHand),
                cursor = ItemStackSerialization.encode(cursor),
            )
        }
    }

    fun apply(player: BukkitPlayer) {
        // Decode the complete snapshot before replacing a single live inventory slot.
        val contents = storage.map(ItemStackSerialization::decode).toTypedArray()
        val equipment = armor.map(ItemStackSerialization::decode).toTypedArray()
        val secondary = ItemStackSerialization.decode(offHand)
        val held = ItemStackSerialization.decode(cursor)
        val inventory = player.inventory
        inventory.storageContents = contents
        inventory.armorContents = equipment
        inventory.setItemInOffHand(secondary)
        inventory.heldItemSlot = heldSlot
        player.setItemOnCursor(held)
        player.updateInventory()
    }
}
