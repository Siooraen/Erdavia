package com.erdavia.module.trademarket

import com.erdavia.module.currency.CurrencyModule
import org.bukkit.entity.Player
import taboolib.common.platform.command.CommandBody
import taboolib.common.platform.command.CommandHeader
import taboolib.common.platform.command.PermissionDefault
import taboolib.common.platform.command.mainCommand

@CommandHeader(
    name = "market",
    aliases = ["trademarket", "tm"],
    permissionDefault = PermissionDefault.TRUE,
)
object TradeMarketCommand {

    @CommandBody
    val main = mainCommand {
        literal("sell") {
            dynamic(comment = "price") {
                execute<Player> { sender, _, argument ->
                    val price = argument.toLongOrNull()
                    if (price == null) {
                        TradeMarketMenus.message(sender, TradeMarketModule.settings.messages.invalidPrice)
                        return@execute
                    }
                    when (val result = TradeMarketService.sell(sender, price)) {
                        is MarketSellResult.Success -> TradeMarketMenus.message(
                            sender,
                            TradeMarketModule.settings.messages.listed,
                            "price" to CurrencyModule.format(sender, result.listing.price),
                        )
                        MarketSellResult.Disabled -> TradeMarketMenus.message(sender, TradeMarketModule.settings.messages.disabled)
                        MarketSellResult.InvalidPrice -> TradeMarketMenus.message(sender, TradeMarketModule.settings.messages.invalidPrice)
                        MarketSellResult.EmptyHand -> TradeMarketMenus.message(sender, TradeMarketModule.settings.messages.emptyHand)
                        MarketSellResult.UnmanagedItem -> TradeMarketMenus.message(sender, TradeMarketModule.settings.messages.unmanagedItem)
                        MarketSellResult.ListingLimit -> TradeMarketMenus.message(sender, TradeMarketModule.settings.messages.listingLimit)
                        MarketSellResult.StorageFailure -> TradeMarketMenus.message(sender, TradeMarketModule.settings.messages.storageFailure)
                    }
                }
            }
        }
        literal("mine") {
            execute<Player> { sender, _, _ -> TradeMarketMenus.openMine(sender) }
        }
        execute<Player> { sender, _, _ -> TradeMarketMenus.open(sender) }
    }
}
