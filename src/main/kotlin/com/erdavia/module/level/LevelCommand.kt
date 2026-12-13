package com.erdavia.module.level

import com.erdavia.module.language.LanguageModule
import com.erdavia.module.player.PlayerModule
import com.erdavia.util.CommandUtil.localized
import com.erdavia.util.CommandUtil.onlinePlayer
import com.erdavia.util.CommandUtil.onlinePlayerNames
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import taboolib.common.platform.command.CommandBody
import taboolib.common.platform.command.CommandHeader
import taboolib.common.platform.command.PermissionDefault
import taboolib.common.platform.command.mainCommand

@CommandHeader(name = "level", aliases = ["lvl"], permissionDefault = PermissionDefault.TRUE)
object LevelCommand {

    @CommandBody
    val main = mainCommand {
        literal("add") {
            dynamic(comment = "player") {
                suggestion<CommandSender> { _, _ -> onlinePlayerNames() }
                dynamic(comment = "experience") {
                    execute<CommandSender> { sender, context, argument ->
                        if (!LevelModule.isActive) return@execute sender.localized("level.command.disabled")
                        if (!sender.hasPermission(LevelModule.ADMIN_PERMISSION)) {
                            return@execute sender.localized("common.no-permission")
                        }
                        val target = onlinePlayer(context["player"])
                            ?: return@execute sender.localized("common.player-not-found", "player" to context["player"])
                        if (PlayerModule.getOrNull(target) == null) {
                            return@execute sender.localized("player.profile.no-active-profile")
                        }
                        val amount = argument.toLongOrNull()?.takeIf { it >= 0L }
                            ?: return@execute sender.localized("level.command.invalid-experience")
                        val result = LevelModule.addExperience(target, amount)
                        sender.localized(
                            "level.command.updated",
                            "player" to target.name,
                            "level" to result.level,
                            "experience" to result.experience,
                        )
                    }
                }
            }
        }
        literal("set") {
            dynamic(comment = "player") {
                suggestion<CommandSender> { _, _ -> onlinePlayerNames() }
                dynamic(comment = "level") {
                    dynamic(optional = true, comment = "experience") {
                        execute<CommandSender> { sender, context, argument ->
                            set(sender, context["player"], context["level"], argument)
                        }
                    }
                    execute<CommandSender> { sender, context, argument ->
                        set(sender, context["player"], argument, "0")
                    }
                }
            }
        }
        literal("info") {
            dynamic(optional = true, comment = "player") {
                suggestion<CommandSender> { _, _ -> onlinePlayerNames() }
                execute<CommandSender> { sender, _, argument ->
                    val target = onlinePlayer(argument)
                        ?: return@execute sender.localized("common.player-not-found", "player" to argument)
                    show(sender, target)
                }
            }
            execute<Player> { player, _, _ -> show(player, player) }
        }
        execute<Player> { player, _, _ -> show(player, player) }
    }

    private fun set(sender: CommandSender, playerName: String, levelText: String, experienceText: String) {
        if (!LevelModule.isActive) return sender.localized("level.command.disabled")
        if (!sender.hasPermission(LevelModule.ADMIN_PERMISSION)) {
            return sender.localized("common.no-permission")
        }
        val target = onlinePlayer(playerName)
            ?: return sender.localized("common.player-not-found", "player" to playerName)
        if (PlayerModule.getOrNull(target) == null) {
            return sender.localized("player.profile.no-active-profile")
        }
        val level = levelText.toIntOrNull()
            ?: return sender.localized("level.command.invalid-level")
        val experience = experienceText.toLongOrNull()?.takeIf { it >= 0L }
            ?: return sender.localized("level.command.invalid-experience")
        val result = runCatching { LevelModule.setProgress(target, level, experience) }
            .getOrElse { return sender.localized("level.command.invalid-level") }
        sender.localized(
            "level.command.updated",
            "player" to target.name,
            "level" to result.level,
            "experience" to result.experience,
        )
    }

    private fun show(sender: CommandSender, target: Player) {
        if (!LevelModule.isActive) return sender.localized("level.command.disabled")
        val data = PlayerModule.getOrNull(target)
            ?: return sender.localized("player.profile.no-active-profile")
        val required = LevelModule.requiredExperience(data.level)
        sender.localized(
            "level.command.info",
            "player" to target.name,
            "level" to data.level,
            "experience" to data.experience,
            "required" to (required ?: LanguageModule.text(sender, "level.command.maximum")),
        )
    }
}
