package com.erdavia.module.item.hud

import com.erdavia.module.item.ItemModule
import com.erdavia.module.map.MapModule
import com.erdavia.util.CommandUtil.localized
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import taboolib.common.platform.command.CommandBody
import taboolib.common.platform.command.CommandHeader
import taboolib.common.platform.command.PermissionDefault
import taboolib.common.platform.command.mainCommand
import taboolib.common.platform.function.warning

@CommandHeader(name = "elore", permission = "erdavia.item.admin", permissionDefault = PermissionDefault.OP)
object LoreCommand {
    @CommandBody
    val main = mainCommand {
        literal("demo") {
            dynamic(optional = true, comment = "sample") {
                suggestion<Player> { _, _ -> ItemModule.hud.sampleIds.toList() }
                execute<Player> { player, _, sample -> give(player, sample) }
            }
            execute<Player> { player, _, _ -> give(player, "demo") }
        }
        literal("reload") {
            execute<CommandSender> { sender, _, _ ->
                try {
                    ItemModule.reload()
                    MapModule.reload()
                    sender.localized("item.hud.reload")
                } catch (e: Exception) {
                    warning(e.stackTraceToString())
                    sender.localized("item.hud.invalid")
                }
            }
        }
    }

    private fun give(player: Player, id: String) {
        val hud = ItemModule.hud
        val item = hud.sample(id, player)
            ?: return player.localized("item.hud.missing", "ids" to hud.sampleIds.joinToString())
        if (player.inventory.firstEmpty() < 0) return player.localized("item.hud.full")
        player.inventory.addItem(item)
    }
}
