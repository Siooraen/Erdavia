package com.erdavia.module.vault

import com.erdavia.core.module.ErdaviaModule
import com.erdavia.module.currency.CurrencyModule
import com.erdavia.module.language.LanguageModule
import com.erdavia.module.player.PlayerInventorySnapshot
import com.erdavia.module.player.PlayerModule
import com.erdavia.util.CommandUtil.localized
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import taboolib.common.platform.function.getDataFolder
import taboolib.common.platform.function.warning
import taboolib.module.configuration.Config
import taboolib.module.configuration.Configuration
import java.io.File

object VaultModule : ErdaviaModule {
    override val id = "vault"
    @Config("vault.yml") lateinit var config: Configuration
        private set
    lateinit var settings: VaultSettings
        private set
    lateinit var blocks: VaultStorage
        private set
    var active = false
        private set

    override fun enable() {
        val candidate = VaultSettings.read(config)
        validateCapacity(candidate)
        blocks = VaultStorage(File(getDataFolder(), "vault/blocks.yml")).apply { load() }
        settings = candidate
        active = true
    }

    override fun reload() {
        config.reload()
        val candidate = VaultSettings.read(config)
        validateCapacity(candidate)
        VaultMenu.closeAll()
        settings = candidate
    }

    override fun disable() {
        active = false
        VaultMenu.closeAll()
    }

    private fun validateCapacity(candidate: VaultSettings) {
        fun checkVault(vault: VaultSnapshot, kind: VaultKind, owner: String) {
            require(vault.slotCount <= candidate.ui.contentSlots.size &&
                vault.pages.size <= candidate.pages(kind).maximum) {
                "Vault configuration would hide existing capacity for $owner ($kind). Previous settings retained."
            }
        }
        (PlayerModule.accountIds() + PlayerModule.online().map { it.uniqueId }).distinct().forEach { id ->
            val snapshot = PlayerModule.loadStrict(id)?.snapshot() ?: return@forEach
            checkVault(snapshot.sharedVault, VaultKind.SHARED, id.toString())
            (snapshot.profiles + snapshot.trash.map { it.profile }).forEach {
                checkVault(it.vault, VaultKind.PRIVATE, "$id/${it.id}")
            }
        }
    }

    /** Opens a vault from a world entry block after leaving any previous container. */
    internal fun openFromEntry(player: Player, kind: VaultKind) {
        open(player, kind, closeCurrentInventory = true)
    }

    /** Replaces the current vault menu without showing the client an intermediate closed screen. */
    internal fun switch(player: Player, kind: VaultKind) {
        open(player, kind, closeCurrentInventory = false)
    }

    private fun open(player: Player, kind: VaultKind, closeCurrentInventory: Boolean) {
        if (!active || !settings.enabled) return
        if (PlayerModule.requiresProfileSelection(player) || PlayerModule.getOrNull(player) == null) {
            player.localized("player.profile.selection-required")
            return
        }
        if (closeCurrentInventory) player.closeInventory()
        val data = PlayerModule.get(player)
        if (data.vault(kind).slotCount != settings.ui.contentSlots.size) {
            if (!transaction(player) { data.setVault(kind, data.vault(kind).resized(settings.ui.contentSlots.size)); true }) return
        }
        VaultMenu.open(player, kind, 0)
    }

    internal fun unlock(player: Player, kind: VaultKind, expectedPage: Int): Boolean {
        val data = PlayerModule.get(player)
        val vault = data.vault(kind)
        if (vault.pages.size + 1 != expectedPage || expectedPage > settings.pages(kind).maximum) return false
        if (!CurrencyModule.isActive) { player.localized("vault.currency-disabled"); return false }
        val cost = settings.pages(kind).costs.getValue(expectedPage)
        if (data.currency < cost) { player.localized("vault.insufficient-funds"); return false }
        return transaction(player) {
            check(data.withdrawCurrency(cost))
            data.setVault(kind, vault.unlock())
            true
        }
    }

    /** One account file commits inventory, cursor, currency and vault together. */
    internal fun transaction(player: Player, change: () -> Boolean): Boolean {
        check(Bukkit.isPrimaryThread())
        val data = PlayerModule.get(player)
        synchronized(data) {
            data.setHealth(player.health)
            data.setInventorySnapshot(PlayerInventorySnapshot.capture(player))
            val before = data.snapshot()
            try {
                if (!change()) return false
                data.setInventorySnapshot(PlayerInventorySnapshot.capture(player))
                PlayerModule.save(data)
                return true
            } catch (error: Exception) {
                data.restore(before)
                before.profiles.first { it.id == before.activeProfileId }.inventory.apply(player)
                player.localized("vault.storage-failure")
                warning(LanguageModule.defaultText("logs.player-save-failed", "player" to data.uniqueId, "error" to error.message))
                return false
            }
        }
    }
}
