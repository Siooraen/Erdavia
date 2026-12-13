package com.erdavia.module.badge

import org.bukkit.entity.Player
import taboolib.common.platform.command.CommandBody
import taboolib.common.platform.command.CommandHeader
import taboolib.common.platform.command.PermissionDefault
import taboolib.common.platform.command.mainCommand

@CommandHeader(
    name = "badge",
    permission = "erdavia.badge.admin",
    permissionDefault = PermissionDefault.OP,
)
object BadgeAdminCommand {

    @CommandBody
    val main = mainCommand {
        execute<Player> { sender, _, _ -> BadgeMenus.openAdmin(sender) }
    }
}

@CommandHeader(
    name = "badges",
    aliases = ["medals"],
    permissionDefault = PermissionDefault.TRUE,
)
object BadgeListCommand {

    @CommandBody
    val main = mainCommand {
        execute<Player> { sender, _, _ -> BadgeMenus.openOwned(sender) }
    }
}
