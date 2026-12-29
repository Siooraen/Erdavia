package com.erdavia.module.trademarket

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import net.kyori.adventure.text.format.TextDecoration
import com.erdavia.module.currency.CurrencyModule
import com.erdavia.module.item.BukkitItemCodec
import com.erdavia.module.item.ItemModule
import com.erdavia.module.language.LanguageModule
import com.erdavia.module.player.PlayerModule
import com.erdavia.util.CommandUtil.color
import com.erdavia.util.setModelData
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import taboolib.module.ui.openMenu
import taboolib.module.ui.type.Chest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil

object TradeMarketMenus {

    private val states = ConcurrentHashMap<UUID, MarketSearchState>()
    private val openMenus = ConcurrentHashMap.newKeySet<UUID>()

    private fun play(player: Player, id: String) {
        TradeMarketModule.settings.ui.sounds[id]?.play(player)
    }

    fun open(player: Player, requestedPage: Int = 0) {
        if (!TradeMarketModule.isActive) {
            message(player, TradeMarketModule.settings.messages.disabled)
            return
        }
        val settings = TradeMarketModule.settings
        val state = states.computeIfAbsent(player.uniqueId) { MarketSearchState() }
        val listings = TradeMarketService.search(player, state)
        val pageSize = settings.ui.listingSlots.size
        val pages = maxOf(1, ceil(listings.size.toDouble() / pageSize).toInt())
        val page = requestedPage.coerceIn(0, pages - 1)
        val pageListings = listings.drop(page * pageSize).take(pageSize)
        player.openMenu<Chest>(render(player, settings.ui.title, "page" to page + 1, "pages" to pages)) {
            rows(settings.ui.rows)
            handLocked(true)
            onClick { event -> event.isCancelled = true }
            onClose { openMenus.remove(player.uniqueId) }
            pageListings.forEachIndexed { index, listing ->
                    set(settings.ui.listingSlots[index], listingIcon(player, listing, mine = false)) {
                    openPurchaseConfirmation(player, listing.id, page)
                }
            }
            if (page > 0) set(settings.ui.actions.previous, button(player, "previous", "page" to page, "pages" to pages)) {
                play(player, "previous"); open(player, page - 1)
            }
            if (page + 1 < pages) set(settings.ui.actions.next, button(player, "next", "page" to page + 2, "pages" to pages)) {
                play(player, "next"); open(player, page + 1)
            }
            set(settings.ui.actions.sort, button(player, "sort", "value" to sortName(player, state.sort))) {
                play(player, "sort"); update(player) { it.copy(sort = it.sort.next()) }
                open(player)
            }
            set(settings.ui.actions.filters, button(player, "filters", "summary" to filterSummary(player, state))) {
                play(player, "filters"); openFilters(player)
            }
            set(settings.ui.actions.mine, button(player, "mine", "count" to TradeMarketService.ownedBy(player.uniqueId).size)) {
                play(player, "mine"); openMine(player)
            }
            set(
                settings.ui.actions.balance,
                button(player, "balance", "balance" to CurrencyModule.format(player, PlayerModule.get(player).currency)),
            ) { play(player, "balance") }
            set(settings.ui.actions.search, button(player, "search", "value" to displayNullable(player, state.name))) {
                play(player, "search"); requestName(player)
            }
            set(settings.ui.actions.clear, button(player, "clear")) {
                play(player, "clear"); states[player.uniqueId] = MarketSearchState()
                open(player)
            }
            set(settings.ui.actions.close, button(player, "close")) { play(player, "close"); player.closeInventory() }
        }
        openMenus.add(player.uniqueId)
    }

    fun openMine(player: Player, requestedPage: Int = 0) {
        if (!TradeMarketModule.isActive) return message(player, TradeMarketModule.settings.messages.disabled)
        val settings = TradeMarketModule.settings
        val listings = TradeMarketService.ownedBy(player.uniqueId)
        val pageSize = settings.ui.listingSlots.size
        val pages = maxOf(1, ceil(listings.size.toDouble() / pageSize).toInt())
        val page = requestedPage.coerceIn(0, pages - 1)
        player.openMenu<Chest>(render(player, settings.ui.mineTitle, "page" to page + 1, "pages" to pages)) {
            rows(settings.ui.rows)
            handLocked(true)
            onClick { event -> event.isCancelled = true }
            onClose { openMenus.remove(player.uniqueId) }
            listings.drop(page * pageSize).take(pageSize).forEachIndexed { index, listing ->
                set(settings.ui.listingSlots[index], listingIcon(player, listing, mine = true)) {
                    openCancelConfirmation(player, listing.id, page)
                }
            }
            if (page > 0) set(settings.ui.actions.previous, button(player, "previous")) { play(player, "previous"); openMine(player, page - 1) }
            if (page + 1 < pages) set(settings.ui.actions.next, button(player, "next")) { play(player, "next"); openMine(player, page + 1) }
            set(settings.ui.actions.balance, button(player, "balance", "balance" to CurrencyModule.format(player, PlayerModule.get(player).currency))) { play(player, "balance") }
            set(settings.ui.actions.close, button(player, "back")) { play(player, "back"); open(player) }
        }
        openMenus.add(player.uniqueId)
    }

    private fun openFilters(player: Player) {
        val settings = TradeMarketModule.settings
        val state = states.computeIfAbsent(player.uniqueId) { MarketSearchState() }
        player.openMenu<Chest>(render(player, settings.ui.filterTitle)) {
            rows(settings.ui.rows)
            handLocked(true)
            onClick { event -> event.isCancelled = true }
            onClose { openMenus.remove(player.uniqueId) }
            set(settings.ui.filters.type, button(player, "filter-type", "value" to typeName(player, state.type))) {
                val values = MarketTypeFilter.values
                val next = values[(values.indexOf(state.type) + 1) % values.size]
                update(player) { it.copy(type = next) }
                play(player, "filter-type"); openFilters(player)
            }
            set(settings.ui.filters.minimumLevel, button(player, "filter-min-level", "value" to displayNullable(player, state.minimumLevel))) {
                play(player, "filter-min-level")
                requestNumber(player, "minimum-level", state.minimumLevel) { value, current ->
                    current.copy(minimumLevel = value, maximumLevel = current.maximumLevel?.coerceAtLeast(value ?: 0))
                }
            }
            set(settings.ui.filters.maximumLevel, button(player, "filter-max-level", "value" to displayNullable(player, state.maximumLevel))) {
                play(player, "filter-max-level")
                requestNumber(player, "maximum-level", state.maximumLevel) { value, current ->
                    current.copy(maximumLevel = value, minimumLevel = value?.let { current.minimumLevel?.coerceAtMost(it) })
                }
            }
            set(settings.ui.filters.playerClass, button(player, "filter-class", "value" to className(player, state.playerClass))) {
                val values = listOf<String?>(null) + ItemModule.settings.requirements.classes.keys.sorted()
                val next = values[(values.indexOf(state.playerClass).coerceAtLeast(0) + 1) % values.size]
                update(player) { it.copy(playerClass = next) }
                play(player, "filter-class"); openFilters(player)
            }
            set(settings.ui.filters.skill, button(player, "filter-skill", "value" to skillName(player, state.skillId))) {
                val values = listOf<String?>(null) + ItemModule.settings.requirements.skills.keys.sorted()
                val next = values[(values.indexOf(state.skillId).coerceAtLeast(0) + 1) % values.size]
                update(player) {
                    if (next == null) it.copy(skillId = null, minimumSkill = null, maximumSkill = null)
                    else it.copy(skillId = next)
                }
                play(player, "filter-skill"); openFilters(player)
            }
            set(settings.ui.filters.minimumSkill, button(player, "filter-min-skill", "value" to displayNullable(player, state.minimumSkill))) {
                play(player, "filter-min-skill")
                requestNumber(player, "minimum-skill", state.minimumSkill) { value, current ->
                    current.copy(minimumSkill = value, maximumSkill = current.maximumSkill?.coerceAtLeast(value ?: 0))
                }
            }
            set(settings.ui.filters.maximumSkill, button(player, "filter-max-skill", "value" to displayNullable(player, state.maximumSkill))) {
                play(player, "filter-max-skill")
                requestNumber(player, "maximum-skill", state.maximumSkill) { value, current ->
                    current.copy(maximumSkill = value, minimumSkill = value?.let { current.minimumSkill?.coerceAtMost(it) })
                }
            }
            set(settings.ui.filters.reset, button(player, "filter-reset")) {
                val current = states[player.uniqueId] ?: MarketSearchState()
                play(player, "filter-reset"); states[player.uniqueId] = MarketSearchState(name = current.name, sort = current.sort)
                openFilters(player)
            }
            set(settings.ui.filters.back, button(player, "back")) { play(player, "back"); open(player) }
        }
        openMenus.add(player.uniqueId)
    }

    private fun openPurchaseConfirmation(player: Player, listingId: UUID, page: Int) {
        val listing = TradeMarketService.listing(listingId)
            ?: return message(player, TradeMarketModule.settings.messages.listingMissing).also { open(player, page) }
        val settings = TradeMarketModule.settings
        player.openMenu<Chest>(render(player, settings.ui.purchaseTitle)) {
            rows(settings.ui.rows)
            handLocked(true)
            onClick { event -> event.isCancelled = true }
            onClose { openMenus.remove(player.uniqueId) }
            set(settings.ui.confirmation.preview, listingIcon(player, listing, mine = false))
            set(settings.ui.confirmation.confirm, button(player, "confirm-purchase", "price" to CurrencyModule.format(player, listing.price))) {
                play(player, "confirm-purchase"); handlePurchase(player, listing.id)
            }
            set(settings.ui.confirmation.cancel, button(player, "back")) { play(player, "back"); open(player, page) }
        }
        openMenus.add(player.uniqueId)
    }

    private fun openCancelConfirmation(player: Player, listingId: UUID, page: Int) {
        val listing = TradeMarketService.listing(listingId)
            ?: return message(player, TradeMarketModule.settings.messages.listingMissing).also { openMine(player, page) }
        val settings = TradeMarketModule.settings
        player.openMenu<Chest>(render(player, settings.ui.cancelTitle)) {
            rows(settings.ui.rows)
            handLocked(true)
            onClick { event -> event.isCancelled = true }
            onClose { openMenus.remove(player.uniqueId) }
            set(settings.ui.confirmation.preview, listingIcon(player, listing, mine = true))
            set(settings.ui.confirmation.confirm, button(player, "confirm-cancel")) {
                when (TradeMarketService.cancel(player, listing.id)) {
                    is MarketCancelResult.Success -> message(player, settings.messages.cancelled)
                    MarketCancelResult.Missing -> message(player, settings.messages.listingMissing)
                    MarketCancelResult.NotOwner -> message(player, settings.messages.notOwner)
                    MarketCancelResult.StorageFailure -> message(player, settings.messages.storageFailure)
                    MarketCancelResult.Disabled -> message(player, settings.messages.disabled)
                }
                play(player, "confirm-cancel"); openMine(player)
            }
            set(settings.ui.confirmation.cancel, button(player, "back")) { play(player, "back"); openMine(player, page) }
        }
        openMenus.add(player.uniqueId)
    }

    private fun handlePurchase(player: Player, listingId: UUID) {
        val settings = TradeMarketModule.settings
        when (val result = TradeMarketService.buy(player, listingId)) {
            is MarketPurchaseResult.Success -> {
                message(player, settings.messages.purchaseSuccess, "price" to CurrencyModule.format(player, result.listing.price))
                Bukkit.getPlayer(result.listing.sellerId)?.let { seller ->
                    message(
                        seller,
                        settings.messages.itemSold,
                        "player" to player.name,
                        "price" to CurrencyModule.format(seller, result.listing.price),
                    )
                }
            }
            MarketPurchaseResult.Missing -> message(player, settings.messages.listingMissing)
            MarketPurchaseResult.OwnListing -> message(player, settings.messages.ownListing)
            MarketPurchaseResult.InsufficientFunds -> message(player, settings.messages.insufficientFunds)
            MarketPurchaseResult.SellerMaximum -> message(player, settings.messages.sellerMaximum)
            MarketPurchaseResult.SellerMissing -> message(player, settings.messages.sellerMissing)
            MarketPurchaseResult.StorageFailure -> message(player, settings.messages.storageFailure)
            MarketPurchaseResult.Disabled -> message(player, settings.messages.disabled)
            MarketPurchaseResult.BuyerMissing -> message(player, settings.messages.storageFailure)
        }
        open(player)
    }

    private fun requestName(player: Player) {
        val messages = TradeMarketModule.settings.messages
        TradeMarketInputController.request(
            player,
            render(player, messages.namePrompt, "clear-word" to LanguageModule.text(player, "common.input.clear-word")),
            reopen = { open(it) },
        ) { current, value ->
            val cleared = value.equals(LanguageModule.text(current, "common.input.clear-word"), ignoreCase = true)
            update(current) { it.copy(name = if (cleared) null else value.takeIf(String::isNotBlank)) }
            open(current)
        }
    }

    private fun requestNumber(
        player: Player,
        field: String,
        currentValue: Int?,
        apply: (Int?, MarketSearchState) -> MarketSearchState,
    ) {
        val messages = TradeMarketModule.settings.messages
        TradeMarketInputController.request(
            player,
            render(
                player,
                messages.numberPrompt,
                "field" to LanguageModule.text(player, "trademarket.fields.$field"),
                "value" to displayNullable(player, currentValue),
                "clear-word" to LanguageModule.text(player, "common.input.clear-word"),
            ),
            reopen = { openFilters(it) },
        ) { current, input ->
            val value = if (input.equals(LanguageModule.text(current, "common.input.clear-word"), ignoreCase = true)) {
                null
            } else {
                input.toIntOrNull()?.takeIf { it >= 0 } ?: error("invalid non-negative integer")
            }
            update(current) { state -> apply(value, state) }
            openFilters(current)
        }
    }

    private fun listingIcon(player: Player, listing: TradeListing, mine: Boolean): ItemStack {
        val preview = BukkitItemCodec.clientPreview(listing.item, player)
        val meta = preview.itemMeta ?: return preview
        val configured = if (mine) TradeMarketModule.settings.display.mineListingLore
            else TradeMarketModule.settings.display.listingLore
        val extra = configured.map { line ->
            render(
                player,
                line,
                "seller" to listing.sellerName,
                "price" to CurrencyModule.format(player, listing.price),
                "created-at" to formatTime(listing.createdAt),
                "listing-id" to listing.id,
            )
        }
        // Keep the equipment's component fonts, shadow settings and shader color intact.
        val legacy = LegacyComponentSerializer.legacySection()
        meta.lore(meta.lore().orEmpty() + extra.map {
            legacy.deserialize(color(it)).decoration(TextDecoration.ITALIC, false)
        })
        preview.itemMeta = meta
        return preview
    }

    private fun button(player: Player, id: String, vararg replacements: Pair<String, Any?>): ItemStack {
        val settings = TradeMarketModule.settings.ui.buttons.getValue(id)
        val material = requireNotNull(Material.matchMaterial(settings.material))
        return ItemStack(material).also { item ->
            val meta = item.itemMeta ?: return@also
            meta.setDisplayName(color(render(player, settings.name, *replacements)))
            meta.lore = settings.lore.map { color(render(player, it, *replacements)) }
            meta.setModelData(settings.customModelData)
            item.itemMeta = meta
        }
    }

    private fun typeName(player: Player, type: MarketTypeFilter): String = when {
        type.id == "ANY" -> LanguageModule.text(player, "trademarket.types.any")
        type.equipmentType != null -> LanguageModule.text(player, "item.equipment-types.${type.equipmentType.id}")
        else -> LanguageModule.text(player, "item.categories.${type.category!!.id}")
    }

    private fun className(player: Player, id: String?): String {
        if (id == null) return LanguageModule.text(player, "common.none")
        return ItemModule.settings.requirements.classes[id]?.displayName
            ?.let { LanguageModule.resolve(player, it) } ?: id
    }

    private fun skillName(player: Player, id: String?): String {
        if (id == null) return LanguageModule.text(player, "common.none")
        return ItemModule.settings.requirements.skills[id]?.displayName
            ?.let { LanguageModule.resolve(player, it) } ?: id
    }

    private fun sortName(player: Player, sort: MarketSort): String {
        return LanguageModule.text(player, "trademarket.sort.${sort.name.lowercase()}")
    }

    private fun filterSummary(player: Player, state: MarketSearchState): String {
        return LanguageModule.text(
            player,
            "trademarket.ui.filter-summary",
            "type" to typeName(player, state.type),
            "level-min" to displayNullable(player, state.minimumLevel),
            "level-max" to displayNullable(player, state.maximumLevel),
            "class" to className(player, state.playerClass),
            "skill" to skillName(player, state.skillId),
            "skill-min" to displayNullable(player, state.minimumSkill),
            "skill-max" to displayNullable(player, state.maximumSkill),
        )
    }

    private fun formatTime(timestamp: Long): String {
        val formatter = DateTimeFormatter.ofPattern(TradeMarketModule.settings.display.dateTimePattern)
        return formatter.format(Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()))
    }

    private fun displayNullable(player: Player, value: Any?): String {
        return value?.toString() ?: LanguageModule.text(player, "common.none")
    }

    private fun update(player: Player, transform: (MarketSearchState) -> MarketSearchState) {
        states.compute(player.uniqueId) { _, value -> transform(value ?: MarketSearchState()) }
    }

    fun closeAll() {
        openMenus.toList().forEach { id -> Bukkit.getPlayer(id)?.closeInventory() }
        openMenus.clear()
    }

    fun forget(playerId: UUID) {
        states.remove(playerId)
        openMenus.remove(playerId)
    }

    fun message(player: Player, configured: String, vararg replacements: Pair<String, Any?>) {
        player.sendMessage(color(render(player, configured, *replacements)))
    }

    private fun render(player: Player, configured: String, vararg replacements: Pair<String, Any?>): String {
        return replacements.fold(LanguageModule.resolve(player, configured)) { result, (key, value) ->
            result.replace("{$key}", value?.toString().orEmpty())
        }
    }
}
