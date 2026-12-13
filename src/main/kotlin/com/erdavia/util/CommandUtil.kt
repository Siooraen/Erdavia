package com.erdavia.util

import com.erdavia.module.language.LanguageModule
import org.bukkit.Bukkit
import org.bukkit.ChatColor
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import java.util.UUID

/**
 * Shared command messages, color conversion, and player lookup helpers.
 */
object CommandUtil {

    fun CommandSender.success(message: String) = sendMessage(color("&a$message"))

    fun CommandSender.error(message: String) = sendMessage(color("&c$message"))

    fun CommandSender.localized(key: String, vararg replacements: Pair<String, Any?>) {
        sendMessage(LanguageModule.text(this, key, *replacements))
    }

    fun color(message: String): String = ChatColor.translateAlternateColorCodes('&', message)

    fun onlinePlayerNames(): List<String> = Bukkit.getOnlinePlayers().map(Player::getName)

    fun onlinePlayer(name: String): Player? = Bukkit.getPlayerExact(name)

    fun onlinePlayer(uniqueId: UUID): Player? = Bukkit.getPlayer(uniqueId)

}
