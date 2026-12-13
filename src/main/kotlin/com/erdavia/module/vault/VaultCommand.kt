package com.erdavia.module.vault

import com.erdavia.util.CommandUtil.localized
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import taboolib.common.platform.command.CommandBody
import taboolib.common.platform.command.CommandHeader
import taboolib.common.platform.command.PermissionDefault
import taboolib.common.platform.command.mainCommand

@CommandHeader(name = "vault", permission = "erdavia.vault.admin", permissionDefault = PermissionDefault.OP)
object VaultCommand {
    @CommandBody
    val main = mainCommand {
        literal("block") {
            literal("add") {
                execute<Player> { sender, _, _ ->
                    add(sender, VaultModule.settings.defaultKind)
                }
                dynamic("kind") {
                    suggestion<Player> { _, _ -> listOf("shared", "private") }
                    execute<Player> { sender, _, value ->
                        val kind = runCatching { VaultKind.valueOf(value.uppercase()) }.getOrNull()
                            ?: return@execute sender.localized("vault.block.invalid-kind")
                        add(sender, kind)
                    }
                }
            }
            literal("remove") {
                execute<Player> { sender, _, _ ->
                    val block = sender.getTargetBlockExact(8)
                    if (block == null) return@execute sender.localized("vault.block.invalid")
                    runCatching {
                        if (VaultModule.blocks.remove(block.location)) sender.localized("vault.block.removed")
                        else sender.localized("vault.block.missing")
                    }.onFailure { sender.localized("vault.storage-failure") }
                }
            }
            literal("list") {
                execute<CommandSender> { sender, _, _ ->
                    sender.localized("vault.block.list", "count" to VaultModule.blocks.all().size)
                    VaultModule.blocks.all().forEach { (block, kind) ->
                        sender.localized("vault.block.line", "world" to block.world, "x" to block.x,
                            "y" to block.y, "z" to block.z, "kind" to kind.name.lowercase())
                    }
                }
            }
        }
        execute<CommandSender> { sender, _, _ -> sender.localized("vault.block.usage") }
    }

    private fun add(player: Player, kind: VaultKind) {
        val block = player.getTargetBlockExact(8) ?: return player.localized("vault.block.invalid")
        val container = block.state as? org.bukkit.block.Container
        if (container?.inventory?.contents?.any { it != null && !it.type.isAir } == true) {
            player.localized("vault.block.not-empty")
            return
        }
        runCatching {
            if (VaultModule.blocks.add(block.location, kind)) player.localized("vault.block.added")
            else player.localized("vault.block.exists")
        }.onFailure { player.localized("vault.storage-failure") }
    }
}
