package com.erdavia.core.module

import com.erdavia.module.basic.BasicModule
import com.erdavia.module.badge.BadgeModule
import com.erdavia.module.chat.ChatModule
import com.erdavia.module.craft.CraftModule
import com.erdavia.module.currency.CurrencyModule
import com.erdavia.module.friend.FriendModule
import com.erdavia.module.guild.GuildModule
import com.erdavia.module.item.ItemModule
import com.erdavia.module.language.LanguageModule
import com.erdavia.module.level.LevelModule
import com.erdavia.module.map.MapModule
import com.erdavia.module.motd.MotdModule
import com.erdavia.module.player.PlayerModule
import com.erdavia.module.tab.TabModule
import com.erdavia.module.trademarket.TradeMarketModule
import com.erdavia.module.vault.VaultModule
import taboolib.common.platform.function.info
import taboolib.common.platform.function.warning

object ModuleManager {

    private val modules: List<ErdaviaModule> = listOf(
        LanguageModule,
        BasicModule,
        LevelModule,
        CurrencyModule,
        PlayerModule,
        VaultModule,
        ItemModule,
        CraftModule,
        TradeMarketModule,
        GuildModule,
        BadgeModule,
        ChatModule,
        FriendModule,
        TabModule,
        MapModule,
        MotdModule,
    )

    private val enabled = mutableListOf<ErdaviaModule>()

    fun enableAll() {
        check(enabled.isEmpty()) { "Erdavia is already enabled." }
        for (module in modules) {
            try {
                module.enable()
                enabled += module
                info(LanguageModule.defaultText("core.module-enabled", "module" to module.id))
            } catch (failure: Throwable) {
                disableAll()
                throw IllegalStateException("Failed to enable module '${module.id}': ${failure.message}", failure)
            }
        }
    }

    /** Stop at the first failed dependency and report it to the caller. */
    fun reloadAll(): String? {
        for (module in enabled) {
            try {
                module.reload()
            } catch (ex: Exception) {
                warning("Failed to reload module '${module.id}': ${ex.stackTraceToString()}")
                return module.id
            }
        }
        return null
    }

    fun disableAll() {
        while (enabled.isNotEmpty()) {
            val module = enabled.removeLast()
            try {
                module.disable()
            } catch (failure: Throwable) {
                warning("Failed to disable module '${module.id}': ${failure.stackTraceToString()}")
            }
        }
    }
}
