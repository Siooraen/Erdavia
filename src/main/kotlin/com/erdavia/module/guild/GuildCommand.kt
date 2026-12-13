package com.erdavia.module.guild

import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.localized
import com.erdavia.util.CommandUtil.onlinePlayerNames
import org.bukkit.ChatColor
import org.bukkit.entity.Player
import taboolib.common.platform.command.CommandBody
import taboolib.common.platform.command.CommandHeader
import taboolib.common.platform.command.PermissionDefault
import taboolib.common.platform.command.mainCommand
import taboolib.common.platform.command.subCommand

@CommandHeader(name = "guild", aliases = ["g"], permissionDefault = PermissionDefault.TRUE)
object GuildCommand {
    @CommandBody
    val main = mainCommand {
        execute<Player> { sender, _, _ ->
            if (GuildModule.active) GuildMenu.open(sender) else sender.localized("guild.disabled")
        }
    }

    @CommandBody
    val create = subCommand {
        dynamic(comment = "name") {
            dynamic(comment = "tag") {
                execute<Player> { sender, context, tag ->
                    result(sender, GuildModule.create(sender, context["name"], tag))
                }
            }
        }
    }

    @CommandBody
    val invite = subCommand {
        dynamic(comment = "player") {
            suggestion<Player> { _, _ -> onlinePlayerNames() }
            execute<Player> { sender, _, name ->
                val target = GuildModule.resolvePlayer(name)
                if (target == null) sender.localized("common.player-not-found", "player" to name)
                else result(sender, GuildModule.invite(sender, target))
            }
        }
    }

    @CommandBody
    val accept = subCommand {
        dynamic(comment = "guild") {
            execute<Player> { sender, _, value ->
                val id = GuildModule.resolveGuild(value)
                if (id == null) sender.localized("guild.guild-missing") else result(sender, GuildModule.accept(sender, id))
            }
        }
    }

    @CommandBody
    val approve = subCommand {
        dynamic(comment = "player") {
            suggestion<Player> { _, _ -> onlinePlayerNames() }
            execute<Player> { sender, _, name ->
                val target = GuildModule.resolvePlayer(name)
                if (target == null) sender.localized("common.player-not-found", "player" to name)
                else result(sender, GuildModule.approveInvitation(sender, target))
            }
        }
    }

    @CommandBody
    val deny = subCommand {
        dynamic(comment = "player") {
            suggestion<Player> { _, _ -> onlinePlayerNames() }
            execute<Player> { sender, _, name ->
                val target = GuildModule.resolvePlayer(name)
                if (target == null) sender.localized("common.player-not-found", "player" to name)
                else result(sender, GuildModule.denyInvitation(sender, target))
            }
        }
    }

    @CommandBody
    val approval = subCommand {
        dynamic(comment = "enabled") {
            execute<Player> { sender, _, value ->
                val enabled = when (value.lowercase()) {
                    "true", "1", "on" -> true
                    "false", "0", "off" -> false
                    else -> return@execute result(sender, GuildResult.InvalidBoolean)
                }
                result(sender, GuildModule.setApproval(sender, enabled))
            }
        }
    }

    @CommandBody
    val rename = subCommand {
        dynamic(comment = "name") { execute<Player> { sender, _, value -> result(sender, GuildModule.rename(sender, value)) } }
    }

    @CommandBody
    val tag = subCommand {
        dynamic(comment = "tag") { execute<Player> { sender, _, value -> result(sender, GuildModule.retag(sender, value)) } }
    }

    @CommandBody
    val rank = subCommand {
        dynamic(comment = "player") {
            suggestion<Player> { _, _ -> onlinePlayerNames() }
            dynamic(comment = "rank") {
                execute<Player> { sender, context, value ->
                    val target = GuildModule.resolvePlayer(context["player"])
                    val rank = value.toIntOrNull()?.let { runCatching { GuildRank.fromLevel(it) }.getOrNull() }
                    if (target == null) sender.localized("common.player-not-found", "player" to context["player"])
                    else if (rank == null || rank == GuildRank.OWNER) result(sender, GuildResult.InvalidRank)
                    else result(sender, GuildModule.setRank(sender, target, rank))
                }
            }
        }
    }

    @CommandBody
    val leave = subCommand { execute<Player> { sender, _, _ -> result(sender, GuildModule.leave(sender)) } }

    @CommandBody
    val kick = subCommand {
        dynamic(comment = "player") {
            suggestion<Player> { _, _ -> onlinePlayerNames() }
            execute<Player> { sender, _, name ->
                val target = GuildModule.resolvePlayer(name)
                if (target == null) sender.localized("common.player-not-found", "player" to name)
                else result(sender, GuildModule.kick(sender, target))
            }
        }
    }

    @CommandBody
    val transfer = subCommand {
        dynamic(comment = "player") {
            suggestion<Player> { _, _ -> onlinePlayerNames() }
            execute<Player> { sender, _, name ->
                val target = GuildModule.resolvePlayer(name)
                if (target == null) sender.localized("common.player-not-found", "player" to name)
                else result(sender, GuildModule.transfer(sender, target))
            }
        }
    }

    @CommandBody
    val disband = subCommand { execute<Player> { sender, _, _ -> result(sender, GuildModule.disband(sender)) } }

    @CommandBody
    val xp = subCommand {
        dynamic(comment = "percentage") {
            execute<Player> { sender, _, value -> result(sender, GuildModule.setExperienceShare(sender, value.toIntOrNull() ?: -1)) }
        }
    }

    @CommandBody
    val banner = subCommand { execute<Player> { sender, _, _ -> GuildBannerMenu.open(sender) } }

    private fun result(player: Player, result: GuildResult) {
        val key = when (result) {
            GuildResult.Success -> "guild.success"
            GuildResult.Disabled -> "guild.disabled"
            GuildResult.AlreadyMember -> "guild.already-member"
            GuildResult.NotMember -> "guild.not-member"
            GuildResult.InvalidName -> "guild.invalid-name"
            GuildResult.InvalidTag -> "guild.invalid-tag"
            GuildResult.NameTaken -> "guild.name-taken"
            GuildResult.TagTaken -> "guild.tag-taken"
            GuildResult.NoPermission -> "guild.no-permission"
            GuildResult.GuildMissing -> "guild.guild-missing"
            GuildResult.InvitationMissing -> "guild.invitation-missing"
            GuildResult.InvitationExists -> "guild.invitation-exists"
            GuildResult.MemberLimit -> "guild.member-limit"
            GuildResult.OwnerCannotLeave -> "guild.owner-cannot-leave"
            GuildResult.TargetMissing -> "guild.target-missing"
            GuildResult.InvalidPercentage -> "guild.invalid-percentage"
            GuildResult.InvalidRank -> "guild.invalid-rank"
            GuildResult.InvalidBoolean -> "guild.invalid-boolean"
            GuildResult.StorageFailure -> "guild.storage-failure"
            GuildResult.ApprovalPending -> "guild.approval-pending"
        }
        player.localized(key)
    }
}

@CommandHeader(name = "gc", permissionDefault = PermissionDefault.TRUE)
object GuildChatCommand {
    @CommandBody
    val main = mainCommand {
        dynamic(comment = "message") {
            execute<Player> { sender, _, message -> GuildChat.send(sender, message) }
        }
        execute<Player> { sender, _, _ -> sender.localized("guild.chat-usage") }
    }
}

@CommandHeader(name = "chat", permissionDefault = PermissionDefault.TRUE)
object ChatChannelCommand {
    @CommandBody
    val main = mainCommand {
        literal("guild") { execute<Player> { sender, _, _ -> GuildChat.switch(sender, GuildChatChannel.GUILD) } }
        literal("public") { execute<Player> { sender, _, _ -> GuildChat.switch(sender, GuildChatChannel.PUBLIC) } }
        literal("party") { execute<Player> { sender, _, _ -> sender.localized("guild.party-disabled") } }
    }
}

object GuildChat {
    fun switch(player: Player, channel: GuildChatChannel) {
        if (!GuildModule.active && channel == GuildChatChannel.GUILD) return player.localized("guild.disabled")
        if (channel == GuildChatChannel.GUILD && GuildModule.guild(player) == null) return player.localized("guild.not-member")
        com.erdavia.module.chat.ChatModule.setChannel(player, channel.name)
        player.localized("guild.channel-switched", "channel" to LanguageModule.text(player, "guild.channels.${channel.name.lowercase()}"))
    }

    fun send(player: Player, message: String) {
        if (!GuildModule.active) return player.localized("guild.disabled")
        val guild = GuildModule.guild(player) ?: return player.localized("guild.not-member")
        val rank = GuildModule.rank(player.uniqueId) ?: GuildRank.MEMBER
        val plainMessage = ChatColor.stripColor(com.erdavia.util.CommandUtil.color(message)).orEmpty()
        guild.members.keys.mapNotNull(org.bukkit.Bukkit::getPlayer).filter { !com.erdavia.module.chat.ChatModule.data(it).ignored.contains(player.uniqueId) }
            .forEach { receiver ->
                val formatted = com.erdavia.util.CommandUtil.color(LanguageModule.text(receiver, "guild.chat.format")
                    .replace("{guild}", guild.fullName)
                    .replace("{tag}", guild.tag)
                    .replace("{player}", player.name)
                    .replace("{rank}", LanguageModule.text(receiver, "guild.ranks.${rank.name.lowercase()}"))
                    .replace("{message}", plainMessage))
                receiver.sendMessage(formatted)
            }
    }
}

enum class GuildChatChannel { PUBLIC, GUILD, PARTY }
