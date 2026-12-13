package com.erdavia.module.trademarket

import com.erdavia.module.item.ItemRequirements
import com.erdavia.module.item.type.EquipmentKind
import com.erdavia.module.item.type.ItemCategory
import org.bukkit.inventory.ItemStack
import java.util.UUID

data class TradeListing(
    val id: UUID,
    val sellerId: UUID,
    val sellerName: String,
    val price: Long,
    val createdAt: Long,
    val itemId: String,
    val category: ItemCategory,
    val equipmentType: EquipmentKind?,
    val requirements: ItemRequirements,
    val item: ItemStack,
)

enum class MarketSort {
    NEWEST,
    OLDEST,
    CHEAPEST,
    MOST_EXPENSIVE;

    fun next(): MarketSort = entries[(ordinal + 1) % entries.size]
}

/**
 * Stable IDs used by the market UI. Equipment kinds intentionally share their
 * Item module IDs so a filter cannot drift away from the actual type registry.
 */
data class MarketTypeFilter(
    val id: String,
    val category: ItemCategory?,
    val equipmentType: EquipmentKind?,
) {
    fun matches(listing: TradeListing): Boolean {
        if (category != null && listing.category != category) return false
        return equipmentType == null || listing.equipmentType == equipmentType
    }

    companion object {
        val values: List<MarketTypeFilter> = buildList {
            add(MarketTypeFilter("ANY", null, null))
            add(MarketTypeFilter(ItemCategory.EQUIPMENT.id, ItemCategory.EQUIPMENT, null))
            add(MarketTypeFilter(ItemCategory.MATERIAL.id, ItemCategory.MATERIAL, null))
            EquipmentKind.entries.forEach { kind ->
                add(MarketTypeFilter(kind.id, ItemCategory.EQUIPMENT, kind))
            }
        }

        fun byId(id: String): MarketTypeFilter = values.firstOrNull { it.id == id }
            ?: error("Unknown market type filter '$id'.")
    }
}

data class MarketSearchState(
    val name: String? = null,
    val type: MarketTypeFilter = MarketTypeFilter.byId("ANY"),
    val minimumLevel: Int? = null,
    val maximumLevel: Int? = null,
    val playerClass: String? = null,
    val skillId: String? = null,
    val minimumSkill: Int? = null,
    val maximumSkill: Int? = null,
    val sort: MarketSort = MarketSort.NEWEST,
)

sealed interface MarketSellResult {
    data class Success(val listing: TradeListing) : MarketSellResult
    data object Disabled : MarketSellResult
    data object InvalidPrice : MarketSellResult
    data object EmptyHand : MarketSellResult
    data object UnmanagedItem : MarketSellResult
    data object ListingLimit : MarketSellResult
    data object StorageFailure : MarketSellResult
}

sealed interface MarketPurchaseResult {
    data class Success(val listing: TradeListing, val buyerBalance: Long) : MarketPurchaseResult
    data object Disabled : MarketPurchaseResult
    data object Missing : MarketPurchaseResult
    data object OwnListing : MarketPurchaseResult
    data object BuyerMissing : MarketPurchaseResult
    data object SellerMissing : MarketPurchaseResult
    data object InsufficientFunds : MarketPurchaseResult
    data object SellerMaximum : MarketPurchaseResult
    data object StorageFailure : MarketPurchaseResult
}

sealed interface MarketCancelResult {
    data class Success(val listing: TradeListing) : MarketCancelResult
    data object Disabled : MarketCancelResult
    data object Missing : MarketCancelResult
    data object NotOwner : MarketCancelResult
    data object StorageFailure : MarketCancelResult
}
