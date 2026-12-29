package com.erdavia.util

import com.erdavia.module.map.MapModule
import org.bukkit.entity.Player
import java.lang.reflect.Method

/** Sends legacy-colored action bars without binding business modules to Bungee chat classes. */
object ActionBarUtil {

    private val access: ActionBarAccess by lazy(::resolveAccess)

    fun send(player: Player, message: String) {
        MapModule.yieldActionBar(player)
        val components = access.fromLegacyText.invoke(null, message)
        access.sendMessage.invoke(player.spigot(), access.actionBar, components)
    }

    private fun resolveAccess(): ActionBarAccess {
        val messageType = Class.forName("net.md_5.bungee.api.ChatMessageType")
        val textComponent = Class.forName("net.md_5.bungee.api.chat.TextComponent")
        val baseComponents = Class.forName("[Lnet.md_5.bungee.api.chat.BaseComponent;")
        @Suppress("UNCHECKED_CAST")
        val actionBar = java.lang.Enum.valueOf(messageType as Class<out Enum<*>>, "ACTION_BAR")
        return ActionBarAccess(
            actionBar = actionBar,
            fromLegacyText = textComponent.getMethod("fromLegacyText", String::class.java),
            sendMessage = playerSpigotClass().getMethod("sendMessage", messageType, baseComponents),
        )
    }

    private fun playerSpigotClass(): Class<*> = Class.forName("org.bukkit.entity.Player\$Spigot")

    private data class ActionBarAccess(
        val actionBar: Any,
        val fromLegacyText: Method,
        val sendMessage: Method,
    )
}
