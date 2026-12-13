package com.erdavia.module.chat

import org.bukkit.event.player.AsyncPlayerChatEvent
import taboolib.common.platform.event.EventPriority
import taboolib.common.platform.event.SubscribeEvent
import taboolib.common.platform.function.submit
import com.erdavia.module.guild.GuildChatChannel
import com.erdavia.module.guild.GuildModule
import com.erdavia.module.guild.GuildChat

object ChatListener {

    @SubscribeEvent(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onChat(event: AsyncPlayerChatEvent) {
        if (!ChatModule.isActive) return
        event.isCancelled = true
        if (event.isAsynchronous) {
            val player = event.player
            val message = event.message
            submit { if (ChatModule.data(player).channel == GuildChatChannel.GUILD.name && GuildModule.guild(player) != null) GuildChat.send(player, message) else ChatModule.sendGlobal(player, message) }
        } else {
            if (ChatModule.data(event.player).channel == GuildChatChannel.GUILD.name && GuildModule.guild(event.player) != null) GuildChat.send(event.player, event.message)
            else ChatModule.sendGlobal(event.player, event.message)
        }
    }
}
