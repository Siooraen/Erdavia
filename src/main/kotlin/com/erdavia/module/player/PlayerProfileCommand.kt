package com.erdavia.module.player

import com.erdavia.module.item.ItemModule
import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.localized
import com.erdavia.util.CommandUtil.onlinePlayer
import com.erdavia.util.CommandUtil.onlinePlayerNames
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player as BukkitPlayer
import taboolib.common.platform.command.CommandBody
import taboolib.common.platform.command.CommandHeader
import taboolib.common.platform.command.PermissionDefault
import taboolib.common.platform.command.mainCommand

@CommandHeader(
    name = "profile",
    aliases = ["attributes"],
    permissionDefault = PermissionDefault.TRUE,
)
object PlayerProfileCommand {

    private const val ADMIN_PERMISSION = "erdavia.player.admin"

    @CommandBody
    val main = mainCommand {
        literal("list") {
            execute<BukkitPlayer> { sender, _, _ -> PlayerProfileMenu.open(sender) }
        }
        literal("create") {
            execute<BukkitPlayer> { sender, _, _ -> PlayerProfileMenu.openClassSelection(sender) }
        }
        literal("class") {
            dynamic(comment = "player") {
                suggestion<CommandSender> { _, _ -> onlinePlayerNames() }
                dynamic(comment = "class") {
                    suggestion<CommandSender> { _, _ -> PlayerClass.entries.map(PlayerClass::id) }
                    execute<CommandSender> { sender, context, value ->
                        if (!sender.hasPermission(ADMIN_PERMISSION)) return@execute sender.localized("common.no-permission")
                        val target = onlinePlayer(context["player"])
                            ?: return@execute sender.localized("common.player-not-found", "player" to context["player"])
                        val playerClass = runCatching { PlayerClass.parse(value) }.getOrNull()
                            ?: return@execute sender.localized("player.profile.invalid-class")
                        when (PlayerModule.updatePlayerClass(target, playerClass)) {
                            is PlayerProfileOperationResult.Success -> sender.localized(
                                "player.profile.class-updated",
                                "player" to target.name,
                                "class" to className(target, playerClass),
                                "class-id" to playerClass.id,
                            )
                            PlayerProfileOperationResult.NoActiveProfile -> sender.localized(
                                "player.profile.no-active-profile",
                                "player" to target.name,
                            )
                            else -> sender.localized("player.profile.storage-failure")
                        }
                    }
                }
            }
        }
        literal("skill") {
            dynamic(comment = "player") {
                suggestion<CommandSender> { _, _ -> onlinePlayerNames() }
                dynamic(comment = "skill") {
                    suggestion<CommandSender> { _, _ -> ItemModule.settings.requirements.skills.keys.toList() }
                    dynamic(comment = "points") {
                        execute<CommandSender> { sender, context, value ->
                            if (!sender.hasPermission(ADMIN_PERMISSION)) return@execute sender.localized("common.no-permission")
                            val target = onlinePlayer(context["player"])
                                ?: return@execute sender.localized("common.player-not-found", "player" to context["player"])
                            val skill = context["skill"].uppercase()
                            if (skill !in ItemModule.settings.requirements.skills) {
                                return@execute sender.localized("player.profile.invalid-skill")
                            }
                            val points = value.toIntOrNull()?.takeIf { it >= 0 }
                                ?: return@execute sender.localized("player.profile.invalid-points")
                            when (PlayerModule.updateSkillPoints(target, skill, points)) {
                                is PlayerProfileOperationResult.Success -> sender.localized(
                                    "player.profile.skill-updated",
                                    "player" to target.name,
                                    "skill" to skill,
                                    "points" to points,
                                )
                                PlayerProfileOperationResult.NoActiveProfile -> sender.localized(
                                    "player.profile.no-active-profile",
                                    "player" to target.name,
                                )
                                else -> sender.localized("player.profile.storage-failure")
                            }
                        }
                    }
                }
            }
        }
        execute<BukkitPlayer> { sender, _, _ -> PlayerProfileMenu.open(sender) }
    }

    private fun className(player: BukkitPlayer, playerClass: PlayerClass): String {
        return ItemModule.settings.requirements.classes[playerClass.id]?.displayName
            ?.let { LanguageModule.resolve(player, it) }
            ?: playerClass.id
    }
}
