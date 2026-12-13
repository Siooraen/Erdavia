package com.erdavia.module.item

import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.color
import com.erdavia.util.modelDataValue
import com.erdavia.util.setModelData
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.Sound
import org.bukkit.Registry
import org.bukkit.entity.Player
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import taboolib.common.platform.function.submit
import taboolib.common.platform.service.PlatformExecutor
import taboolib.module.ui.openMenu
import taboolib.module.ui.type.Chest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

object IdentifierMenu {

    private const val START_SLOT = 8

    private data class Session(
        val playerId: UUID,
        val items: LinkedHashMap<Int, ItemStack> = linkedMapOf(),
        val animationFrames: MutableMap<Int, Int> = mutableMapOf(),
        var inventory: Inventory? = null,
        var animating: Boolean = false,
        var task: PlatformExecutor.PlatformTask? = null,
    )

    private val sessions = ConcurrentHashMap<UUID, Session>()
    private val resolvedSounds = ConcurrentHashMap<String, Sound>()

    fun open(player: Player) {
        if (!ItemModule.isActive || !ItemModule.settings.identifier.enabled) return
        sessions[player.uniqueId]?.let { previous ->
            close(player, previous)
        }

        val settings = ItemModule.settings.identifier
        val session = Session(player.uniqueId)
        sessions[player.uniqueId] = session
        player.openMenu<Chest>(color(LanguageModule.resolve(player, settings.ui.title))) {
            rows(1)
            handLocked(true)
            onInventoryCreate { inventory -> session.inventory = inventory }
            set(START_SLOT, button(player, settings.ui.startButton))
            onClick { event ->
                event.isCancelled = true
                when {
                    event.rawSlot == START_SLOT -> start(player, session)
                    event.rawSlot in settings.ui.inputSlots -> takeBack(player, session, event.rawSlot)
                    event.rawSlot >= 9 -> addFromPlayerInventory(player, session, event)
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
            val player = org.bukkit.Bukkit.getPlayer(session.playerId) ?: return@forEach
            player.closeInventory()
            close(player, session)
        }
        sessions.clear()
    }

    private fun addFromPlayerInventory(
        player: Player,
        session: Session,
        event: taboolib.module.ui.ClickEvent,
    ) {
        if (session.animating) return message(player, ItemModule.settings.identifier.messages.running)
        val click = event.clickEventOrNull() ?: return
        if (click.clickedInventory != player.inventory) return
        val source = click.currentItem ?: return
        if (source.type == Material.AIR) return
        if (!isIdentifiable(source)) {
            return message(player, ItemModule.settings.identifier.messages.invalidItem)
        }
        val targetSlot = ItemModule.settings.identifier.ui.inputSlots.firstOrNull { it !in session.items }
            ?: return message(player, ItemModule.settings.identifier.messages.full)

        val moved = source.clone().also { it.amount = 1 }
        if (source.amount <= 1) {
            click.clickedInventory?.setItem(click.slot, null)
        } else {
            source.amount -= 1
            click.clickedInventory?.setItem(click.slot, source)
        }
        session.items[targetSlot] = moved
        session.inventory?.setItem(targetSlot, moved)
        player.updateInventory()
    }

    private fun takeBack(player: Player, session: Session, slot: Int) {
        if (session.animating) return message(player, ItemModule.settings.identifier.messages.running)
        val item = session.items.remove(slot) ?: return
        session.inventory?.setItem(slot, null)
        giveOrDrop(player, item)
        player.updateInventory()
    }

    private fun start(player: Player, session: Session) {
        val settings = ItemModule.settings.identifier
        if (session.animating) return message(player, settings.messages.running)
        if (session.items.isEmpty()) return message(player, settings.messages.empty)

        session.animating = true
        session.inventory?.setItem(START_SLOT, button(player, settings.ui.runningButton))
        updateAnimationItems(player, session, settings.animation)
        scheduleNextFrame(player, session, settings.animation, 0L)
    }

    private fun scheduleNextFrame(
        player: Player,
        session: Session,
        settings: IdentifierAnimationSettings,
        elapsedTicks: Long,
    ) {
        val delay = settings.interval.ticksAt(elapsedTicks)
        session.task = submit(delay = delay) {
            if (sessions[player.uniqueId] !== session || !player.isOnline) {
                session.task = null
                return@submit
            }
            val nextElapsed = elapsedTicks + delay
            updateAnimationItems(player, session, settings)
            playSound(player, settings.sound)
            if (nextElapsed >= settings.durationTicks) {
                session.task = null
                complete(player, session)
            } else {
                scheduleNextFrame(player, session, settings, nextElapsed)
            }
        }
    }

    private fun complete(player: Player, session: Session) {
        if (sessions[player.uniqueId] !== session) return
        val settings = ItemModule.settings.identifier
        var completed = 0
        session.items.forEach { (slot, item) ->
            if (ItemModule.identify(item) is IdentificationResult.Success) completed++
            session.inventory?.setItem(slot, item)
        }
        session.animating = false
        session.animationFrames.clear()
        session.inventory?.setItem(START_SLOT, button(player, settings.ui.startButton))
        playSound(player, settings.animation.completionSound)
        message(player, settings.messages.completed, "amount" to completed)
        player.updateInventory()
    }

    private fun close(player: Player, expected: Session) {
        if (!sessions.remove(player.uniqueId, expected)) return
        expected.task?.cancel()
        expected.task = null
        expected.items.values.forEach { giveOrDrop(player, it) }
        expected.items.clear()
        expected.animationFrames.clear()
        expected.inventory = null
        player.updateInventory()
    }

    private fun isIdentifiable(item: ItemStack): Boolean {
        val data = ItemModule.data(item) ?: return false
        val definition = ItemModule.definition(data.itemId) as? EquipmentItemDefinition ?: return false
        return definition.requiresIdentification
    }

    private fun animationItem(
        player: Player,
        source: ItemStack,
        settings: IdentifierAnimationSettings,
        frame: IdentifierAnimationFrame?,
    ): ItemStack {
        val rendered = ItemViewRenderer.render(source, player)
        val material = frame?.material?.let(Material::matchMaterial) ?: rendered.type
        return ItemStack(material).also { result ->
            val sourceMeta = rendered.itemMeta
            val meta = result.itemMeta ?: return@also
            if (frame?.customModelData != null) {
                meta.setModelData(frame.customModelData)
            } else if (frame == null && sourceMeta != null) {
                meta.setModelData(sourceMeta.modelDataValue())
            }
            meta.setDisplayName(color(LanguageModule.resolve(player, settings.itemName)))
            meta.lore = settings.itemLore.map { color(LanguageModule.resolve(player, it)) }
            result.itemMeta = meta
        }
    }

    private fun updateAnimationItems(player: Player, session: Session, settings: IdentifierAnimationSettings) {
        session.items.forEach { (slot, item) ->
            val previous = session.animationFrames[slot]
            val next = randomFrameIndex(settings.frames.size, previous)
            if (next == null) session.animationFrames.remove(slot) else session.animationFrames[slot] = next
            session.inventory?.setItem(slot, animationItem(player, item, settings, next?.let(settings.frames::get)))
        }
    }

    private fun randomFrameIndex(frameCount: Int, previous: Int?): Int? {
        if (frameCount == 0) return null
        require(frameCount >= 2) { "Identification animation requires at least two different materials." }
        if (previous == null || previous !in 0 until frameCount) return Random.nextInt(frameCount)
        val candidate = Random.nextInt(frameCount - 1)
        return if (candidate >= previous) candidate + 1 else candidate
    }

    private fun button(player: Player, settings: IdentifierButtonSettings): ItemStack {
        val material = requireNotNull(Material.matchMaterial(settings.material)) {
            "Validated identifier button material '${settings.material}' is unavailable."
        }
        return ItemStack(material).also { item ->
            val meta = item.itemMeta ?: return@also
            meta.setDisplayName(color(LanguageModule.resolve(player, settings.name)))
            meta.lore = settings.lore.map { color(LanguageModule.resolve(player, it)) }
            meta.setModelData(settings.customModelData)
            item.itemMeta = meta
        }
    }

    private fun playSound(player: Player, settings: IdentifierSoundSettings) {
        val sound = resolveSound(settings.name)
        player.playSound(player.location, sound, settings.volume, settings.pitch)
    }

    private fun resolveSound(configuredName: String): Sound {
        return resolvedSounds.computeIfAbsent(configuredName) { name ->
            val key = requireNotNull(NamespacedKey.fromString(name)) {
                "Validated identifier sound key '$name' is unavailable."
            }
            requireNotNull(Registry.SOUNDS[key]) { "Validated identifier sound '$name' is unavailable." }
        }
    }

    private fun giveOrDrop(player: Player, item: ItemStack) {
        player.inventory.addItem(item).values.forEach { overflow ->
            player.world.dropItemNaturally(player.location, overflow)
        }
    }

    private fun message(player: Player, message: IdentifierMessage, vararg replacements: Pair<String, Any?>) {
        if (!message.enabled) return
        val rendered = replacements.fold(LanguageModule.resolve(player, message.text)) { value, (key, replacement) ->
            value.replace("{$key}", replacement?.toString().orEmpty())
        }
        player.sendMessage(color(rendered))
    }
}
