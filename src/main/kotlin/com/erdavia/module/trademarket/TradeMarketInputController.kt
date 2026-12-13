package com.erdavia.module.trademarket

import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.color
import org.bukkit.entity.Player
import org.bukkit.event.player.AsyncPlayerChatEvent
import org.bukkit.event.player.PlayerQuitEvent
import taboolib.common.platform.event.EventPriority
import taboolib.common.platform.event.SubscribeEvent
import taboolib.common.platform.function.submit
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object TradeMarketInputController {

    private data class PendingInput(
        val reopen: (Player) -> Unit,
        val submitValue: (Player, String) -> Unit,
    )

    private val pending = ConcurrentHashMap<UUID, PendingInput>()

    fun request(
        player: Player,
        prompt: String,
        reopen: (Player) -> Unit,
        submitValue: (Player, String) -> Unit,
    ) {
        pending[player.uniqueId] = PendingInput(reopen, submitValue)
        player.closeInventory()
        player.sendMessage(color(prompt))
        TradeMarketMenus.message(
            player,
            TradeMarketModule.settings.messages.inputCancelHint,
            "word" to LanguageModule.text(player, "common.input.cancel-word"),
        )
    }

    fun cancelAll() {
        pending.clear()
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    fun onChat(event: AsyncPlayerChatEvent) {
        val input = pending.remove(event.player.uniqueId) ?: return
        event.isCancelled = true
        val message = event.message.trim()
        submit {
            val player = event.player
            if (!player.isOnline) return@submit
            if (message.equals(LanguageModule.text(player, "common.input.cancel-word"), ignoreCase = true)) {
                TradeMarketMenus.message(player, TradeMarketModule.settings.messages.inputCancelled)
                input.reopen(player)
                return@submit
            }
            runCatching { input.submitValue(player, message) }
                .onFailure {
                    TradeMarketMenus.message(player, TradeMarketModule.settings.messages.invalidNumber)
                    input.reopen(player)
                }
        }
    }

    @SubscribeEvent
    fun onQuit(event: PlayerQuitEvent) {
        pending.remove(event.player.uniqueId)
        TradeMarketMenus.forget(event.player.uniqueId)
    }
}
