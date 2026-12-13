package com.erdavia.module.basic

import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.color
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.entity.AbstractArrow
import org.bukkit.entity.ArmorStand
import org.bukkit.entity.Hanging
import org.bukkit.entity.HumanEntity
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.entity.Projectile
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.block.BlockExplodeEvent
import org.bukkit.event.block.BlockGrowEvent
import org.bukkit.event.block.BlockSpreadEvent
import org.bukkit.event.block.LeavesDecayEvent
import org.bukkit.event.block.SignChangeEvent
import org.bukkit.event.entity.EntityBreedEvent
import org.bukkit.event.entity.EntityChangeBlockEvent
import org.bukkit.event.entity.EntityDamageByEntityEvent
import org.bukkit.event.entity.EntityExplodeEvent
import org.bukkit.event.entity.EntityInteractEvent
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.entity.ProjectileHitEvent
import org.bukkit.event.hanging.HangingBreakByEntityEvent
import org.bukkit.event.hanging.HangingBreakEvent
import org.bukkit.event.inventory.CraftItemEvent
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.inventory.InventoryOpenEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.event.inventory.PrepareItemCraftEvent
import org.bukkit.event.player.PlayerCommandPreprocessEvent
import org.bukkit.event.player.PlayerCommandSendEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerMoveEvent
import org.bukkit.event.player.PlayerRespawnEvent
import org.bukkit.event.player.PlayerTeleportEvent
import org.bukkit.event.raid.RaidTriggerEvent
import org.bukkit.util.Vector
import taboolib.common.platform.event.EventPriority
import taboolib.common.platform.event.SubscribeEvent
import taboolib.common.platform.function.submit

object BasicListener {

    @SubscribeEvent(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onBlockBreak(event: BlockBreakEvent) {
        if (enabled() && settings().preventBlockBreak && !event.player.canBypass()) {
            event.isCancelled = true
        }
    }

    @SubscribeEvent
    fun onJoin(event: PlayerJoinEvent) {
        if (enabled() && settings().firstJoinToSpawn && !event.player.hasPlayedBefore()) {
            event.player.teleport(event.player.world.spawnLocation)
        }
    }

    @SubscribeEvent
    fun onRespawn(event: PlayerRespawnEvent) {
        if (enabled() && settings().respawnAtSpawn) {
            event.respawnLocation = event.player.world.spawnLocation
        }
    }

    @SubscribeEvent(ignoreCancelled = true)
    fun onBreed(event: EntityBreedEvent) = cancelIfBlocked(event, "BREED")

    @SubscribeEvent(ignoreCancelled = true)
    fun onLeavesDecay(event: LeavesDecayEvent) = cancelIfBlocked(event, "LEAVES_DECAY")

    @SubscribeEvent(ignoreCancelled = true)
    fun onEntityChangeBlock(event: EntityChangeBlockEvent) {
        if (enabled() && settings().blocksFeature("ENTITY_CHANGE_BLOCK") && event.entity is LivingEntity) {
            event.isCancelled = true
        }
    }

    @SubscribeEvent(ignoreCancelled = true)
    fun onPlayerFarmland(event: PlayerInteractEvent) {
        if (enabled() && settings().blocksFeature("FARMLAND_PHYSICAL") &&
            event.action == Action.PHYSICAL && event.clickedBlock?.type == Material.FARMLAND
        ) {
            event.isCancelled = true
        }
    }

    @SubscribeEvent(ignoreCancelled = true)
    fun onEntityFarmland(event: EntityInteractEvent) {
        if (enabled() && settings().blocksFeature("FARMLAND_PHYSICAL") &&
            event.block.type == Material.FARMLAND
        ) {
            event.isCancelled = true
        }
    }

    @SubscribeEvent(ignoreCancelled = true)
    fun onHangingBreak(event: HangingBreakEvent) {
        if (!enabled() || !settings().blocksFeature("HANGING_BREAK")) return
        if (event !is HangingBreakByEntityEvent && event.cause != HangingBreakEvent.RemoveCause.ENTITY) {
            event.isCancelled = true
        }
    }

    @SubscribeEvent(ignoreCancelled = true)
    fun onHangingBreakByEntity(event: HangingBreakByEntityEvent) {
        if (!enabled() || !settings().blocksFeature("HANGING_BREAK")) return
        val player = event.remover.attackingPlayer()
        if (player == null || !player.canBypass(hard = true)) {
            event.isCancelled = true
        }
    }

    @SubscribeEvent(ignoreCancelled = true)
    fun onHangingInteract(event: PlayerInteractEntityEvent) {
        if (enabled() && settings().blocksFeature("HANGING_BREAK") &&
            event.rightClicked is Hanging && !event.player.canBypass(hard = true)
        ) {
            event.isCancelled = true
        }
    }

    @SubscribeEvent(ignoreCancelled = true)
    fun onHangingDamage(event: EntityDamageByEntityEvent) {
        if (enabled() && settings().blocksFeature("HANGING_BREAK") && event.entity is Hanging) {
            val player = event.damager.attackingPlayer()
            if (player == null || !player.canBypass(hard = true)) {
                event.isCancelled = true
            }
        }
    }

    @SubscribeEvent(ignoreCancelled = true)
    fun onTeleport(event: PlayerTeleportEvent) {
        if (enabled() && settings().blocksTeleport(event.cause.name) && !event.player.canBypass()) {
            event.isCancelled = true
        }
    }

    @SubscribeEvent(ignoreCancelled = true)
    fun onEntityExplode(event: EntityExplodeEvent) {
        if (enabled() && settings().blocksFeature("ENTITY_EXPLODE")) event.blockList().clear()
    }

    @SubscribeEvent(ignoreCancelled = true)
    fun onBlockExplode(event: BlockExplodeEvent) {
        if (enabled() && settings().blocksFeature("BLOCK_EXPLODE")) event.blockList().clear()
    }

    @SubscribeEvent(ignoreCancelled = true)
    fun onRaid(event: RaidTriggerEvent) = cancelIfBlocked(event, "RAID")

    @SubscribeEvent(ignoreCancelled = true)
    fun onSpread(event: BlockSpreadEvent) = cancelIfBlocked(event, "SPREAD")

    @SubscribeEvent(ignoreCancelled = true)
    fun onGrow(event: BlockGrowEvent) = cancelIfBlocked(event, "GROW")

    @SubscribeEvent(ignoreCancelled = true)
    fun onMove(event: PlayerMoveEvent) {
        if (!enabled() || !settings().voidProtect || event.player.canBypass()) return
        val destination = event.to ?: return
        if (event.from.blockX == destination.blockX && event.from.blockY == destination.blockY &&
            event.from.blockZ == destination.blockZ
        ) return
        if (destination.y >= settings().voidProtectMinY) return

        event.isCancelled = true
        submit {
            event.player.velocity = Vector(0, 0, 0)
            event.player.teleport(event.player.world.spawnLocation)
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onCraft(event: CraftItemEvent) {
        if (enabled() && !settings().allowCraft && !event.whoClicked.canBypass()) event.isCancelled = true
    }

    @SubscribeEvent
    fun onPrepareCraft(event: PrepareItemCraftEvent) {
        if (!enabled()) return
        if (!settings().allowCraftDisplay || !settings().allowCraft) {
            event.inventory.result = null
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onInventoryClick(event: InventoryClickEvent) {
        if (!enabled() || settings().allowCraft || event.whoClicked.canBypass()) return
        if (event.clickedInventory?.type == InventoryType.CRAFTING) event.isCancelled = true
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onInventoryDrag(event: InventoryDragEvent) {
        if (!enabled() || settings().allowCraft || event.whoClicked.canBypass()) return
        if (event.inventory.type == InventoryType.CRAFTING && event.rawSlots.any { it < 5 }) {
            event.isCancelled = true
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onInventoryOpen(event: InventoryOpenEvent) {
        if (enabled() && event.inventory.type.name in settings().blockedInventories && !event.player.canBypass()) {
            event.isCancelled = true
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onBlockInteract(event: PlayerInteractEvent) {
        if (!enabled() || event.player.canBypass()) return
        if (event.action != Action.RIGHT_CLICK_BLOCK && event.action != Action.LEFT_CLICK_BLOCK) return
        val material = event.clickedBlock?.type?.name ?: return
        if (BasicRules.matchesMaterial(material, settings().blockedInteractions)) event.isCancelled = true
    }

    @SubscribeEvent
    fun onProjectileHit(event: ProjectileHitEvent) {
        if (!enabled() || !settings().projectileCleanup) return
        val projectile = event.entity
        if (projectile.type.name == "FISHING_HOOK" &&
            (event.hitEntity is ArmorStand || event.hitEntity?.hasMetadata("NPC") == true)
        ) {
            projectile.remove()
        }
        if (projectile is AbstractArrow && projectile.pickupStatus != AbstractArrow.PickupStatus.ALLOWED) {
            projectile.remove()
        }
    }

    @SubscribeEvent
    fun onSignChange(event: SignChangeEvent) {
        if (!enabled() || !settings().coloredSigns || !event.player.canBypass()) return
        for (index in 0..3) {
            event.setLine(index, color(event.getLine(index).orEmpty()))
        }
    }

    @SubscribeEvent
    fun onDeath(event: PlayerDeathEvent) {
        if (!enabled()) return
        val configured = settings().deathMessage
        event.deathMessage = if (configured.isBlank()) {
            null
        } else {
            color(LanguageModule.resolve(event.entity.uniqueId, configured)
                .replace("@p", event.entity.name).replace("{player}", event.entity.name))
        }
    }

    @SubscribeEvent
    fun onCommandsSent(event: PlayerCommandSendEvent) {
        if (!enabled() || !settings().commandFilterEnabled || event.player.canBypass()) return
        event.commands.removeIf { BasicRules.commandName(it) !in settings().allowedCommands }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onCommand(event: PlayerCommandPreprocessEvent) {
        if (!enabled() || !settings().commandFilterEnabled || event.player.canBypass()) return
        val command = BasicRules.commandName(event.message)
        if (':' in command || command !in settings().allowedCommands) {
            event.isCancelled = true
            event.player.sendMessage(color(LanguageModule.resolve(event.player, settings().unknownCommandMessage)))
        }
    }

    private fun enabled(): Boolean = BasicModule.isActive

    private fun settings(): BasicSettings = BasicModule.settings

    private fun Player.canBypass(hard: Boolean = false): Boolean {
        if (hasPermission(BasicModule.BYPASS_PERMISSION)) return true
        if (!isOp) return false
        return !hard || (gameMode == GameMode.CREATIVE && isSneaking)
    }

    private fun HumanEntity.canBypass(hard: Boolean = false): Boolean {
        return (this as? Player)?.canBypass(hard) == true
    }

    private fun org.bukkit.entity.Entity?.attackingPlayer(): Player? {
        return when (this) {
            is Player -> this
            is Projectile -> shooter as? Player
            else -> null
        }
    }

    private fun cancelIfBlocked(event: org.bukkit.event.Cancellable, feature: String) {
        if (enabled() && settings().blocksFeature(feature)) event.isCancelled = true
    }

}
