package com.erdavia.util

import com.erdavia.util.CommandUtil.localized
import org.bukkit.GameMode
import org.bukkit.Particle
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import kotlin.math.abs

/**
 * Reusable operations for Bukkit players.
 */
object PlayerUtil {

    fun heal(sender: CommandSender, target: Player) {
        val maximum = target.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH)?.value ?: 20.0
        target.health = maximum
        target.foodLevel = 20
        target.saturation = 20f
        target.fireTicks = 0
        target.spawnParticle(Particle.HEART, target.eyeLocation, 4, 0.5, 0.5, 0.5)
        sender.localized("basic.heal.sender", "player" to target.name)
        if (sender != target) target.localized("basic.heal.target")
    }

    fun setGameMode(sender: CommandSender, target: Player, mode: GameMode) {
        target.gameMode = mode
        sender.localized("basic.gamemode.sender", "player" to target.name, "mode" to mode.name)
        if (sender != target) target.localized("basic.gamemode.target", "mode" to mode.name)
    }

    fun setSpeed(sender: CommandSender, target: Player, input: String, flying: Boolean) {
        val resetValue = if (flying) 0.1f else 0.2f
        val value = if (input.equals("reset", ignoreCase = true)) {
            resetValue
        } else {
            val number = input.toFloatOrNull()
            if (number == null || abs(number) > 10f) {
                sender.localized("basic.speed.invalid")
                return
            }
            number / 10f
        }
        if (flying) target.flySpeed = value else target.walkSpeed = value
        sender.localized(if (flying) "basic.speed.sender-fly" else "basic.speed.sender-walk", "player" to target.name)
        if (sender != target) target.localized(if (flying) "basic.speed.target-fly" else "basic.speed.target-walk")
    }

    fun parseGameMode(value: String): GameMode? {
        return when (value.lowercase()) {
            "0", "survival", "s" -> GameMode.SURVIVAL
            "1", "creative", "c" -> GameMode.CREATIVE
            "2", "adventure", "a" -> GameMode.ADVENTURE
            "3", "spectator", "sp" -> GameMode.SPECTATOR
            else -> null
        }
    }
}
