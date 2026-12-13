package com.erdavia.module.level

import com.erdavia.module.player.Player
import org.bukkit.entity.Player as BukkitPlayer

data class LevelUpContext(
    val bukkitPlayer: BukkitPlayer,
    val playerData: Player,
    val previousLevel: Int,
    val newLevel: Int,
)

fun interface LevelRewardHook {
    fun onLevelUp(context: LevelUpContext)
}
