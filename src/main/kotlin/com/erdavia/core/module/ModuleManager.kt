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
import com.erdavia.module.motd.MotdModule
import com.erdavia.module.player.PlayerModule
import com.erdavia.module.tab.TabModule
import com.erdavia.module.trademarket.TradeMarketModule
import com.erdavia.module.vault.VaultModule
import taboolib.common.platform.function.info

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
        MotdModule,
    )

    fun enableAll() {
        modules.forEach { module ->
            module.enable()
            info(LanguageModule.defaultText("core.module-enabled", "module" to module.id))
        }
    }

    fun reloadAll() {
        modules.forEach(ErdaviaModule::reload)
    }

    fun disableAll() {
        modules.asReversed().forEach(ErdaviaModule::disable)
    }
}
