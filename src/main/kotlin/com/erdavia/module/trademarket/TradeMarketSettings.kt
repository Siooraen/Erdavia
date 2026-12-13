package com.erdavia.module.trademarket

import com.erdavia.util.ConfigurationUtil.optionalPositiveInt
import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredInt
import com.erdavia.util.ConfigurationUtil.requiredIntegerList
import com.erdavia.util.ConfigurationUtil.requiredLong
import com.erdavia.util.ConfigurationUtil.requiredString
import com.erdavia.util.ConfigurationUtil.requiredStringList
import org.bukkit.Material
import com.erdavia.util.UiSoundSettings
import taboolib.module.configuration.Configuration
import java.time.format.DateTimeFormatter
import java.util.Locale

data class MarketButtonSettings(
    val material: String,
    val customModelData: Int?,
    val name: String,
    val lore: List<String>,
    val sound: UiSoundSettings,
)

data class MarketActionSlots(
    val previous: Int,
    val sort: Int,
    val filters: Int,
    val mine: Int,
    val balance: Int,
    val search: Int,
    val clear: Int,
    val close: Int,
    val next: Int,
)

data class MarketFilterSlots(
    val type: Int,
    val minimumLevel: Int,
    val maximumLevel: Int,
    val playerClass: Int,
    val skill: Int,
    val minimumSkill: Int,
    val maximumSkill: Int,
    val reset: Int,
    val back: Int,
)

data class MarketConfirmSlots(
    val preview: Int,
    val confirm: Int,
    val cancel: Int,
)

data class TradeMarketUiSettings(
    val rows: Int,
    val title: String,
    val mineTitle: String,
    val filterTitle: String,
    val purchaseTitle: String,
    val cancelTitle: String,
    val listingSlots: List<Int>,
    val actions: MarketActionSlots,
    val filters: MarketFilterSlots,
    val confirmation: MarketConfirmSlots,
    val buttons: Map<String, MarketButtonSettings>,
    val sounds: Map<String, UiSoundSettings>,
)

data class TradeMarketDisplaySettings(
    val listingLore: List<String>,
    val mineListingLore: List<String>,
    val dateTimePattern: String,
)

data class TradeMarketMessageSettings(
    val disabled: String,
    val invalidPrice: String,
    val emptyHand: String,
    val unmanagedItem: String,
    val listingLimit: String,
    val listed: String,
    val listingMissing: String,
    val ownListing: String,
    val insufficientFunds: String,
    val sellerMaximum: String,
    val sellerMissing: String,
    val purchaseSuccess: String,
    val itemSold: String,
    val cancelled: String,
    val notOwner: String,
    val storageFailure: String,
    val invalidNumber: String,
    val inputCancelled: String,
    val inputCancelHint: String,
    val namePrompt: String,
    val numberPrompt: String,
)

data class TradeMarketSettings(
    val enabled: Boolean,
    val minimumPrice: Long,
    val maximumPrice: Long,
    val maximumListingsPerPlayer: Int,
    val ui: TradeMarketUiSettings,
    val display: TradeMarketDisplaySettings,
    val messages: TradeMarketMessageSettings,
) {
    companion object {
        private val buttonIds = listOf(
            "previous", "next", "close", "sort", "search", "filters", "mine", "balance", "clear",
            "back", "confirm-purchase", "confirm-cancel", "filter-type", "filter-min-level",
            "filter-max-level", "filter-class", "filter-skill", "filter-min-skill", "filter-max-skill",
            "filter-reset",
        )

        fun from(config: Configuration): TradeMarketSettings {
            val minimumPrice = config.requiredLong("minimum-price")
            val maximumPrice = config.requiredLong("maximum-price")
            require(minimumPrice > 0L) { "trademarket.yml minimum-price must be positive." }
            require(maximumPrice >= minimumPrice) {
                "trademarket.yml maximum-price must not be lower than minimum-price."
            }
            val maximumListings = config.requiredInt("maximum-listings-per-player")
            require(maximumListings > 0) { "maximum-listings-per-player must be positive." }
            val rows = config.requiredInt("ui.rows")
            require(rows in 1..6) { "trademarket.yml ui.rows must be between 1 and 6." }
            val inventorySize = rows * 9
            val listingSlots = config.requiredIntegerList("ui.listing-slots")
            require(listingSlots.isNotEmpty() && listingSlots.distinct().size == listingSlots.size) {
                "trademarket.yml ui.listing-slots must contain unique slots."
            }
            require(listingSlots.all { it in 0 until inventorySize }) {
                "trademarket.yml ui.listing-slots contains a slot outside the inventory."
            }
            val actions = MarketActionSlots(
                previous = config.requiredInt("ui.action-slots.previous"),
                sort = config.requiredInt("ui.action-slots.sort"),
                filters = config.requiredInt("ui.action-slots.filters"),
                mine = config.requiredInt("ui.action-slots.mine"),
                balance = config.requiredInt("ui.action-slots.balance"),
                search = config.requiredInt("ui.action-slots.search"),
                clear = config.requiredInt("ui.action-slots.clear"),
                close = config.requiredInt("ui.action-slots.close"),
                next = config.requiredInt("ui.action-slots.next"),
            )
            validateSlots("ui.action-slots", actions.values(), inventorySize, listingSlots)
            val filters = MarketFilterSlots(
                type = config.requiredInt("ui.filter-slots.type"),
                minimumLevel = config.requiredInt("ui.filter-slots.minimum-level"),
                maximumLevel = config.requiredInt("ui.filter-slots.maximum-level"),
                playerClass = config.requiredInt("ui.filter-slots.class"),
                skill = config.requiredInt("ui.filter-slots.skill"),
                minimumSkill = config.requiredInt("ui.filter-slots.minimum-skill"),
                maximumSkill = config.requiredInt("ui.filter-slots.maximum-skill"),
                reset = config.requiredInt("ui.filter-slots.reset"),
                back = config.requiredInt("ui.filter-slots.back"),
            )
            validateSlots("ui.filter-slots", filters.values(), inventorySize, emptyList())
            val confirmation = MarketConfirmSlots(
                preview = config.requiredInt("ui.confirmation-slots.preview"),
                confirm = config.requiredInt("ui.confirmation-slots.confirm"),
                cancel = config.requiredInt("ui.confirmation-slots.cancel"),
            )
            validateSlots("ui.confirmation-slots", confirmation.values(), inventorySize, emptyList())
            val pattern = config.requiredString("display.date-time-pattern")
            runCatching { DateTimeFormatter.ofPattern(pattern) }
                .getOrElse { error("trademarket.yml display.date-time-pattern is invalid: ${it.message}") }
            val sounds = buttonIds.associateWith { id -> UiSoundSettings.read(config, "ui.sounds.$id") }
            return TradeMarketSettings(
                enabled = config.requiredBoolean("enabled"),
                minimumPrice = minimumPrice,
                maximumPrice = maximumPrice,
                maximumListingsPerPlayer = maximumListings,
                ui = TradeMarketUiSettings(
                    rows = rows,
                    title = config.requiredString("ui.title"),
                    mineTitle = config.requiredString("ui.mine-title"),
                    filterTitle = config.requiredString("ui.filter-title"),
                    purchaseTitle = config.requiredString("ui.purchase-title"),
                    cancelTitle = config.requiredString("ui.cancel-title"),
                    listingSlots = listingSlots,
                    actions = actions,
                    filters = filters,
                    confirmation = confirmation,
                    buttons = buttonIds.associateWith { id -> button(config, "ui.buttons.$id") },
                    sounds = sounds,
                ),
                display = TradeMarketDisplaySettings(
                    listingLore = config.requiredStringList("display.listing-lore"),
                    mineListingLore = config.requiredStringList("display.mine-listing-lore"),
                    dateTimePattern = pattern,
                ),
                messages = TradeMarketMessageSettings(
                    disabled = config.requiredString("messages.disabled"),
                    invalidPrice = config.requiredString("messages.invalid-price"),
                    emptyHand = config.requiredString("messages.empty-hand"),
                    unmanagedItem = config.requiredString("messages.unmanaged-item"),
                    listingLimit = config.requiredString("messages.listing-limit"),
                    listed = config.requiredString("messages.listed"),
                    listingMissing = config.requiredString("messages.listing-missing"),
                    ownListing = config.requiredString("messages.own-listing"),
                    insufficientFunds = config.requiredString("messages.insufficient-funds"),
                    sellerMaximum = config.requiredString("messages.seller-maximum"),
                    sellerMissing = config.requiredString("messages.seller-missing"),
                    purchaseSuccess = config.requiredString("messages.purchase-success"),
                    itemSold = config.requiredString("messages.item-sold"),
                    cancelled = config.requiredString("messages.cancelled"),
                    notOwner = config.requiredString("messages.not-owner"),
                    storageFailure = config.requiredString("messages.storage-failure"),
                    invalidNumber = config.requiredString("messages.invalid-number"),
                    inputCancelled = config.requiredString("messages.input-cancelled"),
                    inputCancelHint = config.requiredString("messages.input-cancel-hint"),
                    namePrompt = config.requiredString("messages.name-prompt"),
                    numberPrompt = config.requiredString("messages.number-prompt"),
                ),
            )
        }

        private fun button(config: Configuration, path: String): MarketButtonSettings {
            val material = config.requiredString("$path.material").uppercase(Locale.ROOT)
            require(Material.matchMaterial(material) != null) { "Unknown market button material '$material' at '$path'." }
            return MarketButtonSettings(
                material = material,
                customModelData = config.optionalPositiveInt("$path.custom-model-data"),
                name = config.requiredString("$path.name"),
                lore = config.requiredStringList("$path.lore"),
                sound = if (config.getConfigurationSection("$path.sound") != null) UiSoundSettings.read(config, "$path.sound") else UiSoundSettings.DISABLED,
            )
        }

        private fun validateSlots(path: String, slots: List<Int>, size: Int, excluded: List<Int>) {
            require(slots.distinct().size == slots.size && slots.all { it in 0 until size }) {
                "trademarket.yml $path must contain unique slots inside the inventory."
            }
            require(slots.none(excluded::contains)) { "trademarket.yml $path cannot overlap ui.listing-slots." }
        }

        private fun MarketActionSlots.values() = listOf(previous, sort, filters, mine, balance, search, clear, close, next)
        private fun MarketFilterSlots.values() = listOf(
            type, minimumLevel, maximumLevel, playerClass, skill, minimumSkill, maximumSkill, reset, back,
        )
        private fun MarketConfirmSlots.values() = listOf(preview, confirm, cancel)
    }
}
