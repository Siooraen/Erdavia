package com.erdavia.module.item

import com.erdavia.module.craft.CraftModule
import com.erdavia.util.setModelData
import org.bukkit.Material
import org.bukkit.inventory.ItemFlag
import org.bukkit.inventory.ItemStack
import org.bukkit.entity.Player

object BukkitItemCodec {

    fun create(definition: ItemDefinition, data: ManagedItemData): ItemStack {
        return createRaw(definition.material, definition.customModelData, data)
    }

    fun createRaw(materialName: String, customModelData: Int?, data: ManagedItemData): ItemStack {
        val material = requireNotNull(Material.matchMaterial(materialName)) {
            "Validated managed item material '$materialName' is unavailable."
        }
        return ItemStack(material).also { stack ->
            val meta = stack.itemMeta ?: return@also
            meta.setModelData(customModelData)
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE)
            stack.itemMeta = meta
            val componentStack = ItemComponentCodec.write(stack, data)
            stack.itemMeta = componentStack.itemMeta
            writeStorageLore(stack, data)
        }
    }

    fun read(item: ItemStack?): ManagedItemData? {
        if (item == null || item.type == Material.AIR) return null
        return ItemComponentCodec.read(item)
    }

    fun write(item: ItemStack, data: ManagedItemData) {
        val componentStack = ItemComponentCodec.write(item, data)
        val componentMeta = componentStack.itemMeta ?: return
        item.itemMeta = componentMeta
        writeStorageLore(item, data)
    }

    private fun writeStorageLore(item: ItemStack, data: ManagedItemData) {
        val meta = item.itemMeta ?: return
        meta.lore = ItemDataCodec.storageLore(data)
        item.itemMeta = meta
    }

    fun sanitizeClientCopy(item: ItemStack): ItemStack {
        val data = read(item) ?: return item
        val definition = if (data.crafted != null) {
            CraftModule.definition(data)
        } else {
            ItemModule.definition(data.itemId)
        } ?: return item
        val sanitized = item.clone()
        sanitized.type = requireNotNull(Material.matchMaterial(definition.material)) {
            "Validated managed item material '${definition.material}' is unavailable."
        }
        val meta = sanitized.itemMeta ?: return sanitized
        meta.setDisplayName(null)
        // Client-only theme must never survive a creative inventory round trip.
        meta.setTooltipStyle(null)
        meta.lore = ItemDataCodec.storageLore(data)
        meta.setModelData(definition.customModelData)
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE)
        sanitized.itemMeta = meta
        write(sanitized, data)
        return sanitized
    }

    /**
     * Creates an already-localized display copy and removes only Erdavia's
     * managed CustomData payload. Market UI metadata can then be appended
     * without the packet projector replacing it with the normal item view.
     */
    fun clientPreview(item: ItemStack, viewer: Player): ItemStack {
        return ItemComponentCodec.removeManagedData(ItemViewRenderer.render(item, viewer))
    }
}
