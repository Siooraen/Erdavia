package com.erdavia.module.item

import com.erdavia.module.item.type.ItemCategory
import com.erdavia.util.CommandUtil.localized
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import taboolib.module.ui.openMenu
import taboolib.module.ui.type.Chest
import taboolib.module.ui.type.PageableChest

object ItemAdminMenus {

    fun openRoot(player: Player) {
        player.openMenu<Chest>(text(player, "item.admin.ui.root-title")) {
            rows(3)
            handLocked(true)
            onClick { it.isCancelled = true }
            set(11, icon(Material.DIAMOND_CHESTPLATE, text(player, "item.admin.ui.equipment"))) {
                openDirectory(player, ItemCategory.EQUIPMENT, "")
            }
            set(15, icon(Material.GLOWSTONE_DUST, text(player, "item.admin.ui.material"))) {
                openDirectory(player, ItemCategory.MATERIAL, "")
            }
            set(22, icon(Material.BARRIER, text(player, "common.buttons.close"))) { player.closeInventory() }
        }
    }

    private fun openDirectory(player: Player, category: ItemCategory, path: String) {
        val entries = runCatching { ItemAdminService.entries(category, path) }.getOrElse {
            ItemAdminUi.reportFailure(player, it)
            return openRoot(player)
        }
        player.openMenu<PageableChest<ItemBrowserEntry>>(
            text(
                player,
                "item.admin.ui.directory-title",
                "category" to text(player, "item.categories.${category.id}"),
                "path" to path.ifEmpty { "/" },
            ),
        ) {
            rows(6)
            handLocked(true)
            menuLocked(true)
            slots((0..44).toList())
            elements { entries }
            onGenerate { _, entry, _, _ ->
                icon(
                    if (entry.directory) Material.CHEST else Material.PAPER,
                    text(player, if (entry.directory) "item.admin.ui.folder-entry" else "item.admin.ui.file-entry", "name" to entry.name),
                    listOf(text(player, "item.admin.ui.path", "path" to entry.relativePath)),
                )
            }
            onClick { event, entry ->
                event.isCancelled = true
                if (entry.directory) {
                    openDirectory(player, category, entry.relativePath)
                } else {
                    openFile(player, ItemFileReference(category, entry.relativePath))
                }
            }
            setPreviousPage(45) { _, has -> if (has) icon(Material.ARROW, text(player, "common.buttons.previous")) else ItemStack(Material.AIR) }
            setNextPage(53) { _, has -> if (has) icon(Material.ARROW, text(player, "common.buttons.next")) else ItemStack(Material.AIR) }
            set(47, icon(Material.LIME_DYE, text(player, "item.admin.ui.add-file"))) {
                ItemAdminInputController.request(
                    player = player,
                    prompt = text(player, "item.admin.prompts.file-name"),
                    reopen = { openDirectory(it, category, path) },
                ) { current, message ->
                    ItemAdminService.createFile(category, path, message)
                    current.localized("item.admin.messages.file-created")
                    openDirectory(current, category, path)
                }
            }
            set(49, icon(Material.BARRIER, text(player, "common.buttons.back"))) {
                ItemAdminService.parentPath(path)?.let { openDirectory(player, category, it) } ?: openRoot(player)
            }
        }
    }

    internal fun openFile(player: Player, reference: ItemFileReference) {
        val ids = runCatching { ItemAdminService.itemIds(reference) }.getOrElse {
            ItemAdminUi.reportFailure(player, it)
            return openDirectory(player, reference.category, ItemAdminService.parentPath(reference.relativePath).orEmpty())
        }
        player.openMenu<PageableChest<String>>(
            text(player, "item.admin.ui.file-title", "file" to reference.relativePath),
        ) {
            rows(6)
            handLocked(true)
            menuLocked(true)
            slots((0..44).toList())
            elements { ids }
            onGenerate { _, id, _, _ ->
                val definition = ItemModule.definition(id)
                icon(
                    Material.matchMaterial(definition?.material.orEmpty()) ?: Material.BARRIER,
                    text(player, "item.admin.ui.item-entry", "id" to id),
                    listOf(
                        text(
                            player,
                            "item.admin.ui.item-status",
                            "status" to text(
                                player,
                                if (definition == null) "item.admin.ui.status-invalid" else "item.admin.ui.status-loaded",
                            ),
                        ),
                    ),
                )
            }
            onClick { event, id -> event.isCancelled = true; ItemAdminEditorMenus.open(player, reference, id) }
            setPreviousPage(45) { _, has -> if (has) icon(Material.ARROW, text(player, "common.buttons.previous")) else ItemStack(Material.AIR) }
            setNextPage(53) { _, has -> if (has) icon(Material.ARROW, text(player, "common.buttons.next")) else ItemStack(Material.AIR) }
            set(47, icon(Material.ANVIL, text(player, "item.admin.ui.add-item"))) {
                ItemAdminInputController.request(
                    player = player,
                    prompt = text(player, "item.admin.prompts.item-id"),
                    reopen = { openFile(it, reference) },
                ) { current, message ->
                    ItemAdminService.createItem(reference, message)
                    val id = message.trim().lowercase()
                    current.localized("item.admin.messages.item-created", "item" to id)
                    ItemAdminEditorMenus.open(current, reference, id)
                }
            }
            set(49, icon(Material.BARRIER, text(player, "common.buttons.back"))) {
                openDirectory(player, reference.category, ItemAdminService.parentPath(reference.relativePath).orEmpty())
            }
        }
    }

    private fun icon(material: Material, name: String, lore: List<String> = emptyList()): ItemStack {
        return ItemAdminUi.icon(material, name, lore)
    }

    private fun text(player: Player, key: String, vararg replacements: Pair<String, Any?>): String {
        return ItemAdminUi.text(player, key, *replacements)
    }
}
