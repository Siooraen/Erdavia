package com.erdavia.module.badge

import com.erdavia.module.language.LanguageModule
import com.erdavia.module.player.PlayerModule
import com.erdavia.util.CommandUtil.color
import com.erdavia.util.CommandUtil.localized
import com.erdavia.util.setModelData
import org.bukkit.Bukkit
import org.bukkit.ChatColor
import org.bukkit.Material
import org.bukkit.OfflinePlayer
import org.bukkit.entity.Player
import org.bukkit.event.player.AsyncPlayerChatEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.SkullMeta
import taboolib.common.platform.event.EventPriority
import taboolib.common.platform.event.SubscribeEvent
import taboolib.common.platform.function.submit
import taboolib.module.ui.openMenu
import taboolib.module.ui.type.Chest
import taboolib.module.ui.type.PageableChest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object BadgeMenus {

    private enum class InputType {
        CREATE_ID,
        NAME,
        LORE,
        OBTAIN_METHOD,
        CUSTOM_MODEL_DATA,
    }

    private data class PendingInput(
        val type: InputType,
        val badgeId: String? = null,
    )

    private val pendingInputs = ConcurrentHashMap<UUID, PendingInput>()

    fun openAdmin(player: Player) {
        if (!BadgeModule.isActive) {
            player.localized("badge.messages.disabled")
            return
        }
        val ui = BadgeModule.settings.adminList
        player.openMenu<PageableChest<BadgeDefinition>>(color(LanguageModule.resolve(player, ui.page.title))) {
            configurePage(ui.page.copy(slots = ui.page.slots.filter { it != ui.addSlot }), player)
            elements { BadgeModule.all() }
            onGenerate { _, badge, _, _ -> badgeItem(player, badge, admin = true) }
            onClick { event, badge ->
                event.isCancelled = true
                openEditor(player, badge.id)
            }
            set(ui.addSlot, namedItem(player, "add", "add")) {
                beginInput(player, PendingInput(InputType.CREATE_ID), LanguageModule.text(player, "badge.prompts.create-id"))
            }
        }
    }

    fun openOwned(player: Player) {
        if (!BadgeModule.isActive) {
            player.localized("badge.messages.disabled")
            return
        }
        val ui = BadgeModule.settings.ownedList
        val owned = PlayerModule.get(player).badges.mapNotNull(BadgeModule::get)
        player.openMenu<PageableChest<BadgeDefinition>>(color(LanguageModule.resolve(player, ui.title))) {
            configurePage(ui, player)
            elements { owned }
            onGenerate { _, badge, _, _ -> badgeItem(player, badge, admin = false) }
            onClick { event, _ -> event.isCancelled = true }
        }
    }

    fun openEditor(player: Player, badgeId: String) {
        val badge = BadgeModule.get(badgeId)
        if (badge == null) {
            player.localized("badge.messages.missing")
            openAdmin(player)
            return
        }
        val ui = BadgeModule.settings.editor
        val plainName = ChatColor.stripColor(color(LanguageModule.resolve(player, badge.name))).orEmpty()
        player.openMenu<Chest>(color(LanguageModule.resolve(player, ui.title).replace("{name}", plainName))) {
            rows(ui.rows)
            handLocked(true)
            onClick { event -> event.isCancelled = true }
            set(ui.previewSlot, badgeItem(player, badge, admin = true))
            set(ui.nameSlot, namedItem(player, "name", "edit-name")) {
                beginInput(player, PendingInput(InputType.NAME, badge.id), LanguageModule.text(player, "badge.prompts.name"))
            }
            set(ui.loreSlot, namedItem(player, "lore", "edit-lore")) {
                val separator = BadgeModule.settings.loreSeparator
                beginInput(
                    player,
                    PendingInput(InputType.LORE, badge.id),
                    LanguageModule.text(
                        player,
                        "badge.prompts.lore",
                        "separator" to separator,
                        "clear-word" to LanguageModule.resolve(player, BadgeModule.settings.inputClearWord),
                    ),
                )
            }
            set(
                ui.raritySlot,
                namedItem(
                    player,
                    "rarity",
                    "edit-rarity",
                    listOf(
                        LanguageModule.text(player, "badge.ui.rarity-current", "rarity" to rarityText(player, badge)),
                        LanguageModule.text(player, "badge.ui.rarity-next"),
                    ),
                ),
            ) {
                BadgeModule.update(badge.id) { definition ->
                    definition.rarity = BadgeModule.settings.nextRarity(definition.rarity).id
                }
                submit(delay = 1) { openEditor(player, badge.id) }
            }
            set(
                ui.obtainSlot,
                namedItem(
                    player,
                    "obtain",
                    "edit-obtain",
                    listOf(LanguageModule.text(player, "badge.ui.obtain-current", "method" to badge.obtainMethod)),
                ),
            ) {
                beginInput(player, PendingInput(InputType.OBTAIN_METHOD, badge.id), LanguageModule.text(player, "badge.prompts.obtain"))
            }
            set(
                ui.customModelDataSlot,
                namedItem(
                    player,
                    "custom-model-data",
                    "edit-custom-model-data",
                    listOf(
                        LanguageModule.text(
                            player,
                            "badge.ui.model-current",
                            "value" to (badge.customModelData ?: LanguageModule.text(player, "common.unset")),
                        ),
                        LanguageModule.text(
                            player,
                            "badge.ui.model-clear",
                            "clear-word" to LanguageModule.resolve(player, BadgeModule.settings.inputClearWord),
                        ),
                    ),
                ),
            ) {
                beginInput(
                    player,
                    PendingInput(InputType.CUSTOM_MODEL_DATA, badge.id),
                    LanguageModule.text(
                        player,
                        "badge.prompts.model",
                        "clear-word" to LanguageModule.resolve(player, BadgeModule.settings.inputClearWord),
                    ),
                )
            }
            set(ui.playersSlot, namedItem(player, "players", "manage-players")) {
                openPlayerSelector(player, badge.id)
            }
            set(ui.deleteSlot, namedItem(player, "delete", "delete")) {
                openDeleteConfirmation(player, badge.id)
            }
            set(ui.backSlot, namedItem(player, "back", "back")) {
                openAdmin(player)
            }
        }
    }

    private fun openPlayerSelector(player: Player, badgeId: String) {
        val badge = BadgeModule.get(badgeId)
        if (badge == null) {
            player.localized("badge.messages.missing")
            openAdmin(player)
            return
        }
        val ui = BadgeModule.settings.playerList
        val players = Bukkit.getOfflinePlayers()
            .filter { it.hasPlayedBefore() || it.isOnline }
            .sortedBy { it.name?.lowercase().orEmpty() }
        val plainName = ChatColor.stripColor(color(LanguageModule.resolve(player, badge.name))).orEmpty()
        val title = color(LanguageModule.resolve(player, ui.title).replace("{name}", plainName))

        player.openMenu<PageableChest<OfflinePlayer>>(title) {
            configurePage(ui, player) { openEditor(player, badge.id) }
            elements { players }
            onGenerate { _, target, _, _ -> playerItem(player, target, badge.id) }
            onClick { event, target ->
                event.isCancelled = true
                val data = PlayerModule.load(target.uniqueId)
                if (data == null) {
                    player.localized("badge.messages.player-data-missing", "player" to (target.name ?: target.uniqueId))
                    return@onClick
                }
                if (data.hasBadge(badge.id)) {
                    PlayerModule.revokeBadge(target.uniqueId, badge.id)
                    player.localized(
                        "badge.messages.revoked-admin",
                        "player" to (target.name ?: target.uniqueId),
                        "badge" to badge.id,
                    )
                    target.player?.localized("badge.messages.revoked-player", "badge" to badge.name)
                } else {
                    PlayerModule.grantBadge(target.uniqueId, badge.id)
                    player.localized(
                        "badge.messages.granted-admin",
                        "player" to (target.name ?: target.uniqueId),
                        "badge" to badge.id,
                    )
                    target.player?.localized("badge.messages.granted-player", "badge" to badge.name)
                }
                submit(delay = 1) { openPlayerSelector(player, badge.id) }
            }
        }
    }

    private fun openDeleteConfirmation(player: Player, badgeId: String) {
        val badge = BadgeModule.get(badgeId) ?: return openAdmin(player)
        val plainName = ChatColor.stripColor(color(LanguageModule.resolve(player, badge.name))).orEmpty()
        player.openMenu<Chest>(LanguageModule.text(player, "badge.ui.delete-title", "name" to plainName)) {
            rows(3)
            handLocked(true)
            onClick { event -> event.isCancelled = true }
            set(11, namedItem(player, "confirm", "confirm-delete")) {
                if (BadgeModule.delete(badge.id)) {
                    player.localized("badge.messages.deleted", "badge" to badge.id)
                }
                openAdmin(player)
            }
            set(15, namedItem(player, "cancel", "cancel-delete")) {
                openEditor(player, badge.id)
            }
        }
    }

    private fun <T> PageableChest<T>.configurePage(
        ui: PageableUiSettings,
        player: Player,
        closeAction: (() -> Unit)? = null,
    ) {
        rows(ui.rows)
        handLocked(true)
        menuLocked(true)
        slots(ui.slots.filter { it != ui.previousSlot && it != ui.nextSlot && it != ui.closeSlot })
        setPreviousPage(ui.previousSlot) { _, hasPreviousPage ->
            if (hasPreviousPage) namedItem(player, "previous", "previous") else ItemStack(Material.AIR)
        }
        setNextPage(ui.nextSlot) { _, hasNextPage ->
            if (hasNextPage) namedItem(player, "next", "next") else ItemStack(Material.AIR)
        }
        val closeItem = if (closeAction == null) {
            namedItem(player, "close", "close")
        } else {
            namedItem(player, "back", "back")
        }
        set(ui.closeSlot, closeItem) {
            if (closeAction == null) player.closeInventory() else closeAction()
        }
    }

    private fun badgeItem(player: Player, badge: BadgeDefinition, admin: Boolean): ItemStack {
        val rarity = BadgeModule.settings.rarity(badge.rarity)
        val templates = BadgeModule.settings.loreTemplate +
            if (admin) BadgeModule.settings.adminLoreTemplate else emptyList()
        val lore = BadgeLoreRenderer.render(templates, badge, rarity, player.uniqueId)
        return item(
            "PAPER",
            "${rarity.color}${LanguageModule.resolve(player, badge.name)}",
            lore,
            badge.customModelData,
        )
    }

    private fun playerItem(viewer: Player, player: OfflinePlayer, badgeId: String): ItemStack {
        val hasBadge = PlayerModule.load(player.uniqueId)?.hasBadge(badgeId) == true
        val playerName = player.name ?: player.uniqueId.toString()
        val result = item(
            BadgeModule.settings.material("player"),
            if (hasBadge) "&a$playerName" else "&f$playerName",
            listOf(
                LanguageModule.text(viewer, if (hasBadge) "badge.ui.player-owned" else "badge.ui.player-missing"),
                LanguageModule.text(viewer, if (hasBadge) "badge.ui.click-revoke" else "badge.ui.click-grant"),
            ),
        )
        if (result.itemMeta is SkullMeta) {
            val meta = result.itemMeta as SkullMeta
            meta.owningPlayer = player
            result.itemMeta = meta
        }
        return result
    }

    private fun namedItem(
        player: Player,
        materialKey: String,
        textKey: String,
        lore: List<String> = emptyList(),
    ): ItemStack {
        return item(
            BadgeModule.settings.material(materialKey),
            LanguageModule.resolve(player, BadgeModule.settings.text(textKey)),
            lore,
        )
    }

    private fun item(
        materialName: String,
        name: String,
        lore: List<String> = emptyList(),
        customModelData: Int? = null,
    ): ItemStack {
        val material = requireNotNull(Material.matchMaterial(materialName)) {
            "Validated badge material '$materialName' is unavailable."
        }
        return ItemStack(material).also { stack ->
            val meta = stack.itemMeta ?: return@also
            meta.setDisplayName(color(name))
            meta.lore = lore.map(::color)
            meta.setModelData(customModelData)
            stack.itemMeta = meta
        }
    }

    private fun rarityText(player: Player, badge: BadgeDefinition): String {
        val rarity = BadgeModule.settings.rarity(badge.rarity)
        return LanguageModule.resolve(player, rarity.displayName)
    }

    private fun beginInput(player: Player, input: PendingInput, prompt: String) {
        pendingInputs[player.uniqueId] = input
        player.closeInventory()
        player.sendMessage(color(prompt))
        player.localized(
            "badge.prompts.cancel-hint",
            "word" to LanguageModule.resolve(player, BadgeModule.settings.inputCancelWord),
        )
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    fun onChat(event: AsyncPlayerChatEvent) {
        val input = pendingInputs.remove(event.player.uniqueId) ?: return
        event.isCancelled = true
        val message = event.message.trim()
        submit {
            handleInput(event.player, input, message)
        }
    }

    @SubscribeEvent
    fun onQuit(event: PlayerQuitEvent) {
        pendingInputs.remove(event.player.uniqueId)
    }

    private fun handleInput(player: Player, input: PendingInput, message: String) {
        if (message.equals(LanguageModule.resolve(player, BadgeModule.settings.inputCancelWord), ignoreCase = true)) {
            player.localized("badge.messages.cancelled")
            return reopen(player, input)
        }
        when (input.type) {
            InputType.CREATE_ID -> createBadgeFromInput(player, message)
            InputType.NAME -> updateNameFromInput(player, input.badgeId, message)
            InputType.LORE -> updateLoreFromInput(player, input.badgeId, message)
            InputType.OBTAIN_METHOD -> updateObtainMethodFromInput(player, input.badgeId, message)
            InputType.CUSTOM_MODEL_DATA -> updateCustomModelDataFromInput(player, input.badgeId, message)
        }
    }

    private fun createBadgeFromInput(player: Player, message: String) {
        val id = BadgeModule.normalizeId(message)
        when {
            id == null -> {
                player.localized("badge.messages.invalid-id")
                openAdmin(player)
            }
            BadgeModule.get(id) != null -> {
                player.localized("badge.messages.duplicate-id", "badge" to id)
                openAdmin(player)
            }
            else -> {
                BadgeModule.create(id)
                player.localized("badge.messages.created", "badge" to id)
                openEditor(player, id)
            }
        }
    }

    private fun updateNameFromInput(player: Player, badgeId: String?, message: String) {
        val id = badgeId ?: return openAdmin(player)
        val visible = ChatColor.stripColor(color(message)).orEmpty()
        if (visible.isBlank() || visible.length > 64) {
            player.localized("badge.messages.invalid-name")
        } else {
            BadgeModule.update(id) { it.name = message }
            player.localized("badge.messages.name-updated")
        }
        openEditor(player, id)
    }

    private fun updateLoreFromInput(player: Player, badgeId: String?, message: String) {
        val id = badgeId ?: return openAdmin(player)
        val separator = BadgeModule.settings.loreSeparator
        val lines = if (message.equals(LanguageModule.resolve(player, BadgeModule.settings.inputClearWord), ignoreCase = true)) {
            emptyList()
        } else {
            message.split(separator)
                .map(String::trim)
                .filter(String::isNotEmpty)
                .take(10)
                .map { it.take(80) }
        }
        BadgeModule.update(id) { it.lore = lines.toMutableList() }
        player.localized("badge.messages.lore-updated")
        openEditor(player, id)
    }

    private fun updateObtainMethodFromInput(player: Player, badgeId: String?, message: String) {
        val id = badgeId ?: return openAdmin(player)
        if (message.isBlank()) {
            player.localized("badge.messages.invalid-obtain")
        } else {
            BadgeModule.update(id) { it.obtainMethod = message.take(120) }
            player.localized("badge.messages.obtain-updated")
        }
        openEditor(player, id)
    }

    private fun updateCustomModelDataFromInput(player: Player, badgeId: String?, message: String) {
        val id = badgeId ?: return openAdmin(player)
        val clearWord = LanguageModule.resolve(player, BadgeModule.settings.inputClearWord)
        val value = when {
            message.equals(clearWord, ignoreCase = true) || message == "0" -> null
            else -> message.toIntOrNull()?.takeIf { it > 0 }
        }
        if (value == null && message != "0" && !message.equals(clearWord, ignoreCase = true)) {
            player.localized("badge.messages.invalid-model")
        } else {
            BadgeModule.update(id) { it.customModelData = value }
            if (value == null) {
                player.localized("badge.messages.model-cleared")
            } else {
                player.localized("badge.messages.model-updated", "value" to value)
            }
        }
        openEditor(player, id)
    }

    private fun reopen(player: Player, input: PendingInput) {
        val id = input.badgeId
        if (id == null || BadgeModule.get(id) == null) openAdmin(player) else openEditor(player, id)
    }
}
