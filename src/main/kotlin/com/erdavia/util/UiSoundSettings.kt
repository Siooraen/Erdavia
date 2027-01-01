package com.erdavia.util

import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredDouble
import com.erdavia.util.ConfigurationUtil.requiredString
import org.bukkit.Keyed
import org.bukkit.NamespacedKey
import org.bukkit.Registry
import org.bukkit.Sound
import org.bukkit.entity.Player
import taboolib.module.configuration.Configuration
import java.util.Locale

/** Shared parsing only. Each module still owns its own button map and configuration keys. */
data class UiSoundSettings(
    val enabled: Boolean,
    val sound: Sound,
    val volume: Float,
    val pitch: Float,
) {
    fun play(player: Player) {
        if (enabled) player.playSound(player.location, sound, volume, pitch)
    }

    /** A client sound event may be provided by a resource pack instead of the server registry. */
    data class Event(val id: String, val volume: Float, val pitch: Float) {
        fun play(player: Player) = player.playSound(player.location, id, volume, pitch)
    }

    companion object {
        val DISABLED = UiSoundSettings(false, Sound.UI_BUTTON_CLICK, 1f, 1f)

        // Preserve legacy enum names, including multiword segments such as note_block.
        private val byName by lazy {
            Registry.SOUNDS.associateBy { sound: Keyed -> sound.key.key.replace('.', '_').uppercase(Locale.ROOT) }
        }

        fun read(config: Configuration, path: String): UiSoundSettings {
            val event = readEvent(config, path) ?: return DISABLED
            val sound = Registry.SOUNDS[requireNotNull(NamespacedKey.fromString(event.id))]
                ?: error("Unknown UI sound '${event.id}' at '$path.sound'.")
            return UiSoundSettings(true, sound, event.volume, event.pitch)
        }

        fun readEvent(config: Configuration, path: String): Event? {
            val enabled = config.requiredBoolean("$path.enabled")
            if (!enabled) return null
            val name = config.requiredString("$path.sound").trim()
            val key = NamespacedKey.fromString(name.lowercase(Locale.ROOT))
            val id = when {
                key != null && key.namespace != "minecraft" -> key.toString()
                key != null && Registry.SOUNDS[key] != null -> key.toString()
                else -> byName[name.uppercase(Locale.ROOT)]?.key?.toString()
                    ?: error("Unknown UI sound '$name' at '$path.sound'.")
            }
            val volume = config.requiredDouble("$path.volume").toFloat()
            val pitch = config.requiredDouble("$path.pitch").toFloat()
            require(volume.isFinite() && volume >= 0f) { "$path.volume must be finite and non-negative." }
            require(pitch.isFinite() && pitch > 0f) { "$path.pitch must be finite and positive." }
            return Event(id, volume, pitch)
        }
    }
}
