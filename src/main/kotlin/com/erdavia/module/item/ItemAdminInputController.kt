package com.erdavia.module.item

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

/** Shared chat-value input for every chest editor screen. */
object ItemAdminInputController {

    private data class PendingInput(
        val submitValue: (Player, String) -> Unit,
        val reopen: (Player) -> Unit,
    )

    private val pending = ConcurrentHashMap<UUID, PendingInput>()

    fun request(
        player: Player,
        prompt: String,
        reopen: (Player) -> Unit,
        submitValue: (Player, String) -> Unit,
    ) {
        pending[player.uniqueId] = PendingInput(submitValue, reopen)
        player.closeInventory()
        player.sendMessage(prompt)
        player.localized(
            "item.admin.prompts.cancel-hint",
            "word" to LanguageModule.text(player, "common.input.cancel-word"),
        )
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    fun onChat(event: AsyncPlayerChatEvent) {
        val input = pending.remove(event.player.uniqueId) ?: return
        event.isCancelled = true
        val message = event.message.trim()
        submit {
            val player = event.player
            if (!player.isOnline || !player.hasPermission(ItemModule.ADMIN_PERMISSION)) return@submit
            if (message.equals(LanguageModule.text(player, "common.input.cancel-word"), ignoreCase = true)) {
                player.localized("item.admin.messages.cancelled")
                return@submit input.reopen(player)
            }
            runCatching { input.submitValue(player, message) }
                .onFailure { error ->
                    ItemAdminUi.reportFailure(player, error)
                    input.reopen(player)
                }
        }
    }

    @SubscribeEvent
    fun onQuit(event: PlayerQuitEvent) {
        pending.remove(event.player.uniqueId)
    }
}
