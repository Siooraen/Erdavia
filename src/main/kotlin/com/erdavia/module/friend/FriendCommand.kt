package com.erdavia.module.friend

import com.erdavia.util.CommandUtil.localized
import org.bukkit.entity.Player
import taboolib.common.platform.command.CommandBody
import taboolib.common.platform.command.CommandHeader
import taboolib.common.platform.command.PermissionDefault
import taboolib.common.platform.command.mainCommand
import taboolib.common.platform.command.subCommand

@CommandHeader(name = "friend", aliases = ["friends"], permissionDefault = PermissionDefault.TRUE)
object FriendCommand {

    @CommandBody
    val main = mainCommand {
        execute<Player> { sender, _, _ -> FriendMenu.open(sender) }
    }

    @CommandBody
    val add = playerSubCommand("sent") { sender, targetId -> FriendModule.sendRequest(sender.uniqueId, targetId) }

    @CommandBody
    val remove = playerSubCommand("removed") { sender, targetId -> FriendModule.remove(sender.uniqueId, targetId) }

    @CommandBody
    val accept = playerSubCommand("accepted") { sender, targetId -> FriendModule.accept(sender.uniqueId, targetId) }

    @CommandBody
    val deny = playerSubCommand("denied") { sender, targetId -> FriendModule.deny(sender.uniqueId, targetId) }

    @CommandBody
    val cancel = playerSubCommand("cancelled") { sender, targetId -> FriendModule.cancel(sender.uniqueId, targetId) }

    private fun playerSubCommand(
        successKey: String,
        action: (Player, java.util.UUID) -> FriendOperationResult,
    ) = subCommand {
        dynamic(comment = "player") {
            suggestion<Player> { _, _ -> FriendModule.suggestions() }
            execute<Player> { sender, _, argument ->
                if (!FriendModule.isActive) return@execute sender.localized("friend.messages.disabled")
                val targetId = FriendModule.resolvePlayerId(argument)
                    ?: return@execute sender.localized("friend.messages.player-missing", "player" to argument)
                val result = action(sender, targetId)
                val key = if (result == FriendOperationResult.Success) successKey else FriendMenu.resultKey(result)
                sender.localized("friend.messages.$key",
                    "player" to FriendModule.knownName(targetId))
            }
        }
    }
}
