package com.erdavia.module.item

import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.localized
import com.erdavia.util.CommandUtil.onlinePlayer
import com.erdavia.util.CommandUtil.onlinePlayerNames
import org.bukkit.Material
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import taboolib.common.platform.command.CommandBody
import taboolib.common.platform.command.CommandHeader
import taboolib.common.platform.command.PermissionDefault
import taboolib.common.platform.command.mainCommand

@CommandHeader(
    name = "item",
    permission = "erdavia.item.admin",
    permissionDefault = PermissionDefault.OP,
)
object ItemAdminCommand {

    @CommandBody
    val main = mainCommand {
        literal("give") {
            dynamic(comment = "player") {
                suggestion<CommandSender> { _, _ -> onlinePlayerNames() }
                dynamic(comment = "item-id") {
                    suggestion<CommandSender> { _, _ -> ItemModule.definitions().map(ItemDefinition::id) }
                    dynamic(optional = true, comment = "amount") {
                        execute<CommandSender> { sender, context, argument ->
                            give(sender, context["player"], context["item-id"], argument.toIntOrNull())
                        }
                    }
                    execute<CommandSender> { sender, context, itemId ->
                        give(sender, context["player"], itemId, 1)
                    }
                }
            }
        }
        literal("inspect") {
            execute<Player> { sender, _, _ -> inspect(sender) }
        }
        literal("raw") {
            execute<Player> { sender, _, _ -> inspectRawDisplay(sender) }
        }
        literal("manage") {
            execute<Player> { sender, _, _ ->
                if (!ItemModule.isActive || !ItemModule.settings.adminBrowser.enabled) {
                    return@execute sender.localized("item.admin.messages.disabled")
                }
                ItemAdminMenus.openRoot(sender)
            }
        }
        literal("identifier") {
            literal("remove") {
                execute<Player> { sender, _, _ ->
                    if (IdentifierService.removeNearest(sender)) {
                        sender.localized("item.command.identifier-removed")
                    } else {
                        sender.localized("item.command.identifier-missing")
                    }
                }
            }
            execute<Player> { sender, _, _ ->
                val villager = IdentifierService.spawn(sender)
                    ?: return@execute sender.localized("item.command.identifier-disabled")
                sender.localized("item.command.identifier-created", "name" to villager.customName)
            }
        }
        execute<CommandSender> { sender, _, _ ->
            sender.localized("item.command.usage")
        }
    }

    private fun give(sender: CommandSender, playerName: String, itemId: String, requestedAmount: Int?) {
        if (!ItemModule.isActive) return sender.localized("item.command.module-disabled")
        val target = onlinePlayer(playerName) ?: return sender.localized("common.player-not-found", "player" to playerName)
        val definition = ItemModule.definition(itemId) ?: return sender.localized("item.command.item-missing", "item" to itemId)
        val amount = requestedAmount?.takeIf { it in 1..64 }
            ?: return sender.localized("item.command.invalid-amount")
        repeat(amount) {
            val item = ItemModule.create(definition.id) ?: return@repeat
            target.inventory.addItem(item).values.forEach { overflow ->
                target.world.dropItemNaturally(target.location, overflow)
            }
        }
        target.updateInventory()
        val uuidMode = LanguageModule.text(
            sender,
            if (ItemModule.generatesUuid(definition)) "item.command.uuid-unique" else "item.command.uuid-stackable",
        )
        sender.localized(
            "item.command.given",
            "player" to target.name,
            "amount" to amount,
            "item" to definition.id,
            "uuid-mode" to uuidMode,
        )
    }

    private fun inspect(player: Player) {
        val data = ItemModule.data(player.inventory.itemInMainHand)
            ?: return player.localized("item.command.unmanaged")
        val none = LanguageModule.text(player, "common.none")
        player.localized("item.command.inspect", "item" to data.itemId, "uuid" to (data.uniqueId ?: none))
        val rerolls = data.rerolls?.let { " rerolls=$it" }.orEmpty()
        player.localized(
            "item.command.inspect-schema",
            "schema" to data.schemaVersion,
            "identified" to data.identified,
            "rerolls" to rerolls,
        )
        player.localized("item.command.inspect-rolls", "rolls" to ItemDataCodec.encodeRolls(data.rolls).ifEmpty { none })
        data.crafted?.let { crafted ->
            player.localized(
                "item.command.inspect-crafted",
                "type" to crafted.equipmentType.id,
                "materials" to crafted.materialIds.joinToString(),
            )
            player.localized(
                "item.command.inspect-ranges",
                "ranges" to ItemDataCodec.encodeStatRanges(crafted.statRanges).ifEmpty { none },
            )
        }
    }

    private fun inspectRawDisplay(player: Player) {
        val item = player.inventory.itemInMainHand
        if (item.type == Material.AIR) return player.localized("item.command.hold-inspect")
        val meta = item.itemMeta ?: return player.localized("item.command.no-meta")
        val empty = LanguageModule.text(player, "item.command.raw-empty")
        val rawName = if (meta.hasDisplayName()) readableRawText(meta.displayName) else empty
        val rawLore = meta.lore.orEmpty()

        player.localized("item.command.raw-title")
        player.localized("item.command.raw-name", "name" to rawName)
        if (rawLore.isEmpty()) {
            player.localized("item.command.raw-lore-empty", "empty" to empty)
        } else {
            player.localized("item.command.raw-lore-title", "amount" to rawLore.size)
            rawLore.forEachIndexed { index, line ->
                player.localized("item.command.raw-lore-line", "index" to index + 1, "line" to readableRawText(line))
            }
        }
    }

    private fun readableRawText(value: String): String = value.replace('§', '&')
}

@CommandHeader(
    name = "identify",
    aliases = ["identifier"],
    permissionDefault = PermissionDefault.TRUE,
)
object IdentifyCommand {

    @CommandBody
    val main = mainCommand {
        execute<Player> { player, _, _ ->
            if (!ItemModule.isActive || !ItemModule.settings.identifier.enabled ||
                !ItemModule.settings.identifier.commandEnabled
            ) {
                return@execute player.localized("item.command.identifier-unavailable")
            }
            IdentifierMenu.open(player)
        }
    }
}
