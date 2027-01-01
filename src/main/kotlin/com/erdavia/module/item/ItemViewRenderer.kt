package com.erdavia.module.item

import com.erdavia.module.craft.CraftModule
import com.erdavia.module.item.hud.EquipmentHud
import com.erdavia.module.item.hud.SupplyHud
import com.erdavia.util.setModelData
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack

/** Resolves the existing domain model, then projects a localized client-only copy. */
object ItemViewRenderer {
    private data class View(
        val data: ManagedItemData,
        val definition: ItemDefinition,
        val rarity: ItemRarity,
    )

    private fun resolve(source: ItemStack): View? = BukkitItemCodec.read(source)?.let(::resolve)

    private fun resolve(data: ManagedItemData): View? {
        val definition = if (data.crafted != null) CraftModule.definition(data) else ItemModule.definition(data.itemId)
        if (definition == null) return null
        return View(data, definition, ItemModule.rarity(definition.rarity) ?: return null)
    }

    /** Market filters and guild logs need the localized name, not every page of wrapped Lore. */
    fun displayName(source: ItemStack, viewer: Player): String =
        resolve(source)?.let { displayName(it, viewer) } ?: source.itemMeta?.displayName.orEmpty()

    private fun displayName(view: View, viewer: Player?): String? {
        val (data, definition, rarity) = view
        val name = when (definition) {
            is EquipmentItemDefinition -> {
                val template = if (definition.requiresIdentification && !data.identified) {
                    definition.unidentifiedDisplay?.name ?: return null
                } else definition.identifiedDisplay.name
                ItemLoreRenderer.renderEquipmentName(template, definition, rarity, data, viewer?.uniqueId)
            }
            is MaterialItemDefinition -> {
                val template = ItemModule.settings.display.materialTemplates[definition.displayTemplate] ?: return null
                ItemLoreRenderer.renderMaterialName(template.name, definition, rarity, data, viewer?.uniqueId)
            }
        }
        return ItemVisuals.text(name)
    }

    fun render(source: ItemStack, viewer: Player? = null): ItemStack {
        val view = resolve(source) ?: return source
        return render(view, viewer, source::clone) ?: source
    }

    /** The copy factory runs only for a recognized item whose localized view can be built. */
    internal fun project(data: ManagedItemData, viewer: Player, copy: () -> ItemStack): ItemStack? =
        resolve(data)?.let { render(it, viewer, copy) }

    private fun render(view: View, viewer: Player?, copy: () -> ItemStack): ItemStack? {
        val (data, definition, rarity) = view
        val unidentified = (definition as? EquipmentItemDefinition)
            ?.takeIf { it.requiresIdentification && !data.identified }?.unidentifiedDisplay
        val clone = copy()
        unidentified?.material?.let(Material::matchMaterial)?.let { clone.type = it }
        val meta = clone.itemMeta ?: return null
        if (unidentified != null) meta.setModelData(unidentified.customModelData)
        if (viewer != null && definition is MaterialItemDefinition) {
            supply(definition, viewer)?.let { style ->
                SupplyHud(viewer, definition, data, rarity, style).apply(meta)
                clone.itemMeta = meta
                return clone
            }
        }
        val hud = hud(view, viewer)
        if (hud != null) {
            hud.apply(meta)
            clone.itemMeta = meta
            return clone
        }
        meta.setDisplayName(displayName(view, viewer) ?: return null)
        val pages = pages(definition, rarity, data, viewer)
        val page = ItemPageState.current(viewer, data, pages.size)
        ItemVisuals.apply(meta, rarity.id, pages[page], page, pages.size, viewer?.uniqueId)
        clone.itemMeta = meta
        return clone
    }

    private fun supply(definition: ItemDefinition, viewer: Player) =
        if (definition is MaterialItemDefinition && ItemModule.visuals.enabled && ItemModule.hud.allowsHud(viewer))
            ItemModule.craftDisplay.supplies[definition.id] else null

    private fun hud(view: View, viewer: Player?): EquipmentHud? {
        val gear = view.definition as? EquipmentItemDefinition ?: return null
        if (viewer == null || !ItemModule.visuals.enabled || gear.requiresIdentification && !view.data.identified) return null
        if (!ItemModule.hud.accepts(viewer, gear, view.data.crafted != null)) return null
        return EquipmentHud(viewer, gear, view.rarity, view.data)
    }

    fun pageCount(source: ItemStack, viewer: Player? = null): Int {
        val view = resolve(source) ?: return 0
        if (viewer != null && supply(view.definition, viewer) != null) return 2
        hud(view, viewer)?.let { return it.pageCount }
        val (data, definition, rarity) = view
        return pages(definition, rarity, data, viewer).size
    }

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
