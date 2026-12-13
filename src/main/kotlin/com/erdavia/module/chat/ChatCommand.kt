package com.erdavia.module.chat

import com.erdavia.module.friend.FriendModule
import com.erdavia.util.CommandUtil.localized
import com.erdavia.util.CommandUtil.onlinePlayer
import com.erdavia.util.CommandUtil.onlinePlayerNames
import org.bukkit.ChatColor
import org.bukkit.entity.Player
import taboolib.common.platform.command.CommandBody
import taboolib.common.platform.command.CommandHeader
import taboolib.common.platform.command.PermissionDefault
import taboolib.common.platform.command.mainCommand
import taboolib.common.platform.command.subCommand

@CommandHeader(name = "msg", aliases = ["tell", "w"], permissionDefault = PermissionDefault.TRUE)
object ChatMsgCommand {

    @CommandBody
    val main = mainCommand {
        dynamic(comment = "player") {
            suggestion<Player> { _, _ -> onlinePlayerNames() }
            dynamic(comment = "message") {
                execute<Player> { sender, context, argument ->
                    val playerName = context["player"]
                    val target = onlinePlayer(playerName)
                    when {
                        target == null -> sender.localized("common.player-not-found", "player" to playerName)
                        target == sender -> sender.localized("chat.self-message")
                        ChatModule.data(target).ignored.contains(sender.uniqueId) ->
                            sender.localized("chat.blocked-by", "player" to target.name)
                        else -> ChatModule.sendPrivate(sender, target, argument)
                    }
                }
            }
            execute<Player> { sender, _, _ -> sender.localized("chat.msg-usage") }
        }
        execute<Player> { sender, _, _ -> sender.localized("chat.msg-usage") }
    }
}

@CommandHeader(name = "reply", aliases = ["r"], permissionDefault = PermissionDefault.TRUE)
object ChatReplyCommand {

    @CommandBody
    val main = mainCommand {
        dynamic(comment = "message") {
            execute<Player> { sender, _, argument ->
                val targetId = ChatModule.data(sender).replyTarget
                val target = targetId?.let(::onlinePlayer)
                when {
                    target == null -> sender.localized("chat.no-reply-target")
                    ChatModule.data(target).ignored.contains(sender.uniqueId) ->
                        sender.localized("chat.blocked-by", "player" to target.name)
                    else -> ChatModule.sendPrivate(sender, target, argument)
                }
            }
        }
        execute<Player> { sender, _, _ -> sender.localized("chat.reply-usage") }
    }
}

@CommandHeader(name = "ignore", aliases = ["ignorelist"], permissionDefault = PermissionDefault.TRUE)
object ChatIgnoreCommand {

    @CommandBody
    val main = mainCommand {
        execute<Player> { sender, _, _ ->
            val names = ChatModule.data(sender).ignored
                .mapNotNull { id -> onlinePlayer(id)?.name }
            if (names.isEmpty()) sender.localized("chat.ignore.empty")
            else sender.localized("chat.ignore.list", "players" to names.joinToString())
        }
    }

    @CommandBody
    val add = subCommand {
        dynamic(comment = "player") {
            suggestion<Player> { _, _ -> onlinePlayerNames() }
            execute<Player> { sender, _, argument ->
                val target = onlinePlayer(argument)
                when {
                    target == null -> sender.localized("common.player-not-found", "player" to argument)
                    target == sender -> sender.localized("chat.ignore.self")
                    ChatModule.data(sender).ignored.add(target.uniqueId) -> {
                        ChatModule.saveData()
                        FriendModule.onIgnoreAdded(sender.uniqueId, target.uniqueId)
                        sender.localized("chat.ignore.added", "player" to target.name)
                    }
                    else -> sender.localized("chat.ignore.already", "player" to target.name)
                }
            }
        }
    }

    @CommandBody
    val remove = subCommand {
        dynamic(comment = "player") {
            suggestion<Player> { _, _ -> onlinePlayerNames() }
            execute<Player> { sender, _, argument ->
                val target = onlinePlayer(argument)
                when {
                    target == null -> sender.localized("common.player-not-found", "player" to argument)
                    ChatModule.data(sender).ignored.remove(target.uniqueId) -> {
                        ChatModule.saveData()
                        sender.localized("chat.ignore.removed", "player" to target.name)
                    }
                    else -> sender.localized("chat.ignore.missing", "player" to target.name)
                }
            }
        }
    }
}

@CommandHeader(name = "nickname", aliases = ["nick"], permissionDefault = PermissionDefault.TRUE)
object ChatNicknameCommand {

    @CommandBody
    val main = mainCommand {
        dynamic(optional = true, comment = "nickname") {
            execute<Player> { sender, _, argument ->
                if (!ChatModule.settings.nicknameEnabled) {
                    sender.localized("chat.nickname.disabled")
                    return@execute
                }
                val nickname = ChatColor.stripColor(argument.orEmpty()).orEmpty()
                if (nickname.isBlank() || nickname.equals("reset", ignoreCase = true)) {
                    ChatModule.setNickname(sender, null)
                    sender.localized("chat.nickname.reset")
                } else if (nickname.length > ChatModule.settings.nicknameMaxLength) {
                    sender.localized("chat.nickname.too-long", "maximum" to ChatModule.settings.nicknameMaxLength)
                } else {
                    ChatModule.setNickname(sender, nickname)
                    sender.localized("chat.nickname.set", "nickname" to nickname)
                }
            }
        }
        execute<Player> { sender, _, _ ->
            sender.localized("chat.nickname.current", "nickname" to ChatModule.displayName(sender))
        }
    }
}
