package com.erdavia.module.trademarket

import com.erdavia.module.craft.CraftModule
import com.erdavia.module.currency.CurrencyModule
import com.erdavia.module.item.EquipmentItemDefinition
import com.erdavia.module.item.ItemModule
import com.erdavia.module.item.ItemViewRenderer
import com.erdavia.module.item.MaterialItemDefinition
import com.erdavia.module.player.PlayerModule
import org.bukkit.ChatColor
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import taboolib.common.platform.function.warning
import java.util.LinkedHashMap
import java.util.Locale
import java.util.UUID

object TradeMarketService {

    private val transactionLock = Any()
    private val listings = LinkedHashMap<UUID, TradeListing>()
    private lateinit var storage: TradeMarketStorage

    fun initialize(value: TradeMarketStorage) = synchronized(transactionLock) {
        storage = value
        listings.clear()
        value.load().forEach { listing ->
            require(listings.put(listing.id, listing) == null) { "Duplicate trade market listing ${listing.id}." }
        }
    }

    fun save() = synchronized(transactionLock) {
        if (::storage.isInitialized) storage.save(listings.values)
    }

    fun clear() = synchronized(transactionLock) {
        listings.clear()
    }

    fun listing(id: UUID): TradeListing? = synchronized(transactionLock) { listings[id] }

    fun ownedBy(owner: UUID): List<TradeListing> = synchronized(transactionLock) {
        listings.values.filter { it.sellerId == owner }.sortedByDescending(TradeListing::createdAt)
    }

    fun search(viewer: Player, state: MarketSearchState): List<TradeListing> {
        val snapshot = synchronized(transactionLock) { listings.values.toList() }
        val query = state.name?.trim()?.lowercase(Locale.ROOT)?.takeIf(String::isNotEmpty)
        val filtered = snapshot.asSequence()
            .filter(state.type::matches)
            .filter { listing -> state.minimumLevel?.let { listing.requirements.level >= it } ?: true }
            .filter { listing -> state.maximumLevel?.let { listing.requirements.level <= it } ?: true }
            .filter { listing -> state.playerClass?.let { it in listing.requirements.classes } ?: true }
            .filter { listing ->
                val skill = state.skillId ?: return@filter true
                val points = listing.requirements.skillPoints[skill] ?: 0
                (state.minimumSkill?.let { points >= it } ?: true) &&
                    (state.maximumSkill?.let { points <= it } ?: true)
            }
            .filter { listing ->
                if (query == null) return@filter true
                val rendered = ItemViewRenderer.render(listing.item, viewer)
                val name = rendered.itemMeta?.displayName.orEmpty()
                ChatColor.stripColor(name).orEmpty().lowercase(Locale.ROOT).contains(query)
            }
        val comparator = when (state.sort) {
            MarketSort.NEWEST -> compareByDescending<TradeListing> { it.createdAt }.thenBy { it.id }
            MarketSort.OLDEST -> compareBy<TradeListing> { it.createdAt }.thenBy { it.id }
            MarketSort.CHEAPEST -> compareBy<TradeListing> { it.price }.thenByDescending { it.createdAt }
            MarketSort.MOST_EXPENSIVE -> compareByDescending<TradeListing> { it.price }.thenByDescending { it.createdAt }
        }
        return filtered.sortedWith(comparator).toList()
    }

    fun sell(player: Player, price: Long): MarketSellResult = synchronized(transactionLock) {
        if (!TradeMarketModule.isActive) return@synchronized MarketSellResult.Disabled
        val settings = TradeMarketModule.settings
        if (price !in settings.minimumPrice..settings.maximumPrice) return@synchronized MarketSellResult.InvalidPrice
        if (listings.values.count { it.sellerId == player.uniqueId } >= settings.maximumListingsPerPlayer) {
            return@synchronized MarketSellResult.ListingLimit
        }
        val held = player.inventory.itemInMainHand
        if (held.type == Material.AIR || held.amount <= 0) return@synchronized MarketSellResult.EmptyHand
        val data = ItemModule.data(held) ?: return@synchronized MarketSellResult.UnmanagedItem
        val definition = (if (data.crafted != null) CraftModule.definition(data) else ItemModule.definition(data.itemId))
            ?: return@synchronized MarketSellResult.UnmanagedItem
        val equipmentType = (definition as? EquipmentItemDefinition)?.equipmentType
        val listing = TradeListing(
            id = UUID.randomUUID(),
            sellerId = player.uniqueId,
            sellerName = player.name,
            price = price,
            createdAt = System.currentTimeMillis(),
            itemId = definition.id,
            category = definition.category,
            equipmentType = equipmentType,
            requirements = definition.requirements,
            item = held.clone(),
        )
        player.inventory.setItemInMainHand(ItemStack(Material.AIR))
        listings[listing.id] = listing
        try {
            storage.save(listings.values)
            MarketSellResult.Success(listing)
        } catch (error: Throwable) {
            listings.remove(listing.id)
            giveOrDrop(player, listing.item)
            logFailure("sell:${listing.id}", error)
            MarketSellResult.StorageFailure
        }
    }

    fun buy(buyer: Player, listingId: UUID): MarketPurchaseResult = synchronized(transactionLock) {
        if (!TradeMarketModule.isActive) return@synchronized MarketPurchaseResult.Disabled
        val listing = listings[listingId] ?: return@synchronized MarketPurchaseResult.Missing
        if (listing.sellerId == buyer.uniqueId) return@synchronized MarketPurchaseResult.OwnListing
        val buyerData = PlayerModule.get(buyer)
        val sellerData = PlayerModule.load(listing.sellerId) ?: return@synchronized MarketPurchaseResult.SellerMissing
        if (buyerData.currency < listing.price) return@synchronized MarketPurchaseResult.InsufficientFunds
        if (listing.price > CurrencyModule.settings.maximumBalance - sellerData.currency) {
            return@synchronized MarketPurchaseResult.SellerMaximum
        }
        val oldBuyerBalance = buyerData.currency
        val oldSellerBalance = sellerData.currency
        return@synchronized try {
            check(buyerData.withdrawCurrency(listing.price))
            check(sellerData.depositCurrency(listing.price, CurrencyModule.settings.maximumBalance))
            listings.remove(listing.id)
            PlayerModule.save(buyerData)
            PlayerModule.save(sellerData)
            storage.save(listings.values)
            giveOrDrop(buyer, listing.item.clone())
            MarketPurchaseResult.Success(listing, buyerData.currency)
        } catch (error: Throwable) {
            buyerData.setCurrency(oldBuyerBalance)
            sellerData.setCurrency(oldSellerBalance)
            listings[listing.id] = listing
            runCatching { PlayerModule.save(buyerData) }
            runCatching { PlayerModule.save(sellerData) }
            runCatching { storage.save(listings.values) }
            logFailure("buy:${listing.id}", error)
            MarketPurchaseResult.StorageFailure
        }
    }

    fun cancel(owner: Player, listingId: UUID): MarketCancelResult = synchronized(transactionLock) {
        if (!TradeMarketModule.isActive) return@synchronized MarketCancelResult.Disabled
        val listing = listings[listingId] ?: return@synchronized MarketCancelResult.Missing
        if (listing.sellerId != owner.uniqueId) return@synchronized MarketCancelResult.NotOwner
        listings.remove(listing.id)
        return@synchronized try {
            storage.save(listings.values)
            giveOrDrop(owner, listing.item.clone())
            MarketCancelResult.Success(listing)
        } catch (error: Throwable) {
            listings[listing.id] = listing
            logFailure("cancel:${listing.id}", error)
            MarketCancelResult.StorageFailure
        }
    }

    private fun giveOrDrop(player: Player, item: ItemStack) {
        player.inventory.addItem(item).values.forEach { overflow ->
            player.world.dropItemNaturally(player.location, overflow)
        }
        player.updateInventory()
    }

    private fun logFailure(operation: String, error: Throwable) {
        warning(
            com.erdavia.module.language.LanguageModule.defaultText(
                "logs.trademarket-storage-failed",
                "operation" to operation,
                "error" to (error.message ?: error.javaClass.simpleName),
            ),
        )
    }
}
