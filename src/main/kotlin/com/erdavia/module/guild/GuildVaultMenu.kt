package com.erdavia.module.guild

import com.erdavia.module.language.LanguageModule
import com.erdavia.module.player.InventoryTransaction
import com.erdavia.module.player.PlayerModule
import com.erdavia.module.vault.VaultSnapshot
import com.erdavia.util.CommandUtil.localized
import com.erdavia.util.ItemStackSerialization
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import taboolib.common.platform.function.warning
import taboolib.module.ui.openMenu
import taboolib.module.ui.type.Chest
import java.util.UUID

/** All transfers run on the main thread. The displayed inventory is a projection of the shared vault. */
object GuildVaultMenu {
    private class Session(val guildId: UUID, val officer: Boolean, val token: UUID) {
        val kind = if (officer) GuildVaultKind.OFFICER else GuildVaultKind.PUBLIC
        lateinit var inventory: Inventory
        lateinit var displayed: VaultSnapshot
        fun vault(guild: GuildSnapshot) = if (officer) guild.officerVault else guild.publicVault
    }

    private val sessions = mutableMapOf<UUID, Session>()

    fun open(player: Player, officer: Boolean) {
        if (!GuildModule.active) return player.localized("guild.disabled")
        if (!PlayerModule.hasAttachedProfile(player)) return player.localized("player.profile.selection-required")
        val guild = GuildModule.guild(player) ?: return player.localized("guild.not-member")
        if (officer && !GuildModule.can(player.uniqueId, GuildPermission.VAULT_OFFICER)) {
            return player.localized("guild.no-permission")
        }
        val ui = GuildModule.settings.ui.vault
        val session = Session(guild.id, officer, GuildMenu.track(player))
        sessions[player.uniqueId] = session
        player.openMenu<Chest>(GuildMenu.title(player, ui.title, guild)) {
            rows(ui.rows)
            handLocked(true)
            onInventoryCreate {
                session.inventory = it
                render(player, session, guild)
            }
            onClick { event ->
                event.isCancelled = true
                val click = event.clickEventOrNull() ?: return@onClick
                if (sessions[player.uniqueId] !== session || click.view.topInventory != session.inventory) return@onClick
                val current = authorized(player, session) ?: return@onClick
                val button = ui.buttons.entries.firstOrNull { it.value.enabled && it.value.slot == click.rawSlot }
                if (button != null) {
                    GuildMenu.playButton(player, button.key)
                    when (button.key) {
                        "switch" -> open(player, !officer)
                        "logs" -> GuildLogMenu.open(player)
                        "back" -> GuildMenu.open(player)
                    }
                } else if (click.click == ClickType.LEFT && player.itemOnCursor.type.isAir) {
                    transfer(player, session, current, click)
                }
            }
            onClose {
                sessions.remove(player.uniqueId, session)
                GuildMenu.release(player, session.token)
            }
        }
    }

    private fun authorized(player: Player, session: Session): GuildSnapshot? {
        val guild = GuildModule.guild(player)
        if (GuildModule.active && guild?.id == session.guildId && PlayerModule.hasAttachedProfile(player) &&
            (!session.officer || GuildModule.can(player.uniqueId, GuildPermission.VAULT_OFFICER))) return guild
        GuildMenu.close(player.uniqueId)
        return null
    }

    /** Refresh every viewer of the changed storage, including newly unlocked rows after leveling up. */
    internal fun refresh(guildId: UUID) {
        sessions.toMap().forEach { (playerId, session) ->
            if (session.guildId != guildId) return@forEach
            val player = Bukkit.getPlayer(playerId) ?: return@forEach
            val guild = authorized(player, session) ?: return@forEach
            if (session.displayed != session.vault(guild)) render(player, session, guild)
        }
    }

    private fun render(player: Player, session: Session, guild: GuildSnapshot) {
        val ui = GuildModule.settings.ui
        val vault = session.vault(guild)
        val values = vault.pages.single()
        val currentVault = LanguageModule.text(player, "guild.vaults.${session.kind.name.lowercase()}")
        val locked = GuildMenu.icon(ui.lockedRowIcon, player, guild)
        ui.vault.contentSlots.forEachIndexed { index, slot ->
            val item = if (index < vault.slotCount) ItemStackSerialization.decode(values[index]) else locked
            session.inventory.setItem(slot, item)
        }
        ui.vault.buttons.values.filter { it.enabled }.forEach { button ->
            session.inventory.setItem(button.slot, GuildMenu.icon(button.icon, player, guild, "vault" to currentVault))
        }
        session.displayed = vault
    }

    private fun transfer(player: Player, session: Session, guild: GuildSnapshot, event: InventoryClickEvent) {
        val vault = session.vault(guild)
        if (session.displayed != vault) {
            render(player, session, guild)
            return
        }
        val index = GuildModule.settings.ui.vault.contentSlots.indexOf(event.rawSlot)
        val deposit = event.clickedInventory == player.inventory && event.slot in 0..35
        if (!deposit && index !in 0 until vault.slotCount) return
        val action = if (deposit) "deposit" else "withdraw"
        val source = if (deposit) player.inventory.getItem(event.slot)?.clone()
            else ItemStackSerialization.decode(vault.pages.single()[index])
        if (source == null || source.type.isAir) return
        val values = vault.pages.single().toMutableList()
        val target = if (deposit) insert(values, source) else index.also { values[it] = "" }
        val sounds = GuildModule.settings.ui.sounds
        if (target < 0 || (!deposit && !canFit(player, source))) {
            sounds["$action-failure"]?.play(player)
            player.localized("guild.vault-no-space")
            return
        }

        val updated = vault.withPage(0, values)
        val operation = if (deposit) GuildLogType.DEPOSIT else GuildLogType.WITHDRAW
        val encoded = ItemStackSerialization.encode(source)
        try {
            InventoryTransaction.commit(player, change = {
                if (deposit) player.inventory.setItem(event.slot, null)
                else check(player.inventory.addItem(source.clone()).isEmpty()) { "Incomplete inventory transfer." }
            }) {
                GuildModule.commit(guild.id) { candidate ->
                    check(session.vault(candidate) == vault) { "Guild vault changed during transfer." }
                    if (session.officer) candidate.officerVault = updated else candidate.publicVault = updated
                    GuildModule.record(candidate, player, operation, session.kind, target, encoded, source.amount)
                }
            }
        } catch (ex: Exception) {
            warning(LanguageModule.defaultText("logs.guild-save-failed", "guild" to guild.id, "error" to ex.message))
            sounds["$action-failure"]?.play(player)
            player.localized("guild.storage-failure")
            return
        }
        sounds["$action-success"]?.play(player)
    }

    /** Work on a private page copy. Only touched stacks are serialized and the first changed slot is logged. */
    private fun insert(values: MutableList<String>, source: ItemStack): Int {
        var remaining = source.amount
        var first = -1
        val empty = mutableListOf<Int>()
        for ((index, encoded) in values.withIndex()) {
            val target = ItemStackSerialization.decode(encoded)
            if (target == null || target.type.isAir) {
                empty += index
                continue
            }
            if (!target.isSimilar(source)) continue
            val moved = minOf(remaining, target.maxStackSize - target.amount)
            if (moved <= 0) continue
            if (first == -1) first = index
            target.amount += moved
            values[index] = ItemStackSerialization.encode(target)
            remaining -= moved
            if (remaining == 0) return first
        }
        for (index in empty) {
            val moved = minOf(source.maxStackSize, remaining)
            if (first == -1) first = index
            values[index] = ItemStackSerialization.encode(source.clone().also { it.amount = moved })
            remaining -= moved
            if (remaining == 0) return first
        }
        return -1
    }

    private fun canFit(player: Player, source: ItemStack): Boolean {
        var remaining = source.amount
        for (target in player.inventory.storageContents) {
            if (target == null || target.type.isAir) remaining -= source.maxStackSize
            else if (target.isSimilar(source)) remaining -= (target.maxStackSize - target.amount).coerceAtLeast(0)
            if (remaining <= 0) return true
        }
        return false
    }
}
