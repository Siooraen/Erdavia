package com.erdavia.module.chat

import org.bukkit.event.player.AsyncPlayerChatEvent
import taboolib.common.platform.event.EventPriority
import taboolib.common.platform.event.SubscribeEvent
import taboolib.common.platform.function.submit

object ChatListener {

    @SubscribeEvent(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onChat(event: AsyncPlayerChatEvent) {
        if (!ChatModule.isActive) return
        event.isCancelled = true
        val player = event.player
        val message = event.message
        if (event.isAsynchronous) {
            submit { if (player.isOnline && ChatModule.isActive) ChatModule.sendGlobal(player, message) }
        } else {
            ChatModule.sendGlobal(player, message)
        }
    }
}
