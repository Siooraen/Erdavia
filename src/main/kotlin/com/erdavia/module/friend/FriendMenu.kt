package com.erdavia.module.friend

import com.erdavia.module.language.LanguageModule
import com.erdavia.module.player.AccountDirectory
import com.erdavia.util.CommandUtil.color
import com.erdavia.util.CommandUtil.localized
import com.erdavia.util.setModelData
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.SkullMeta
import taboolib.module.ui.openMenu
import taboolib.module.ui.type.Chest
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil

object FriendMenu {

    private data class Session(var screen: FriendScreen, var page: Int, var revision: Long = 0)
    private data class Entry(val playerId: UUID, val request: FriendRequest? = null)
    private val sessions = ConcurrentHashMap<UUID, Session>()

    fun open(player: Player, screen: FriendScreen = FriendScreen.FRIENDS, requestedPage: Int = 0) {
        if (!FriendModule.isActive) return player.localized("friend.messages.disabled")
        val session = sessions.computeIfAbsent(player.uniqueId) { Session(screen, 0) }
        session.screen = screen
        val entries = entries(player, screen)
        val slots = FriendModule.settings.ui.playerSlots
        val pageCount = ceil(entries.size.toDouble() / slots.size).toInt().coerceAtLeast(1)
        val page = requestedPage.coerceIn(0, pageCount - 1)
        session.page = page
        val revision = ++session.revision
        val ui = FriendModule.settings.ui
        val screenSettings = ui.screens.getValue(screen)
        val title = render(player, screenSettings.title, "page" to page + 1, "pages" to pageCount)
        player.openMenu<Chest>(title) {
            rows(ui.rows)
            handLocked(true)
            onClick { it.isCancelled = true }
            entries.drop(page * slots.size).take(slots.size).forEachIndexed { index, entry ->
                set(slots[index], head(player, screen, entry)) {
                    val click = clickEventOrNull()
                    when (screen) {
                        FriendScreen.FRIENDS -> if (click?.isShiftClick == true && click.isRightClick) {
                            openDelete(player, entry.playerId, session, page)
                        }
                        FriendScreen.INCOMING -> if (click?.isRightClick == true) {
                            apply(player, FriendModule.deny(player.uniqueId, entry.playerId), "denied", entry.playerId)
                            open(player, screen, page)
                        } else {
                            apply(player, FriendModule.accept(player.uniqueId, entry.playerId), "accepted", entry.playerId)
                            open(player, screen, page)
                        }
                        FriendScreen.OUTGOING -> if (click?.isRightClick == true) {
                            apply(player, FriendModule.cancel(player.uniqueId, entry.playerId), "cancelled", entry.playerId)
                            open(player, screen, page)
                        }
                    }
                }
            }
            if (ui.previous.enabled && page > 0) {
                set(ui.previous.slot, ui.previous.icon.item(player, "page" to page, "pages" to pageCount)) {
                    open(player, screen, page - 1)
                }
            }
            if (ui.next.enabled && page + 1 < pageCount) {
                set(ui.next.slot, ui.next.icon.item(player, "page" to page + 2, "pages" to pageCount)) {
                    open(player, screen, page + 1)
                }
            }
            ui.tabs.forEach { (target, tab) ->
                set(tab.slot, tab.icon.item(player, "count" to entries(player, target).size)) {
                    if (target != screen) open(player, target, 0)
                }
            }
            onClose {
                val current = sessions[player.uniqueId]
                if (current === session && current.revision == revision) sessions.remove(player.uniqueId)
            }
        }
    }

    fun forget(playerId: UUID) { sessions.remove(playerId) }

    fun closeAll() {
        val players = sessions.keys.mapNotNull(Bukkit::getPlayer)
        sessions.clear()
        players.forEach(Player::closeInventory)
    }

    private fun openDelete(player: Player, targetId: UUID, session: Session, returnPage: Int) {
        val settings = FriendModule.settings.ui.delete
        val revision = ++session.revision
        player.openMenu<Chest>(render(player, settings.title, "player" to FriendModule.knownName(targetId))) {
            rows(settings.rows)
            handLocked(true)
            onClick { it.isCancelled = true }
            set(settings.previewSlot, head(player, FriendScreen.FRIENDS, Entry(targetId)))
            set(settings.confirmSlot, settings.confirmIcon.item(player, "player" to FriendModule.knownName(targetId))) {
                apply(player, FriendModule.remove(player.uniqueId, targetId), "removed", targetId)
                open(player, FriendScreen.FRIENDS, returnPage)
            }
            set(settings.cancelSlot, settings.cancelIcon.item(player, "player" to FriendModule.knownName(targetId))) {
                open(player, FriendScreen.FRIENDS, returnPage)
            }
            onClose {
                val current = sessions[player.uniqueId]
                if (current === session && current.revision == revision) sessions.remove(player.uniqueId)
            }
        }
    }

    private fun entries(viewer: Player, screen: FriendScreen): List<Entry> = when (screen) {
        FriendScreen.FRIENDS -> FriendModule.friendsOf(viewer.uniqueId)
            .sortedWith(compareBy<UUID>({ statusRank(viewer.uniqueId, it) }, { FriendModule.knownName(it).lowercase() }, UUID::toString))
            .map(::Entry)
        FriendScreen.INCOMING -> FriendModule.incoming(viewer.uniqueId).map { Entry(it.senderId, it) }
        FriendScreen.OUTGOING -> FriendModule.outgoing(viewer.uniqueId).map { Entry(it.targetId, it) }
    }

    private fun statusRank(viewerId: UUID, targetId: UUID): Int = when {
        FriendModule.isIgnoredEitherWay(viewerId, targetId) -> 2
        Bukkit.getPlayer(targetId)?.isOnline == true -> 0
        else -> 1
    }

    private fun head(viewer: Player, screen: FriendScreen, entry: Entry): ItemStack {
        val targetName = FriendModule.knownName(entry.playerId)
        val targetData = AccountDirectory.profile(entry.playerId)
        val profileName = targetData?.displayName?.let { LanguageModule.resolve(viewer, it) }.orEmpty()
        val classId = targetData?.playerClass?.id.orEmpty()
        val statusKey = when {
            FriendModule.isIgnoredEitherWay(viewer.uniqueId, entry.playerId) -> "ignored"
            Bukkit.getPlayer(entry.playerId)?.isOnline == true -> "online"
            else -> "offline"
        }
        val request = entry.request
        val replacements = arrayOf<Pair<String, Any?>>(
            "player" to targetName,
            "status" to LanguageModule.text(viewer, "friend.status.$statusKey"),
            "profile" to profileName,
            "class" to classId.takeIf(String::isNotEmpty)?.let { LanguageModule.text(viewer, "item.classes.$it") }.orEmpty(),
            "class_id" to classId,
            "level" to (targetData?.level ?: ""),
            "sent_at" to request?.createdAt?.let(::formatTime).orEmpty(),
            "expires_at" to request?.expiresAt?.let(::formatTime).orEmpty(),
            "remaining" to request?.let { formatRemaining(viewer, it.expiresAt) }.orEmpty(),
        )
        val configured = FriendModule.settings.ui.screens.getValue(screen)
        return ItemStack(org.bukkit.Material.PLAYER_HEAD).also { item ->
            val meta = item.itemMeta as SkullMeta
            meta.owningPlayer = Bukkit.getOfflinePlayer(entry.playerId)
            meta.setDisplayName(render(viewer, configured.headName, *replacements))
            meta.lore = configured.headLore.flatMap { render(viewer, it, *replacements).lines() }
            meta.setModelData(null)
            item.itemMeta = meta
        }
    }

    private fun apply(player: Player, result: FriendOperationResult, success: String, targetId: UUID) {
        val key = if (result == FriendOperationResult.Success || result == FriendOperationResult.AutoAccepted) success else resultKey(result)
        player.localized("friend.messages.$key", "player" to FriendModule.knownName(targetId))
    }

    fun resultKey(result: FriendOperationResult): String = when (result) {
        FriendOperationResult.Success -> "success"
        FriendOperationResult.AutoAccepted -> "auto-accepted"
        FriendOperationResult.PlayerMissing -> "player-missing"
        FriendOperationResult.Self -> "self"
        FriendOperationResult.Ignored -> "ignored"
        FriendOperationResult.AlreadyFriends -> "already-friends"
        FriendOperationResult.AlreadySent -> "already-sent"
        FriendOperationResult.RequestMissing -> "request-missing"
        FriendOperationResult.SenderFriendLimit -> "sender-friend-limit"
        FriendOperationResult.TargetFriendLimit -> "target-friend-limit"
        FriendOperationResult.IncomingLimit -> "incoming-limit"
        FriendOperationResult.OutgoingLimit -> "outgoing-limit"
        FriendOperationResult.StorageFailure -> "storage-failure"
    }

    private fun render(player: Player, configured: String, vararg replacements: Pair<String, Any?>): String =
        color(replacements.fold(LanguageModule.resolve(player, configured)) { text, (key, value) ->
            text.replace("{$key}", value?.toString().orEmpty())
        })

    private fun formatTime(value: Long): String = DateTimeFormatter.ofPattern(FriendModule.settings.ui.timeFormat)
        .format(Instant.ofEpochMilli(value).atZone(ZoneId.systemDefault()))

    private fun formatRemaining(viewer: Player, expiresAt: Long): String {
        val duration = Duration.ofMillis((expiresAt - System.currentTimeMillis()).coerceAtLeast(0L))
        return when {
            duration.toDays() > 0 -> LanguageModule.text(viewer, "friend.time.days-hours",
                "days" to duration.toDays(), "hours" to duration.toHoursPart())
            duration.toHours() > 0 -> LanguageModule.text(viewer, "friend.time.hours-minutes",
                "hours" to duration.toHours(), "minutes" to duration.toMinutesPart())
            else -> LanguageModule.text(viewer, "friend.time.minutes", "minutes" to duration.toMinutes())
        }
    }
}
