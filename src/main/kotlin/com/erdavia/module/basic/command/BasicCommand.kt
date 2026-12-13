package com.erdavia.module.basic.command

import com.erdavia.util.CommandUtil.color
import com.erdavia.util.CommandUtil.localized
import com.erdavia.util.CommandUtil.onlinePlayer
import com.erdavia.util.CommandUtil.onlinePlayerNames
import com.erdavia.util.ItemUtil.editLore
import com.erdavia.util.ItemUtil.validHeldItem
import com.erdavia.util.PlayerUtil.heal
import com.erdavia.util.PlayerUtil.parseGameMode
import com.erdavia.util.PlayerUtil.setGameMode
import com.erdavia.util.PlayerUtil.setSpeed
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import taboolib.common.platform.command.CommandBody
import taboolib.common.platform.command.CommandHeader
import taboolib.common.platform.command.PermissionDefault
import taboolib.common.platform.command.mainCommand

@CommandHeader(
    name = "heal",
    permission = "erdavia.basic.admin",
    permissionDefault = PermissionDefault.OP,
)
object HealCommand {

    @CommandBody
    val main = mainCommand {
        dynamic(optional = true, comment = "player") {
            suggestion<CommandSender> { _, _ -> onlinePlayerNames() }
            execute<CommandSender> { sender, _, argument ->
                val target = onlinePlayer(argument)
                if (target == null) sender.localized("common.player-not-found", "player" to argument) else heal(sender, target)
            }
        }
        execute<Player> { sender, _, _ -> heal(sender, sender) }
    }
}

@CommandHeader(
    name = "gamemode",
    aliases = ["gm"],
    permission = "erdavia.basic.admin",
    permissionDefault = PermissionDefault.OP,
)
object GamemodeCommand {

    @CommandBody
    val main = mainCommand {
        dynamic(comment = "mode") {
            suggestion<CommandSender> { _, _ ->
                listOf("0", "1", "2", "3", "survival", "creative", "adventure", "spectator")
            }
            dynamic(optional = true, comment = "player") {
                suggestion<CommandSender> { _, _ -> onlinePlayerNames() }
                execute<CommandSender> { sender, context, argument ->
                    val target = onlinePlayer(argument)
                    val mode = parseGameMode(context["mode"])
                    if (target == null) sender.localized("common.player-not-found", "player" to argument)
                    else if (mode == null) sender.localized("basic.gamemode.invalid")
                    else setGameMode(sender, target, mode)
                }
            }
            execute<Player> { sender, _, argument ->
                val mode = parseGameMode(argument)
                if (mode == null) sender.localized("basic.gamemode.invalid")
                else setGameMode(sender, sender, mode)
            }
        }
    }
}

@CommandHeader(
    name = "flyspeed",
    aliases = ["fs"],
    permission = "erdavia.basic.admin",
    permissionDefault = PermissionDefault.OP,
)
object FlySpeedCommand {

    @CommandBody
    val main = speedCommand(flying = true)
}

@CommandHeader(
    name = "walkspeed",
    aliases = ["ws"],
    permission = "erdavia.basic.admin",
    permissionDefault = PermissionDefault.OP,
)
object WalkSpeedCommand {

    @CommandBody
    val main = speedCommand(flying = false)
}

@CommandHeader(
    name = "setspawn",
    permission = "erdavia.basic.admin",
    permissionDefault = PermissionDefault.OP,
)
object SetSpawnCommand {

    @CommandBody
    val main = mainCommand {
        execute<Player> { sender, _, _ ->
            sender.world.spawnLocation = sender.location
            sender.localized("basic.spawn-updated", "world" to sender.world.name)
        }
    }
}

@CommandHeader(
    name = "lore",
    permission = "erdavia.basic.admin",
    permissionDefault = PermissionDefault.OP,
)
object LoreCommand {

    @CommandBody
    val main = mainCommand {
        literal("add") {
            dynamic(comment = "text") {
                execute<Player> { sender, _, argument ->
                    editLore(sender) { lines ->
                        lines.add(color(argument))
                        true
                    }
                }
            }
        }
        literal("insert") {
            dynamic(comment = "line") {
                dynamic(comment = "text") {
                    execute<Player> { sender, context, argument ->
                        val line = context["line"].toIntOrNull()
                        editLore(sender) { lines ->
                            if (line == null || line !in 1..(lines.size + 1)) {
                                sender.localized("basic.lore.line-range", "maximum" to lines.size + 1)
                                false
                            } else {
                                lines.add(line - 1, color(argument))
                                true
                            }
                        }
                    }
                }
            }
        }
        literal("remove") {
            dynamic(optional = true, comment = "line") {
                execute<Player> { sender, _, argument ->
                    val line = argument.toIntOrNull()
                    editLore(sender) { lines ->
                        if (line == null || line !in 1..lines.size) {
                            sender.localized("basic.lore.invalid-line")
                            false
                        } else {
                            lines.removeAt(line - 1)
                            true
                        }
                    }
                }
            }
            execute<Player> { sender, _, _ ->
                editLore(sender) { lines ->
                    if (lines.isEmpty()) {
                        sender.localized("basic.lore.empty")
                        false
                    } else {
                        lines.removeAt(lines.lastIndex)
                        true
                    }
                }
            }
        }
        literal("name") {
            dynamic(comment = "text") {
                execute<Player> { sender, _, argument ->
                    val item = sender.validHeldItem() ?: return@execute
                    val meta = item.itemMeta ?: return@execute
                    meta.setDisplayName(color(argument))
                    item.itemMeta = meta
                    sender.localized("basic.lore.name-updated")
                }
            }
        }
    }
}

private fun speedCommand(flying: Boolean) = mainCommand {
    dynamic(comment = "speed") {
        dynamic(optional = true, comment = "player") {
            suggestion<CommandSender> { _, _ -> onlinePlayerNames() }
            execute<CommandSender> { sender, context, argument ->
                val target = onlinePlayer(argument)
                if (target == null) sender.localized("common.player-not-found", "player" to argument)
                else setSpeed(sender, target, context["speed"], flying)
            }
        }
        execute<Player> { sender, _, argument -> setSpeed(sender, sender, argument, flying) }
    }
}
