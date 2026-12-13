package com.erdavia

import com.erdavia.core.module.ModuleManager
import com.erdavia.module.language.LanguageModule
import taboolib.common.platform.Plugin
import taboolib.common.platform.function.info

object Erdavia : Plugin() {

    override fun onEnable() {
        ModuleManager.enableAll()
        val version = Erdavia::class.java.`package`.implementationVersion
            ?: LanguageModule.defaultText("core.development-version")
        info(LanguageModule.defaultText("core.enabled", "version" to version))
    }

    override fun onDisable() {
        ModuleManager.disableAll()
    }
}
