package com.erdavia.command

import com.erdavia.core.module.ModuleManager
import com.erdavia.util.CommandUtil.localized
import org.bukkit.command.CommandSender
import taboolib.common.platform.command.CommandBody
import taboolib.common.platform.command.CommandHeader
import taboolib.common.platform.command.PermissionDefault
import taboolib.common.platform.command.mainCommand
import taboolib.common.platform.command.subCommand
import taboolib.expansion.createHelper

@CommandHeader(
    name = "erdavia",
    aliases = ["erd"],
    permission = "erdavia.admin",
    permissionDefault = PermissionDefault.OP,
)
object ErdaviaCommand {

    @CommandBody
    val main = mainCommand {
        createHelper()
    }

    @CommandBody
    val reload = subCommand {
        execute<CommandSender> { sender, _, _ ->
            val failed = ModuleManager.reloadAll()
            if (failed == null) sender.localized("core.reloaded")
            else sender.localized("core.reload-failed", "module" to failed)
        }
    }
}
