package com.erdavia.util

import org.bukkit.Sound
import org.bukkit.entity.Player
import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredString
import taboolib.module.configuration.Configuration

/** A module-local, per-button sound definition. */
data class UiSoundSettings(
    val enabled: Boolean,
    val sound: Sound,
    val volume: Float,
    val pitch: Float,
) {
    fun play(player: Player) {
        if (enabled) player.playSound(player.location, sound, volume, pitch)
    }

    companion object {
        val DISABLED = UiSoundSettings(false, Sound.UI_BUTTON_CLICK, 1f, 1f)

        fun read(config: Configuration, path: String): UiSoundSettings {
            val enabled = config.requiredBoolean("$path.enabled")
            val sound = runCatching { Sound.valueOf(config.requiredString("$path.sound").uppercase()) }
                .getOrElse { error("Unknown UI sound at $path.sound") }
            val volume = config.getString("$path.volume")?.toFloatOrNull()
                ?: config.getDouble("$path.volume").toFloat()
            val pitch = config.getString("$path.pitch")?.toFloatOrNull()
                ?: config.getDouble("$path.pitch").toFloat()
            require(volume >= 0f && pitch > 0f) { "UI sound volume must be non-negative and pitch must be positive: $path" }
            return UiSoundSettings(enabled, sound, volume, pitch)
        }
    }
}
