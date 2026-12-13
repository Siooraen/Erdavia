package com.erdavia.module.player

import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.color
import com.erdavia.util.CommandUtil.localized
import com.erdavia.util.setModelData
import com.erdavia.util.ItemDisplayUtil
import org.bukkit.Bukkit
import org.bukkit.potion.PotionEffect
import org.bukkit.potion.PotionEffectType
import org.bukkit.entity.Player as BukkitPlayer
import org.bukkit.inventory.ItemStack
import taboolib.common.platform.function.submit
import taboolib.module.ui.openMenu
import taboolib.module.ui.type.Chest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Mandatory login profile selector and the normal in-game profile manager. */
object PlayerProfileMenu {

    private enum class Screen { ROOT, CLASS, DELETE, INPUT, TRASH }

    private data class Session(
        val mandatory: Boolean,
        var screen: Screen,
        var revision: Long = 0,
        var blindnessCaptured: Boolean = false,
        var previousBlindness: PotionEffect? = null,
    )

    private val sessions = ConcurrentHashMap<UUID, Session>()

    fun open(player: BukkitPlayer) {
        PlayerModule.enterProfileSelection(player)
        sessions.compute(player.uniqueId) { _, current ->
            (current ?: Session(true, Screen.ROOT)).also { it.screen = Screen.ROOT }
        }
        openRoot(player)
    }

    fun openRequired(player: BukkitPlayer) {
        sessions.compute(player.uniqueId) { _, current ->
            (current ?: Session(true, Screen.ROOT)).also { it.screen = Screen.ROOT }
        }
        openRoot(player)
    }

    fun openClassSelection(player: BukkitPlayer) {
        val session = sessions.computeIfAbsent(player.uniqueId) {
            PlayerModule.enterProfileSelection(player)
            Session(true, Screen.CLASS)
        }
        session.screen = Screen.CLASS
        applyBlindness(player, session)
        val revision = ++session.revision
        val settings = PlayerModule.currentSettings.profileUi
        player.openMenu<Chest>(text(player, "player.profile.ui.class-title")) {
            rows(settings.classRows)
            handLocked(true)
            onClick { it.isCancelled = true }
            PlayerClass.entries.forEach { playerClass ->
                val configured = settings.classIcons.getValue(playerClass)
                set(
                    configured.slot,
                    icon(
                        configured.icon,
                        text(
                            player,
                            "player.profile.ui.class-name",
                            "class" to className(player, playerClass),
                            "class-id" to playerClass.id,
                        ),
                        LanguageModule.text(
                            player,
                            "player.profile.ui.class-lore",
                            "class" to className(player, playerClass),
                            "class-id" to playerClass.id,
                        ).lines(),
                    ),
                ) {
                    play(player, "class-select")
                    createWithClass(player, playerClass)
                }
            }
            set(
                settings.classBackSlot,
                icon(
                    settings.classBackIcon,
                    text(player, "player.profile.ui.back-name"),
                    text(player, "player.profile.ui.back-lore").lines(),
                ),
            ) { play(player, "class-back"); transition(player, Screen.ROOT, ::openRoot) }
            onClose { enforce(player, session, revision, Screen.CLASS) }
        }
    }

    fun forget(playerId: UUID) {
        sessions.remove(playerId)
    }

    fun closeAll() {
        val players = sessions.keys.mapNotNull(Bukkit::getPlayer)
        players.forEach { player -> sessions[player.uniqueId]?.let { clearBlindness(player, it) } }
        sessions.clear()
        players.forEach(BukkitPlayer::closeInventory)
    }

    private fun openRoot(player: BukkitPlayer) {
        val session = sessions.computeIfAbsent(player.uniqueId) {
            Session(PlayerModule.requiresProfileSelection(player), Screen.ROOT)
        }
        session.screen = Screen.ROOT
        applyBlindness(player, session)
        val revision = ++session.revision
        val settings = PlayerModule.currentSettings
        val ui = settings.profileUi
        val data = PlayerModule.accountData(player)
        val profiles = data?.profiles().orEmpty()
        player.openMenu<Chest>(text(player, "player.profile.ui.title")) {
            rows(ui.rows)
            handLocked(true)
            onClick { it.isCancelled = true }
            profiles.take(ui.profileSlots.size).forEachIndexed { index, profile ->
                val configured = ui.classIcons.getValue(profile.playerClass).icon
                set(ui.profileSlots[index], profileIcon(player, profile, configured)) {
                    val click = clickEventOrNull()
                    when {
                        click?.isShiftClick == true && click.isRightClick -> { play(player, "profile-delete"); openDelete(player, profile.id) }
                        click?.isRightClick == true -> { play(player, "profile-rename"); rename(player, profile.id) }
                        else -> { play(player, "profile-select"); select(player, profile.id) }
                    }
                }
            }
            if ((data?.profileCount() ?: profiles.size) < settings.maximumProfiles) {
                set(
                    ui.createSlot,
                    icon(
                        ui.createIcon,
                        text(player, "player.profile.ui.create-name"),
                        text(player, "player.profile.ui.create-lore").lines(),
                    ),
                ) { play(player, "create"); transition(player, Screen.CLASS) { openClassSelection(it) } }
            }
            set(
                ui.infoSlot,
                icon(
                    ui.infoIcon,
                    text(player, "player.profile.ui.info-name"),
                    text(
                        player,
                        "player.profile.ui.info-lore",
                        "count" to profiles.size,
                        "maximum" to settings.maximumProfiles,
                    ).lines(),
                ),
            ) { play(player, "info") }
            if (data != null) {
                set(settings.trash.entrySlot, settings.trash.entryIcon.item(player)) { play(player, "trash"); openTrash(player) }
            }
            onClose { enforce(player, session, revision, Screen.ROOT) }
        }
    }

    private fun select(player: BukkitPlayer, profileId: String) {
        val result = PlayerModule.switchProfile(player, profileId)
        when (result) {
            is PlayerProfileOperationResult.Success, PlayerProfileOperationResult.AlreadyActive -> {
                sessions[player.uniqueId]?.let { clearBlindness(player, it) }
                sessions.remove(player.uniqueId)
                player.closeInventory()
                val selected = PlayerModule.accountData(player)?.profiles()?.first { it.id == profileId }
                    ?: return
                player.localized(
                    "player.profile.ui.selected",
                    "id" to profileId,
                    "name" to resolveName(player, selected.displayName),
                )
            }
            else -> messageResult(player, result)
        }
    }

    private fun createWithClass(player: BukkitPlayer, playerClass: PlayerClass) {
        when (val result = PlayerModule.createGeneratedProfile(player, playerClass)) {
            is PlayerProfileOperationResult.Success -> {
                val profile = PlayerModule.accountData(player)?.profiles()?.first { it.id == result.profileId }
                    ?: return
                player.localized(
                    "player.profile.created",
                    "id" to result.profileId,
                    "name" to resolveName(player, profile.displayName),
                    "class" to className(player, profile.playerClass),
                )
                transition(player, Screen.ROOT, ::openRoot)
            }
            else -> messageResult(player, result)
        }
    }

    private fun rename(player: BukkitPlayer, profileId: String) {
        val session = sessions[player.uniqueId] ?: return
        session.screen = Screen.INPUT
        PlayerProfileInputController.requestRename(player, profileId)
    }

    private fun openDelete(player: BukkitPlayer, profileId: String) {
        val session = sessions[player.uniqueId] ?: return
        val profile = PlayerModule.accountData(player)?.profiles()?.firstOrNull { it.id == profileId }
            ?: return player.localized("player.profile.missing")
        session.screen = Screen.DELETE
        applyBlindness(player, session)
        val revision = ++session.revision
        val ui = PlayerModule.currentSettings.profileUi
        player.openMenu<Chest>(text(player, "player.profile.ui.delete-title")) {
            rows(ui.deleteRows)
            handLocked(true)
            onClick { it.isCancelled = true }
            set(ui.deletePreviewSlot, profileIcon(player, profile, ui.classIcons.getValue(profile.playerClass).icon))
            set(
                ui.deleteConfirmSlot,
                icon(
                    ui.deleteConfirmIcon,
                    text(player, "player.profile.ui.delete-confirm-name"),
                    text(player, "player.profile.ui.delete-confirm-lore").lines(),
                ),
            ) {
                play(player, "delete-confirm")
                val result = PlayerModule.deleteProfile(player, profileId)
                if (result is PlayerProfileOperationResult.Success) {
                    player.localized("player.profile.deleted", "id" to profileId)
                    transition(player, Screen.ROOT, ::openRoot)
                } else {
                    messageResult(player, result)
                    transition(player, Screen.ROOT, ::openRoot)
                }
            }
            set(
                ui.deleteCancelSlot,
                icon(
                    ui.deleteCancelIcon,
                    text(player, "player.profile.ui.delete-cancel-name"),
                    text(player, "player.profile.ui.delete-cancel-lore").lines(),
                ),
            ) { play(player, "delete-cancel"); transition(player, Screen.ROOT, ::openRoot) }
            onClose { enforce(player, session, revision, Screen.DELETE) }
        }
    }

    private fun openTrash(player: BukkitPlayer, requestedPage: Int = 0) {
        val session = sessions[player.uniqueId] ?: return
        session.screen = Screen.TRASH
        applyBlindness(player, session)
        val revision = ++session.revision
        val settings = PlayerModule.currentSettings.trash
        // Trash belongs to the account, not to the currently attached profile. During
        // profile selection (including the first login) PlayerModule.get(player) is
        // intentionally unavailable, so use the account aggregate instead.
        val data = PlayerModule.accountData(player) ?: run {
            transition(player, Screen.ROOT, ::openRoot)
            return
        }
        val entries = data.trash().filter { it.expiresAt > System.currentTimeMillis() }
        val pages = ((entries.size + settings.menu.contentSlots.size - 1) / settings.menu.contentSlots.size).coerceAtLeast(1)
        val page = requestedPage.coerceIn(0, pages - 1)
        val title = LanguageModule.resolve(player, settings.menu.title)
            .replace("{page}", (page + 1).toString()).replace("{pages}", pages.toString())
        player.openMenu<Chest>(color(title)) {
            rows(settings.menu.rows)
            handLocked(true)
            onClick { it.isCancelled = true }
            entries.drop(page * settings.menu.contentSlots.size).take(settings.menu.contentSlots.size)
                .forEachIndexed { index, entry ->
                    set(settings.menu.contentSlots[index], settings.profileIcon.item(player,
                        "name" to resolveName(player, entry.profile.displayName), "id" to entry.profile.id,
                        "seconds" to ((entry.expiresAt - System.currentTimeMillis()).coerceAtLeast(0) / 1000))) {
                        play(player, "trash-restore")
                        val result = PlayerModule.restoreProfile(player, entry.profile.id)
                        if (result is PlayerProfileOperationResult.Success) player.localized("player.trash.restored")
                        else messageResult(player, result)
                        openTrash(player, page)
                    }
                }
            settings.menu.buttons.forEach { button ->
                set(button.slot, button.icon.item(player, "page" to page + 1, "pages" to pages)) {
                    button.sound.play(player)
                    when (button.action) {
                        "previous" -> openTrash(player, page - 1)
                        "next" -> openTrash(player, page + 1)
                        "back" -> transition(player, Screen.ROOT, ::openRoot)
                    }
                }
            }
            onClose { enforce(player, session, revision, Screen.TRASH) }
        }
    }

    private fun profileIcon(
        player: BukkitPlayer,
        profile: PlayerProfileSummary,
        configured: ProfileUiIconSettings,
    ): ItemStack {
        return icon(
            configured,
            text(
                player,
                "player.profile.ui.profile-name",
                "name" to resolveName(player, profile.displayName),
                "id" to profile.id,
            ),
            text(
                player,
                "player.profile.ui.profile-lore",
                "id" to profile.id,
                "name" to resolveName(player, profile.displayName),
                "class" to className(player, profile.playerClass),
                "class-id" to profile.playerClass.id,
                "level" to profile.level,
            ).lines(),
        )
    }

    private fun enforce(player: BukkitPlayer, closedSession: Session, revision: Long, expected: Screen) {
        submit(delay = 1L) {
            val session = sessions[player.uniqueId] ?: return@submit
            if (!player.isOnline || session !== closedSession || session.revision != revision ||
                session.screen != expected) return@submit
            if (!session.mandatory || !PlayerModule.requiresProfileSelection(player)) {
                sessions.remove(player.uniqueId)
                return@submit
            }
            when (expected) {
                Screen.CLASS -> openClassSelection(player)
                else -> openRoot(player)
            }
        }
    }

    private fun applyBlindness(player: BukkitPlayer, session: Session) {
        val blindness = PlayerModule.currentSettings.profileUi.blindness ?: return
        if (!blindness.enabled) return
        if (!session.blindnessCaptured) {
            session.previousBlindness = player.getPotionEffect(PotionEffectType.BLINDNESS)
            session.blindnessCaptured = true
        }
        player.addPotionEffect(
            PotionEffect(PotionEffectType.BLINDNESS, Int.MAX_VALUE, blindness.amplifier, false, false, false),
            true,
        )
    }

    private fun clearBlindness(player: BukkitPlayer, session: Session) {
        if (!session.blindnessCaptured) return
        player.removePotionEffect(PotionEffectType.BLINDNESS)
        session.previousBlindness?.let { player.addPotionEffect(it, true) }
        session.blindnessCaptured = false
        session.previousBlindness = null
    }

    private fun transition(player: BukkitPlayer, screen: Screen, open: (BukkitPlayer) -> Unit) {
        sessions[player.uniqueId]?.screen = screen
        open(player)
    }

    private fun messageResult(player: BukkitPlayer, result: PlayerProfileOperationResult) {
        val key = when (result) {
            PlayerProfileOperationResult.InvalidId -> "invalid-id"
            PlayerProfileOperationResult.InvalidName -> "invalid-name"
            PlayerProfileOperationResult.Missing -> "missing"
            PlayerProfileOperationResult.Limit -> "limit"
            PlayerProfileOperationResult.ActiveDelete -> "active-delete"
            PlayerProfileOperationResult.TrashFull -> "trash-full"
            PlayerProfileOperationResult.Expired -> "expired"
            PlayerProfileOperationResult.InventoryBusy -> "inventory-busy"
            PlayerProfileOperationResult.AlreadyActive -> "already-active"
            PlayerProfileOperationResult.NoActiveProfile -> "no-active-profile"
            PlayerProfileOperationResult.StorageFailure -> "storage-failure"
            is PlayerProfileOperationResult.Success -> return
        }
        player.localized("player.profile.$key")
    }

    private fun icon(settings: ProfileUiIconSettings, name: String, lore: List<String>): ItemStack {
        return ItemStack(settings.material).also { item ->
            val meta = item.itemMeta ?: return@also
            meta.setDisplayName(color(name))
            meta.lore = lore.map(::color)
            meta.setModelData(settings.customModelData)
            ItemDisplayUtil.hideVanillaData(meta)
            item.itemMeta = meta
        }
    }

    private fun play(player: BukkitPlayer, key: String) {
        PlayerModule.currentSettings.profileUi.sounds[key]?.takeIf { it.enabled }
            ?.let { player.playSound(player.location, it.sound, it.volume, it.pitch) }
    }

    private fun text(player: BukkitPlayer, key: String, vararg replacements: Pair<String, Any?>): String {
        return LanguageModule.text(player, key, *replacements)
    }

    private fun className(player: BukkitPlayer, playerClass: PlayerClass): String {
        return LanguageModule.text(player, "item.classes.${playerClass.id}")
    }

    private fun resolveName(player: BukkitPlayer, value: String): String = LanguageModule.resolve(player, value)
}
