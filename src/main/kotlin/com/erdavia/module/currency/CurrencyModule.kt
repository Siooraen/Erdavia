package com.erdavia.module.currency

import com.erdavia.core.module.ErdaviaModule
import com.erdavia.module.player.Player
import com.erdavia.module.player.PlayerModule
import com.erdavia.module.language.LanguageModule
import org.bukkit.command.CommandSender
import taboolib.module.configuration.Config
import taboolib.module.configuration.Configuration
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

object CurrencyModule : ErdaviaModule {

    const val ADMIN_PERMISSION = "erdavia.currency.admin"
    override val id: String = "currency"

    @Config("currency.yml")
    lateinit var config: Configuration
        private set

    private val active = AtomicBoolean(false)
    private val settingsReference = AtomicReference<CurrencySettings>()
    private val transactionLock = Any()

    val settings: CurrencySettings
        get() = checkNotNull(settingsReference.get()) { "Currency module is not initialized." }

    val isActive: Boolean
        get() = active.get() && settingsReference.get()?.enabled == true

    override fun enable() {
        settingsReference.set(CurrencySettings.from(config))
        active.set(true)
    }

    override fun reload() {
        config.reload()
        settingsReference.set(CurrencySettings.from(config))
    }

    override fun disable() {
        active.set(false)
    }

    fun balance(uniqueId: UUID): Long? = PlayerModule.load(uniqueId)?.currency

    fun setBalance(player: Player, amount: Long) {
        require(amount in 0..settings.maximumBalance) { "Currency balance is outside the configured range." }
        changeBalance(player) {
            player.setCurrency(amount)
            true
        }
    }

    fun deposit(player: Player, amount: Long): Boolean {
        require(amount >= 0L) { "Currency amount must be non-negative." }
        return changeBalance(player) { player.depositCurrency(amount, settings.maximumBalance) }
    }

    fun withdraw(player: Player, amount: Long): Boolean {
        require(amount >= 0L) { "Currency amount must be non-negative." }
        return changeBalance(player) { player.withdrawCurrency(amount) }
    }

    private inline fun changeBalance(player: Player, change: () -> Boolean): Boolean = synchronized(transactionLock) {
        val original = player.currency
        if (!change()) return@synchronized false
        try {
            PlayerModule.save(player)
            true
        } catch (error: Exception) {
            player.setCurrency(original)
            throw error
        }
    }

    fun format(viewer: CommandSender?, amount: Long): String {
        val name = LanguageModule.resolve(viewer, settings.displayName)
        val symbol = LanguageModule.resolve(viewer, settings.symbol)
        return "$symbol$amount $name"
    }

    /** Serialized two-account transfer with in-memory and disk rollback on failure. */
    fun transfer(fromId: UUID, toId: UUID, amount: Long): CurrencyTransferResult = synchronized(transactionLock) {
        require(amount > 0L) { "Currency transfer amount must be positive." }
        if (!isActive) return@synchronized CurrencyTransferResult.Disabled
        if (fromId == toId) return@synchronized CurrencyTransferResult.SameAccount
        val from = PlayerModule.load(fromId) ?: return@synchronized CurrencyTransferResult.SourceMissing
        val to = PlayerModule.load(toId) ?: return@synchronized CurrencyTransferResult.TargetMissing
        if (from.currency < amount) return@synchronized CurrencyTransferResult.InsufficientFunds
        if (amount > settings.maximumBalance - to.currency) return@synchronized CurrencyTransferResult.TargetMaximum
        val oldFrom = from.currency
        val oldTo = to.currency
        return@synchronized runCatching {
            check(from.withdrawCurrency(amount))
            check(to.depositCurrency(amount, settings.maximumBalance))
            PlayerModule.save(from)
            PlayerModule.save(to)
            CurrencyTransferResult.Success(from.currency, to.currency)
        }.getOrElse { error ->
            from.setCurrency(oldFrom)
            to.setCurrency(oldTo)
            runCatching { PlayerModule.save(from) }.onFailure(error::addSuppressed)
            runCatching { PlayerModule.save(to) }.onFailure(error::addSuppressed)
            throw error
        }
    }
}

sealed interface CurrencyTransferResult {
    data class Success(val sourceBalance: Long, val targetBalance: Long) : CurrencyTransferResult
    data object Disabled : CurrencyTransferResult
    data object SameAccount : CurrencyTransferResult
    data object SourceMissing : CurrencyTransferResult
    data object TargetMissing : CurrencyTransferResult
    data object InsufficientFunds : CurrencyTransferResult
    data object TargetMaximum : CurrencyTransferResult
}
