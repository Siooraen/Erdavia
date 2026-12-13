package com.erdavia.module.item

import com.erdavia.module.craft.CraftModule
import com.erdavia.util.setModelData
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack

/** Resolves the existing domain model, then projects a localized client-only copy. */
object ItemViewRenderer {
    fun render(source: ItemStack, viewer: Player? = null): ItemStack {
        val data = BukkitItemCodec.read(source) ?: return source
        val definition = definition(data) ?: return source
        val rarity = ItemModule.rarity(definition.rarity) ?: return source
        return when (definition) {
            is EquipmentItemDefinition -> renderEquipment(source, definition, rarity, data, viewer)
            is MaterialItemDefinition -> renderMaterial(source, definition, rarity, data, viewer)
        }
    }

    fun pageCount(source: ItemStack, viewer: Player? = null): Int {
        val data = BukkitItemCodec.read(source) ?: return 0
        val definition = definition(data) ?: return 0
        val rarity = ItemModule.rarity(definition.rarity) ?: return 0
        return pages(definition, rarity, data, viewer).size
    }

    internal fun renderEquipment(
        source: ItemStack, definition: EquipmentItemDefinition, rarity: ItemRarity,
        data: ManagedItemData, viewer: Player? = null,
    ): ItemStack {
        val identified = data.identified || !definition.requiresIdentification
        val unidentified = if (identified) null else definition.unidentifiedDisplay ?: return source
        val clone = source.clone()
        unidentified?.material?.let(Material::matchMaterial)?.let { clone.type = it }
        val meta = clone.itemMeta ?: return source
        if (unidentified != null) meta.setModelData(unidentified.customModelData)
        val name = unidentified?.name ?: definition.identifiedDisplay.name
        meta.setDisplayName(ItemVisuals.text(ItemLoreRenderer.renderEquipmentName(name, definition, rarity, data, viewer?.uniqueId)))
        val pages = pages(definition, rarity, data, viewer)
        val page = ItemPageState.current(viewer, data, pages.size)
        ItemVisuals.apply(meta, rarity.id, pages[page], page, pages.size, viewer?.uniqueId)
        clone.itemMeta = meta
        return clone
    }

    private fun renderMaterial(
        source: ItemStack, definition: MaterialItemDefinition, rarity: ItemRarity,
        data: ManagedItemData, viewer: Player?,
    ): ItemStack {
        val clone = source.clone()
        val meta = clone.itemMeta ?: return source
        val presentation = ItemModule.settings.display.materialTemplates[definition.displayTemplate] ?: return source
        meta.setDisplayName(ItemVisuals.text(ItemLoreRenderer.renderMaterialName(presentation.name, definition, rarity, data, viewer?.uniqueId)))
        val pages = pages(definition, rarity, data, viewer)
        val page = ItemPageState.current(viewer, data, pages.size)
        ItemVisuals.apply(meta, rarity.id, pages[page], page, pages.size, viewer?.uniqueId)
        clone.itemMeta = meta
        return clone
    }

    private fun definition(data: ManagedItemData): ItemDefinition? =
        if (data.crafted != null) CraftModule.definition(data) else ItemModule.definition(data.itemId)

    private fun pages(definition: ItemDefinition, rarity: ItemRarity, data: ManagedItemData, viewer: Player?): List<List<String>> {
        val display = ItemModule.settings.display
        val rendered = when (definition) {
            is EquipmentItemDefinition -> {
                val identified = data.identified || !definition.requiresIdentification
                val templates = if (identified) definition.identifiedDisplay.pages else definition.unidentifiedDisplay?.pages.orEmpty()
                val stats = if (identified) ItemModule.rolledStats(definition, data) else emptyList()
                templates.map { template ->
                    ItemLoreRenderer.renderEquipmentLore(
                        template.lore, definition, rarity, data, display.baseStatsLore, display.baseStatLine,
                        ItemModule.settings.baseStats, stats, display.statsLore, display.statLine,
                        ItemModule.settings.stats.keys, viewer?.uniqueId,
                    )
                }
            }
            is MaterialItemDefinition -> display.materialTemplates.getValue(definition.displayTemplate).pages.map { template ->
                ItemLoreRenderer.renderMaterialLore(template.lore, definition, rarity, data,
                    display.materialPropertyLine, ItemModule.settings.stats, viewer?.uniqueId)
            }
        }
        return ItemVisuals.pages(rendered)
    }
}
