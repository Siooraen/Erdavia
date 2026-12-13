package com.erdavia.module.motd

import com.erdavia.core.module.ErdaviaModule
import org.bukkit.event.server.ServerListPingEvent
import taboolib.common.platform.event.SubscribeEvent
import taboolib.module.configuration.Config
import taboolib.module.configuration.Configuration
import java.util.concurrent.atomic.AtomicReference

object MotdModule : ErdaviaModule {

    override val id: String = "motd"

    @Config("motd.yml")
    lateinit var config: Configuration
        private set

    private val settings = AtomicReference<MotdSettings?>()

    override fun enable() {
        loadSettings()
    }

    override fun reload() {
        config.reload()
        loadSettings()
    }

    override fun disable() {
        settings.set(null)
    }

    @SubscribeEvent
    fun onServerListPing(event: ServerListPingEvent) {
        val current = settings.get() ?: return
        if (!current.enabled) {
            return
        }

        event.motd = MotdRenderer.render(current, event.numPlayers, event.maxPlayers)
        if (current.maxPlayers >= 0) {
            event.maxPlayers = current.maxPlayers
        }
    }

    private fun loadSettings() {
        settings.set(MotdSettings.from(config))
    }
}
