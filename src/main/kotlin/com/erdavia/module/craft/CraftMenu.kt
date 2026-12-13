package com.erdavia.module.craft

import com.erdavia.module.item.ItemModule
import com.erdavia.module.item.MaterialItemDefinition
import com.erdavia.module.item.type.EquipmentKind
import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.color
import com.erdavia.util.setModelData
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import taboolib.common.platform.event.SubscribeEvent
import taboolib.module.ui.ClickEvent
import taboolib.module.ui.openMenu
import taboolib.module.ui.type.Chest
import org.bukkit.event.player.PlayerQuitEvent
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object CraftMenu {

    private data class Input(
        val item: ItemStack,
        val definition: MaterialItemDefinition,
    )

    private data class Session(
        val playerId: UUID,
        val inputs: LinkedHashMap<Int, Input> = linkedMapOf(),
        var selectedType: EquipmentKind = EquipmentKind.SWORD,
        var inventory: Inventory? = null,
    )

    private val sessions = ConcurrentHashMap<UUID, Session>()

    fun open(player: Player) {
        if (!CraftModule.isActive) return
        sessions[player.uniqueId]?.let { close(player, it) }

        val settings = CraftModule.settings
        val session = Session(player.uniqueId)
        sessions[player.uniqueId] = session
        player.openMenu<Chest>(color(LanguageModule.resolve(player, settings.ui.title))) {
            rows(settings.ui.rows)
            handLocked(true)
            onInventoryCreate { inventory ->
                session.inventory = inventory
                updateButtons(player, session)
            }
            onClick { event ->
                event.isCancelled = true
                when {
                    event.rawSlot == settings.ui.typeSlot -> cycleType(player, session, event)
                    event.rawSlot == settings.ui.craftSlot -> craft(player, session)
                    event.rawSlot == settings.ui.closeSlot -> player.closeInventory()
                    event.rawSlot in settings.ui.inputSlots -> takeBack(player, session, event.rawSlot)
                    event.rawSlot >= settings.ui.rows * 9 -> addFromPlayerInventory(player, session, event)
                }
            }
            onClose { close(player, session) }
        }
    }

    fun close(player: Player) {
        sessions[player.uniqueId]?.let { close(player, it) }
    }

    fun closeAll() {
        sessions.values.toList().forEach { session ->
            val player = Bukkit.getPlayer(session.playerId)
            if (player != null) {
                player.closeInventory()
                close(player, session)
            }
        }
        sessions.clear()
    }

    @SubscribeEvent
    fun onQuit(event: PlayerQuitEvent) {
        close(event.player)
    }

    private fun addFromPlayerInventory(player: Player, session: Session, event: ClickEvent) {
        val click = event.clickEventOrNull() ?: return
        if (click.clickedInventory != player.inventory) return
        val source = click.currentItem ?: return
        if (source.type == Material.AIR) return
        val data = ItemModule.data(source)
        val definition = data?.let { ItemModule.definition(it.itemId) } as? MaterialItemDefinition
            ?: return message(player, CraftModule.settings.messages.invalidMaterial)
        val targetSlot = CraftModule.settings.ui.inputSlots.firstOrNull { it !in session.inputs }
            ?: return message(player, CraftModule.settings.messages.full)

        val moved = source.clone().also { it.amount = 1 }
        if (source.amount <= 1) {
            click.clickedInventory?.setItem(click.slot, null)
        } else {
            source.amount -= 1
            click.clickedInventory?.setItem(click.slot, source)
        }
        session.inputs[targetSlot] = Input(moved, definition)
        session.inventory?.setItem(targetSlot, moved)
        player.updateInventory()
    }

    private fun takeBack(player: Player, session: Session, slot: Int) {
        val input = session.inputs.remove(slot) ?: return
        session.inventory?.setItem(slot, null)
        giveOrDrop(player, input.item)
        player.updateInventory()
    }

    private fun cycleType(player: Player, session: Session, event: ClickEvent) {
        val types = EquipmentKind.entries
        val current = types.indexOf(session.selectedType).coerceAtLeast(0)
        val backwards = event.clickEventOrNull()?.isRightClick == true
        val next = if (backwards) (current - 1 + types.size) % types.size else (current + 1) % types.size
        session.selectedType = types[next]
        updateButtons(player, session)
    }

    private fun craft(player: Player, session: Session) {
        if (session.inputs.isEmpty()) return message(player, CraftModule.settings.messages.empty)
        val materials = session.inputs.values.map(Input::definition)
        if (CraftModule.combinedRequirements(materials) == null) {
            return message(player, CraftModule.settings.messages.incompatibleRequirements)
        }
        val result = CraftModule.create(session.selectedType, materials)
            ?: return message(player, CraftModule.settings.messages.empty)
        session.inputs.keys.forEach { session.inventory?.setItem(it, null) }
        session.inputs.clear()
        giveOrDrop(player, result)
        message(
            player,
            CraftModule.settings.messages.success
                .replace("{type}", equipmentTypeName(player, session.selectedType))
                .replace("{type-id}", session.selectedType.id),
        )
        player.updateInventory()
    }

    private fun updateButtons(player: Player, session: Session) {
        val ui = CraftModule.settings.ui
        session.inventory?.setItem(ui.typeSlot, button(player, ui.typeButton, session.selectedType))
        session.inventory?.setItem(ui.craftSlot, button(player, ui.craftButton, session.selectedType))
        session.inventory?.setItem(ui.closeSlot, button(player, ui.closeButton, session.selectedType))
    }

    private fun button(player: Player, settings: CraftButtonSettings, type: EquipmentKind): ItemStack {
        val material = requireNotNull(Material.matchMaterial(settings.material)) {
            "Validated craft button material '${settings.material}' is unavailable."
        }
        return ItemStack(material).also { item ->
            val meta = item.itemMeta ?: return@also
            meta.setDisplayName(color(replaceType(player, settings.name, type)))
            meta.lore = settings.lore.map { color(replaceType(player, it, type)) }
            meta.setModelData(settings.customModelData)
            item.itemMeta = meta
        }
    }

    private fun replaceType(player: Player, text: String, type: EquipmentKind): String {
        return LanguageModule.resolve(player, text)
            .replace("{type}", equipmentTypeName(player, type))
            .replace("{type-id}", type.id)
    }

    private fun equipmentTypeName(player: Player, type: EquipmentKind): String {
        return LanguageModule.text(player, "item.equipment-types.${type.id}")
    }

    private fun close(player: Player, expected: Session) {
        if (!sessions.remove(player.uniqueId, expected)) return
        expected.inputs.values.forEach { giveOrDrop(player, it.item) }
        expected.inputs.clear()
        expected.inventory = null
        player.updateInventory()
    }

    private fun giveOrDrop(player: Player, item: ItemStack) {
        player.inventory.addItem(item).values.forEach { overflow ->
            player.world.dropItemNaturally(player.location, overflow)
        }
    }

    private fun message(player: Player, text: String) {
        player.sendMessage(color(LanguageModule.resolve(player, text)))
    }
}
