package com.erdavia.module.craft

import com.erdavia.util.CommandUtil.localized
import org.bukkit.entity.Player
import taboolib.common.platform.command.CommandBody
import taboolib.common.platform.command.CommandHeader
import taboolib.common.platform.command.PermissionDefault
import taboolib.common.platform.command.mainCommand

@CommandHeader(
    name = "craft",
    aliases = ["workbench"],
    permissionDefault = PermissionDefault.TRUE,
)
object CraftCommand {

    @CommandBody
    val main = mainCommand {
        execute<Player> { player, _, _ ->
            if (!CraftModule.isActive) return@execute player.localized("craft.messages.unavailable")
            CraftMenu.open(player)
        }
    }
}
