package com.erdavia.module.trademarket

import com.erdavia.core.module.ErdaviaModule
import com.erdavia.module.item.ItemModule
import com.erdavia.module.currency.CurrencyModule
import taboolib.common.platform.function.getDataFolder
import taboolib.module.configuration.Config
import taboolib.module.configuration.Configuration
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

object TradeMarketModule : ErdaviaModule {

    override val id: String = "trademarket"

    @Config("trademarket.yml")
    lateinit var config: Configuration
        private set

    private val active = AtomicBoolean(false)
    private val settingsReference = AtomicReference<TradeMarketSettings>()

    val settings: TradeMarketSettings
        get() = checkNotNull(settingsReference.get()) { "Trade market module is not initialized." }

    val isActive: Boolean
        get() = active.get() && settingsReference.get()?.enabled == true && ItemModule.isActive && CurrencyModule.isActive

    override fun enable() {
        settingsReference.set(TradeMarketSettings.from(config))
        TradeMarketService.initialize(TradeMarketStorage(File(getDataFolder(), "trademarket-data.yml")))
        active.set(true)
    }

    override fun reload() {
        TradeMarketMenus.closeAll()
        TradeMarketInputController.cancelAll()
        config.reload()
        settingsReference.set(TradeMarketSettings.from(config))
    }

    override fun disable() {
        TradeMarketMenus.closeAll()
        TradeMarketInputController.cancelAll()
        runCatching { TradeMarketService.save() }
        active.set(false)
        TradeMarketService.clear()
    }
}
