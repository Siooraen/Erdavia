package com.erdavia.module.map

import org.bukkit.entity.Player
import taboolib.common.platform.command.CommandBody
import taboolib.common.platform.command.CommandHeader
import taboolib.common.platform.command.PermissionDefault
import taboolib.common.platform.command.mainCommand

@CommandHeader(name = "atlas", permission = "erdavia.map", permissionDefault = PermissionDefault.TRUE)
object MapCommand {
    @CommandBody
    val main = mainCommand {
        dynamic(optional = true, comment = "mode") {
            suggestion<Player> { _, _ -> listOf("on", "off", "small", "large") }
            execute<Player> { player, _, mode -> MapModule.command(player, mode) }
        }
        execute<Player> { player, _, _ -> MapModule.command(player, null) }
    }
}
