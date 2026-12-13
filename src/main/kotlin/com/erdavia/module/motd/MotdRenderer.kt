package com.erdavia.module.motd

import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.color
import kotlin.random.Random

object MotdRenderer {

    fun render(settings: MotdSettings, onlinePlayers: Int, serverMaxPlayers: Int): String {
        val template = LanguageModule.resolveDefault(settings.entries[Random.nextInt(settings.entries.size)])
        return template
            .replace("\\n", "\n")
            .replace("{online}", onlinePlayers.toString())
            .replace("{max_players}", serverMaxPlayers.toString())
            .let(::color)
    }
}
