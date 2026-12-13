package com.erdavia.module.item

import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.color
import org.bukkit.NamespacedKey
import org.bukkit.entity.EntityType
import org.bukkit.entity.Player
import org.bukkit.entity.Villager
import org.bukkit.persistence.PersistentDataType

object IdentifierService {

    private val identifierKey = NamespacedKey("erdavia", "identifier_npc")

    fun spawn(owner: Player): Villager? {
        val settings = ItemModule.settings.identifier
        if (!settings.enabled || !settings.npcEnabled) return null
        val villager = owner.world.spawnEntity(owner.location, EntityType.VILLAGER) as Villager
        villager.customName = color(LanguageModule.resolveDefault(settings.npcName))
        villager.isCustomNameVisible = true
        villager.setAI(false)
        villager.isInvulnerable = true
        villager.isSilent = true
        villager.removeWhenFarAway = false
        villager.persistentDataContainer.set(identifierKey, PersistentDataType.BYTE, 1.toByte())
        return villager
    }

    fun isIdentifier(villager: Villager): Boolean {
        return villager.persistentDataContainer.get(identifierKey, PersistentDataType.BYTE) == 1.toByte()
    }

    fun removeNearest(owner: Player, radius: Double = 6.0): Boolean {
        val nearest = owner.getNearbyEntities(radius, radius, radius)
            .filterIsInstance<Villager>()
            .filter(::isIdentifier)
            .minByOrNull { it.location.distanceSquared(owner.location) }
            ?: return false
        nearest.remove()
        return true
    }

}
