package com.erdavia.module.vault

import com.erdavia.module.currency.CurrencyModule
import com.erdavia.module.language.LanguageModule
import com.erdavia.module.player.PlayerModule
import com.erdavia.util.CommandUtil.color
import com.erdavia.util.CommandUtil.localized
import com.erdavia.util.ItemStackSerialization
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import taboolib.common.platform.function.submit
import taboolib.module.ui.openMenu
import taboolib.module.ui.type.Chest
import java.util.UUID

/** Cancel vanilla mutations; apply each supported transfer and its persistence as one operation. */
object VaultMenu {
    private data class Session(val profileId: String, val kind: VaultKind, val page: Int, var inventory: Inventory? = null)
    private val sessions = mutableMapOf<UUID, Session>()

    fun closeAll() {
        val players = sessions.keys.mapNotNull(Bukkit::getPlayer)
        sessions.clear()
        players.forEach(Player::closeInventory)
    }

    fun forget(player: Player) { sessions.remove(player.uniqueId) }

    internal fun owns(playerId: UUID, inventory: Inventory): Boolean =
        sessions[playerId]?.inventory === inventory

    internal fun open(player: Player, kind: VaultKind, requestedPage: Int) {
        val data = PlayerModule.get(player)
        val page = requestedPage.coerceIn(0, data.vault(kind).pages.lastIndex)
        val session = Session(data.activeProfileId, kind, page)
        sessions[player.uniqueId] = session
        val menu = VaultModule.settings.ui
        val args = replacements(player, session)
        val title = args.fold(LanguageModule.resolve(player, menu.title)) { value, (key, replacement) ->
            value.replace("{$key}", replacement.toString())
        }
        player.openMenu<Chest>(color(title)) {
            rows(menu.rows)
            handLocked(true)
            onInventoryCreate { inventory -> session.inventory = inventory; render(player, session) }
            onClick { event ->
                event.isCancelled = true
                val click = event.clickEventOrNull() ?: return@onClick
                if (!valid(player, session)) return@onClick
                val button = menu.buttons.firstOrNull { it.slot == click.rawSlot }
                if (button != null) {
                    play(player, when (button.action) {
                        "next" -> nextSoundKey(player, session)
                        "previous" -> "previous"
                        "jump" -> "jump"
                        "switch" -> "switch"
                        else -> null
                    })
                    navigate(player, session) {
                        when (button.action) {
                            "previous" -> open(player, kind, page - 1)
                            "next" -> goTo(player, session, page + 1)
                            "jump" -> goTo(player, session, checkNotNull(button.targetPage) - 1)
                            "switch" -> VaultModule.switch(
                                player,
                                if (kind == VaultKind.SHARED) VaultKind.PRIVATE else VaultKind.SHARED,
                            )
                        }
                    }
                } else if (click.rawSlot in menu.contentSlots || click.clickedInventory == player.inventory) {
                    transfer(player, session, click)
                }
            }
            onClose {
                if (sessions[player.uniqueId] === session) sessions.remove(player.uniqueId)
            }
        }
    }

    private fun valid(player: Player, session: Session): Boolean =
        sessions[player.uniqueId] === session && player.openInventory.topInventory == session.inventory &&
            PlayerModule[player.uniqueId]?.activeProfileId == session.profileId &&
            !PlayerModule.requiresProfileSelection(player) && VaultModule.active

    private fun navigate(player: Player, session: Session, action: () -> Unit) {
        submit(delay = 1) { if (player.isOnline && valid(player, session)) action() }
    }

    private fun goTo(player: Player, session: Session, page: Int) {
        val count = PlayerModule.get(player).vault(session.kind).pages.size
        val maximum = VaultModule.settings.pages(session.kind).maximum
        when {
            page !in 0 until maximum -> player.localized("vault.maximum")
            page < count -> open(player, session.kind, page)
            page == count -> purchase(player, session)
            else -> player.localized("vault.locked-page")
        }
    }

    private fun purchase(player: Player, previous: Session) {
        val data = PlayerModule.get(player)
        val page = data.vault(previous.kind).pages.size + 1
        if (page > VaultModule.settings.pages(previous.kind).maximum) {
            player.localized("vault.maximum")
            return
        }
        val menu = VaultModule.settings.confirmation
        val session = previous.copy(inventory = null)
        sessions[player.uniqueId] = session
        val args = replacements(player, previous)
        player.openMenu<Chest>(color(LanguageModule.resolve(player, menu.title))) {
            rows(menu.rows)
            handLocked(true)
            onInventoryCreate { session.inventory = it }
            onClick { event ->
                event.isCancelled = true
                if (!valid(player, session)) return@onClick
                val button = menu.buttons.firstOrNull { it.slot == event.rawSlot } ?: return@onClick
                play(player, if (button.action == "confirm") "purchase-confirm" else "purchase-cancel")
                navigate(player, session) {
                    if (button.action == "confirm" && VaultModule.unlock(player, previous.kind, page)) {
                        player.localized("vault.unlocked", "page" to page)
                    }
                    open(player, previous.kind, previous.page)
                }
            }
            menu.buttons.forEach { set(it.slot, it.icon.item(player, *args)) }
            onClose { if (sessions[player.uniqueId] === session) sessions.remove(player.uniqueId) }
        }
    }

    private fun replacements(player: Player, session: Session): Array<Pair<String, Any?>> {
        val vault = PlayerModule.get(player).vault(session.kind)
        val next = vault.pages.size + 1
        val price = VaultModule.settings.pages(session.kind).costs[next]
        return arrayOf(
            "page" to session.page + 1, "pages" to vault.pages.size,
            "next" to next, "maximum" to VaultModule.settings.pages(session.kind).maximum,
            "price" to (price?.let { CurrencyModule.format(player, it) } ?: LanguageModule.text(player, "vault.maximum")),
            "kind" to LanguageModule.text(player, "vault.kind.${session.kind.name.lowercase()}"),
        )
    }

    private fun render(player: Player, session: Session) {
        val inventory = session.inventory ?: return
        val menu = VaultModule.settings.ui
        val page = PlayerModule.get(player).vault(session.kind).pages[session.page]
        inventory.clear()
        menu.contentSlots.forEachIndexed { index, slot -> inventory.setItem(slot, ItemStackSerialization.decode(page[index])) }
        val args = replacements(player, session)
        menu.buttons.forEach { button ->
            val icon = if (button.action == "next") nextIcon(player, session) else button.icon
            inventory.setItem(button.slot, icon.item(player, *args, "target" to button.targetPage))
        }
    }

    private fun nextIcon(player: Player, session: Session) = with(PlayerModule.get(player).vault(session.kind)) {
        when {
            session.page + 1 < pages.size -> VaultModule.settings.ui.buttons.single { it.action == "next" }.icon
            pages.size < VaultModule.settings.pages(session.kind).maximum -> VaultModule.settings.unlockNextIcon
            else -> VaultModule.settings.maximumNextIcon
        }
    }

    private fun nextSoundKey(player: Player, session: Session): String = with(PlayerModule.get(player).vault(session.kind)) {
        when {
            session.page + 1 < pages.size -> "next-page"
            pages.size < VaultModule.settings.pages(session.kind).maximum -> "unlock-page"
            else -> "maximum-page"
        }
    }

    private fun play(player: Player, key: String?) {
        key?.let { VaultModule.settings.sounds.getValue(it).play(player) }
    }

    private fun transfer(player: Player, session: Session, click: InventoryClickEvent) {
        val menu = VaultModule.settings.ui
        val topIndex = menu.contentSlots.indexOf(click.rawSlot)
        val bottom = click.clickedInventory == player.inventory && click.slot in 0..35
        if (topIndex < 0 && !bottom) return
        val data = PlayerModule.get(player)
        val oldVault = data.vault(session.kind)
        val page = oldVault.pages[session.page].map(ItemStackSerialization::decode).toMutableList()
        fun source(): ItemStack? = if (topIndex >= 0) page[topIndex] else player.inventory.getItem(click.slot)?.clone()
        fun put(item: ItemStack?) {
            val clean = item?.takeUnless { it.type.isAir || it.amount <= 0 }
            if (topIndex >= 0) page[topIndex] = clean else player.inventory.setItem(click.slot, clean)
        }
        val changed = VaultModule.transaction(player) {
            val item = source()?.takeUnless { it.type.isAir }?.clone()
            when (click.click) {
                ClickType.SHIFT_LEFT, ClickType.SHIFT_RIGHT -> {
                    if (item == null) return@transaction false
                    val target = if (topIndex >= 0) player.inventory.storageContents.map { it?.clone() }.toMutableList() else page
                    var remaining = item.amount
                    for (index in target.indices) {
                        val existing = target[index] ?: continue
                        if (!existing.isSimilar(item)) continue
                        val moved = minOf(remaining, (existing.maxStackSize - existing.amount).coerceAtLeast(0))
                        existing.amount += moved
                        remaining -= moved
                    }
                    for (index in target.indices) {
                        if (remaining == 0) break
                        if (target[index]?.type?.isAir == false) continue
                        val moved = minOf(remaining, item.maxStackSize)
                        target[index] = item.clone().also { it.amount = moved }
                        remaining -= moved
                    }
                    if (remaining == item.amount) return@transaction false
                    if (topIndex >= 0) player.inventory.storageContents = target.toTypedArray()
                    put(if (remaining == 0) null else item.also { it.amount = remaining })
                }
                ClickType.LEFT, ClickType.RIGHT -> {
                    val cursor = player.itemOnCursor.takeUnless { it.type.isAir }?.clone()
                    when {
                        cursor == null && item == null -> return@transaction false
                        cursor == null -> {
                            val moved = if (click.isRightClick) (item!!.amount + 1) / 2 else item!!.amount
                            player.setItemOnCursor(item.clone().also { it.amount = moved })
                            put(if (moved == item.amount) null else item.also { it.amount -= moved })
                        }
                        item == null || item.isSimilar(cursor) -> {
                            val available = (cursor.maxStackSize - (item?.amount ?: 0)).coerceAtLeast(0)
                            val moved = minOf(if (click.isRightClick) 1 else cursor.amount, available)
                            if (moved == 0) return@transaction false
                            put(cursor.clone().also { it.amount = (item?.amount ?: 0) + moved })
                            player.setItemOnCursor(if (moved == cursor.amount) null else cursor.also { it.amount -= moved })
                        }
                        else -> { put(cursor); player.setItemOnCursor(item) }
                    }
                }
                ClickType.NUMBER_KEY -> {
                    if (click.hotbarButton !in 0..8) return@transaction false
                    if (topIndex < 0 && click.slot == click.hotbarButton) return@transaction false
                    val hotbar = player.inventory.getItem(click.hotbarButton)?.clone()
                    put(hotbar)
                    player.inventory.setItem(click.hotbarButton, item)
                }
                else -> return@transaction false
            }
            data.setVault(session.kind, oldVault.withPage(session.page, page.map(ItemStackSerialization::encode)))
            true
        }
        render(player, session)
        // The packet projector supplies display lore; do not write projected names/lore into storage.
        if (changed) player.updateInventory()
    }
}
