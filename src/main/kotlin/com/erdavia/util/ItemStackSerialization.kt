package com.erdavia.util

import org.bukkit.Material
import org.bukkit.inventory.ItemStack
import org.bukkit.util.io.BukkitObjectInputStream
import org.bukkit.util.io.BukkitObjectOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64

/** Shared lossless ItemStack serialization for profile inventories and market escrow. */
object ItemStackSerialization {

    fun encode(item: ItemStack?): String {
        if (item == null || item.type == Material.AIR || item.amount <= 0) return ""
        val bytes = ByteArrayOutputStream().use { output ->
            BukkitObjectOutputStream(output).use { stream -> stream.writeObject(item) }
            output.toByteArray()
        }
        return Base64.getEncoder().encodeToString(bytes)
    }

    fun decode(value: String): ItemStack? {
        if (value.isEmpty()) return null
        return BukkitObjectInputStream(ByteArrayInputStream(Base64.getDecoder().decode(value))).use { input ->
            input.readObject() as? ItemStack ?: error("Serialized inventory value is not an ItemStack.")
        }
    }
}
