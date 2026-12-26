package com.erdavia.module.guild

import com.erdavia.module.item.ItemViewRenderer
import com.erdavia.module.language.LanguageModule
import com.erdavia.util.ItemStackSerialization
import org.bukkit.entity.Player

internal object GuildLogMenu {
    fun open(player: Player) {
        val ui = GuildModule.settings.ui
        GuildMenu.screen(player, ui.logs) {
            guild.logs.asReversed().zip(ui.logs.contentSlots).forEach { (log, slot) ->
                val icon = ui.logIcons[iconKey(log)] ?: ui.logIcons["default"] ?: return@forEach
                val itemName = log.item.takeIf(String::isNotBlank)
                    ?.let(ItemStackSerialization::decode)?.let { ItemViewRenderer.displayName(it, player) }.orEmpty()
                val rank = log.detail.takeIf(String::isNotBlank)
                    ?.let { LanguageModule.text(player, "guild.ranks.$it") }.orEmpty()
                val vault = LanguageModule.text(player, "guild.vaults.${log.vault.name.lowercase()}")
                put(slot, GuildMenu.icon(
                    icon, player, guild,
                    "actor" to log.actorName, "target" to log.targetName, "amount" to log.amount,
                    "item" to itemName, "rank" to rank, "vault" to vault,
                    "slot" to ((log.slot ?: 0) + 1), "type" to log.type.name.lowercase(),
                ))
            }
            button("back") { GuildMenu.open(player) }
        }
    }

    private fun iconKey(log: GuildLogEntry): String = when (log.type) {
        GuildLogType.DEPOSIT -> "vault-deposit-${log.vault.name.lowercase()}"
        GuildLogType.WITHDRAW -> "vault-withdraw-${log.vault.name.lowercase()}"
        else -> log.type.name.lowercase()
    }
}
