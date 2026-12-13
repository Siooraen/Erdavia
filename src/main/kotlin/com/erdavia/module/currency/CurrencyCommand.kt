package com.erdavia.module.currency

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

@CommandHeader(
    name = "money",
    aliases = ["balance", "currency"],
    permissionDefault = PermissionDefault.TRUE,
)
object CurrencyCommand {

    @CommandBody
    val main = mainCommand {
        literal("pay") {
            dynamic(comment = "player") {
                suggestion<Player> { _, _ -> onlinePlayerNames() }
                dynamic(comment = "amount") {
                    execute<Player> { sender, context, argument ->
                        pay(sender, context["player"], argument.toLongOrNull())
                    }
                }
            }
        }
        literal("set") {
            dynamic(comment = "player") {
                suggestion<CommandSender> { _, _ -> onlinePlayerNames() }
                dynamic(comment = "amount") {
                    execute<CommandSender> { sender, context, argument ->
                        adminAmount(sender, context["player"], argument) { target, amount ->
                            CurrencyModule.setBalance(target, amount)
                            sender.localized(
                                "currency.command.updated",
                                "player" to target.name,
                                "balance" to CurrencyModule.format(sender, amount),
                            )
                        }
                    }
                }
            }
        }
        literal("add") {
            dynamic(comment = "player") {
                suggestion<CommandSender> { _, _ -> onlinePlayerNames() }
                dynamic(comment = "amount") {
                    execute<CommandSender> { sender, context, argument ->
                        adminAmount(sender, context["player"], argument) { target, amount ->
                            if (!CurrencyModule.deposit(target, amount)) {
                                sender.localized("currency.command.maximum")
                            } else {
                                sender.localized(
                                    "currency.command.updated",
                                    "player" to target.name,
                                    "balance" to CurrencyModule.format(sender, target.currency),
                                )
                            }
                        }
                    }
                }
            }
        }
        literal("take") {
            dynamic(comment = "player") {
                suggestion<CommandSender> { _, _ -> onlinePlayerNames() }
                dynamic(comment = "amount") {
                    execute<CommandSender> { sender, context, argument ->
                        adminAmount(sender, context["player"], argument) { target, amount ->
                            if (!CurrencyModule.withdraw(target, amount)) {
                                sender.localized("currency.command.insufficient")
                            } else {
                                sender.localized(
                                    "currency.command.updated",
                                    "player" to target.name,
                                    "balance" to CurrencyModule.format(sender, target.currency),
                                )
                            }
                        }
                    }
                }
            }
        }
        execute<Player> { sender, _, _ ->
            if (!CurrencyModule.isActive) return@execute sender.localized("currency.command.disabled")
            val data = PlayerModule.getOrNull(sender)
                ?: return@execute sender.localized("player.profile.no-active-profile")
            sender.localized("currency.command.balance", "balance" to CurrencyModule.format(sender, data.currency))
        }
    }

    private fun adminAmount(
        sender: CommandSender,
        playerName: String,
        amountInput: String,
        action: (com.erdavia.module.player.Player, Long) -> Unit,
    ) {
        if (!sender.hasPermission(CurrencyModule.ADMIN_PERMISSION)) {
            return sender.localized("common.no-permission")
        }
        if (!CurrencyModule.isActive) return sender.localized("currency.command.disabled")
        val bukkit = onlinePlayer(playerName)
            ?: return sender.localized("common.player-not-found", "player" to playerName)
        val amount = amountInput.toLongOrNull()?.takeIf { it >= 0L }
            ?: return sender.localized("currency.command.invalid-amount")
        val data = PlayerModule.getOrNull(bukkit)
            ?: return sender.localized("player.profile.no-active-profile")
        action(data, amount)
    }

    private fun pay(sender: Player, targetName: String, amountValue: Long?) {
        if (!CurrencyModule.isActive) return sender.localized("currency.command.disabled")
        val amount = amountValue?.takeIf { it > 0L }
            ?: return sender.localized("currency.command.invalid-amount")
        val target = onlinePlayer(targetName)
            ?: return sender.localized("common.player-not-found", "player" to targetName)
        when (CurrencyModule.transfer(sender.uniqueId, target.uniqueId, amount)) {
            is CurrencyTransferResult.Success -> {
                sender.localized("currency.command.paid", "player" to target.name, "amount" to CurrencyModule.format(sender, amount))
                target.localized("currency.command.received", "player" to sender.name, "amount" to CurrencyModule.format(target, amount))
            }
            CurrencyTransferResult.SameAccount -> sender.localized("currency.command.same-account")
            CurrencyTransferResult.InsufficientFunds -> sender.localized("currency.command.insufficient")
            CurrencyTransferResult.TargetMaximum -> sender.localized("currency.command.maximum")
            else -> sender.localized("currency.command.failed")
        }
    }

}
