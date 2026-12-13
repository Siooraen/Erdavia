package com.erdavia.module.basic

import com.erdavia.core.module.ErdaviaModule
import taboolib.module.configuration.Config
import taboolib.module.configuration.Configuration
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

object BasicModule : ErdaviaModule {

    const val BYPASS_PERMISSION = "erdavia.basic.bypass"

    override val id: String = "basic"

    @Config("basic.yml")
    lateinit var config: Configuration
        private set

    private val active = AtomicBoolean(false)
    private val settingsReference = AtomicReference<BasicSettings>()

    val isActive: Boolean
        get() = active.get() && settingsReference.get()?.enabled == true

    val settings: BasicSettings
        get() = checkNotNull(settingsReference.get()) { "Basic module is not initialized." }

    override fun enable() {
        settingsReference.set(BasicSettings.from(config))
        active.set(true)
    }

    override fun reload() {
        config.reload()
        settingsReference.set(BasicSettings.from(config))
    }

    override fun disable() {
        active.set(false)
    }
}
