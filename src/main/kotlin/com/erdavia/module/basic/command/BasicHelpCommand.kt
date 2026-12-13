package com.erdavia.module.basic.command

import com.erdavia.module.basic.BasicModule
import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.color
import org.bukkit.command.CommandSender
import taboolib.common.platform.command.CommandBody
import taboolib.common.platform.command.CommandHeader
import taboolib.common.platform.command.PermissionDefault
import taboolib.common.platform.command.mainCommand

@CommandHeader(
    name = "ehelp",
    aliases = ["erdaviahelp"],
    permission = "erdavia.basic.help",
    permissionDefault = PermissionDefault.TRUE,
)
object BasicHelpCommand {

    @CommandBody
    val main = mainCommand {
        execute<CommandSender> { sender, _, _ ->
            BasicModule.settings.customHelp.forEach {
                sender.sendMessage(color(LanguageModule.resolve(sender, it)))
            }
        }
    }
}
