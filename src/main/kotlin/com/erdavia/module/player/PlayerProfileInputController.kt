package com.erdavia.module.player

import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.localized
import org.bukkit.entity.Player
import org.bukkit.event.player.AsyncPlayerChatEvent
import org.bukkit.event.player.PlayerQuitEvent
import taboolib.common.platform.event.EventPriority
import taboolib.common.platform.event.SubscribeEvent
import taboolib.common.platform.function.submit
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Temporary chat input used by the mandatory profile selector for rename operations. */
object PlayerProfileInputController {

    private val pendingRenames = ConcurrentHashMap<UUID, String>()

    fun requestRename(player: Player, profileId: String) {
        pendingRenames[player.uniqueId] = profileId
        player.closeInventory()
        player.localized("player.profile.ui.rename-prompt", "id" to profileId)
        player.localized(
            "player.profile.ui.input-cancel-hint",
            "word" to LanguageModule.text(player, "common.input.cancel-word"),
        )
    }

    fun cancel(playerId: UUID) {
        pendingRenames.remove(playerId)
    }

    fun cancelAll() {
        pendingRenames.clear()
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    fun onChat(event: AsyncPlayerChatEvent) {
        val profileId = pendingRenames.remove(event.player.uniqueId) ?: return
        event.isCancelled = true
        val value = event.message.trim()
        submit {
            val player = event.player
            if (!player.isOnline) return@submit
            if (value.equals(LanguageModule.text(player, "common.input.cancel-word"), ignoreCase = true)) {
                player.localized("player.profile.ui.input-cancelled")
                return@submit PlayerProfileMenu.open(player)
            }
            when (PlayerModule.renameProfile(player, profileId, value)) {
                is PlayerProfileOperationResult.Success -> player.localized(
                    "player.profile.renamed",
                    "id" to profileId,
                    "name" to value,
                )
                PlayerProfileOperationResult.InvalidName -> player.localized("player.profile.invalid-name")
                PlayerProfileOperationResult.Missing -> player.localized("player.profile.missing")
                else -> player.localized("player.profile.storage-failure")
            }
            PlayerProfileMenu.open(player)
        }
    }

    @SubscribeEvent
    fun onQuit(event: PlayerQuitEvent) {
        pendingRenames.remove(event.player.uniqueId)
    }
}
