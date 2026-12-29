package com.erdavia.module.map

import com.destroystokyo.paper.event.player.PlayerJumpEvent
import com.erdavia.core.module.ErdaviaModule
import com.erdavia.module.player.PlayerModule
import com.erdavia.util.CommandUtil.localized
import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredInt
import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.player.*
import taboolib.common.platform.event.EventPriority
import taboolib.common.platform.event.SubscribeEvent
import taboolib.common.platform.function.getDataFolder
import taboolib.common.platform.function.submit
import taboolib.common.platform.function.warning
import taboolib.common.platform.service.PlatformExecutor
import taboolib.module.configuration.Config
import taboolib.module.configuration.Configuration
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

private class MapSettings(config: Configuration) {
    val enabled = config.requiredBoolean("enabled")
    val auto = config.requiredBoolean("enabled-on-join")
    val interval = config.requiredInt("update-ticks").also { require(it in 2..20) }
    val radius = config.requiredInt("reveal-radius").also { require(it in 1..24) }
    val zoom = config.requiredInt("large-scale").also { require(it in 1..8) }
    val swap = config.requiredBoolean("sneak-swap")
    val smallMarker = config.requiredInt("player-size.small").also { require(it in 4..24) }
    val largeMarker = config.requiredInt("player-size.large").also { require(it in 4..24) }
}

object MapModule : ErdaviaModule {
    override val id = "map"

    @Config("map.yml")
    lateinit var config: Configuration
        private set

    private lateinit var settings: MapSettings
    private val worker = Executors.newSingleThreadExecutor { job ->
        Thread(job, "Erdavia-Atlas").apply { isDaemon = true }
    }
    private val atlas by lazy { Atlas(getDataFolder().toPath().resolve("trails")) }
    private var task: PlatformExecutor.PlatformTask? = null
    private var tick = 0L
    private val views = mutableMapOf<UUID, View>()

    override fun enable() {
        settings = MapSettings(config)
        if (settings.enabled) start()
    }

    override fun reload() {
        config.reload()
        val next = MapSettings(config)
        settings = next
        if (!next.enabled) stop()
        else if (task == null) start()
        else views.replaceAll { _, view -> View(view.large) }
    }

    private fun start() {
        Bukkit.getOnlinePlayers().forEach(::join)
        task = submit(period = 1L) { update() }
    }

    private fun stop() {
        if (task == null) return
        task?.cancel()
        task = null
        views.forEach { (id, view) -> Bukkit.getPlayer(id)?.let { clear(it, view) } }
        views.clear()
        worker.execute(::save)
    }

    override fun disable() {
        stop()
        worker.shutdown()
        if (!worker.awaitTermination(15, TimeUnit.SECONDS)) warning("Atlas is still saving")
    }

    private fun clear(player: Player, view: View) {
        if (view.sent > 0 && tick >= view.resumeAt) player.sendActionBar(Component.empty())
    }

    /** Let a level-up message occupy the action bar before restoring the map. */
    fun yieldActionBar(player: Player) {
        views[player.uniqueId]?.let { if (!it.large) it.resumeAt = tick + 60 }
    }

    private fun allowed(p: Player) = p.hasPermission("erdavia.map")

    private class View(val large: Boolean) {
        var resumeAt = 0L
        var zoom = settings.zoom
        var east = 0
        var south = 0
        var dirty = true
        private var lastJump = false

        fun controls(p: Player) {
            val input = p.currentInput
            val dx = input.isRight.compareTo(input.isLeft)
            val dz = input.isBackward.compareTo(input.isForward)
            if (input.isJump && !lastJump) {
                east = 0
                south = 0
                dirty = true
                due = 0L
            } else if (dx != 0 || dz != 0) {
                val speed = if (input.isSprint) 4 else 2
                east = (east + dx * zoom * speed).coerceIn(-60000000, 60000000)
                south = (south + dz * zoom * speed).coerceIn(-60000000, 60000000)
                dirty = true
            }
            lastJump = input.isJump
        }
        var due = 0L
        var lastX = Int.MIN_VALUE
        var lastZ = Int.MIN_VALUE
        var lastYaw = -1
        var refresh = 0L
        var sent = 0L
        var frame: Component? = null
        @Volatile var busy = false
        @Volatile var ready: Component? = null
    }

    private fun update() {
        tick++
        if (tick % 600L == 0L) worker.execute(::save)
        for ((id, view) in views) {
            val p = Bukkit.getPlayer(id) ?: continue
            if (!allowed(p) || !PlayerModule.hasAttachedProfile(p)) {
                if (view.sent != 0L || view.large || view.busy || view.ready != null) {
                    clear(p, view)
                    views[id] = View(false)
                }
                continue
            }
            if (tick < view.resumeAt) continue
            if (view.large && (p.isInsideVehicle || p.isDead)) {
                views[id] = View(false)
                continue
            }
            if (view.large) view.controls(p)
            if (view.busy) continue
            val ready = view.ready
            if (ready != null) {
                view.frame = ready
                view.ready = null
            }
            if (ready != null || tick - view.sent >= 30) view.frame?.let {
                p.sendActionBar(it)
                view.sent = tick
            }
            if (tick < view.due) continue
            view.due = tick + if (view.large && view.dirty) minOf(3, settings.interval) else settings.interval
            val pos = p.location
            val yaw = ((pos.yaw % 360f) * 256f/360f).roundToInt() and 255
            val resample = pos.blockX != view.lastX || pos.blockZ != view.lastZ || tick >= view.refresh
            if (!resample && yaw == view.lastYaw && !view.dirty) continue
            view.dirty = false
            view.lastYaw = yaw
            val world = p.world.uid
            val scan = if (resample) {
                view.lastX = pos.blockX
                view.lastZ = pos.blockZ
                view.refresh = tick + 100
                Scan.capture(p.world, pos.blockX, pos.blockZ, settings.radius)
            } else Scan(view.lastX, view.lastZ, 0, ByteArray(0))
            val camera = MapCamera(view.large, view.zoom, view.east, view.south)
            val marker = if (view.large) settings.largeMarker else settings.smallMarker
            view.busy = true
            worker.execute {
                try {
                    view.ready = atlas.draw(id, world, scan, camera, yaw, marker)
                } catch (e: Exception) {
                    warning("Map failed for $id: ${e.message}")
                } finally { view.busy = false }
            }
        }
    }
    private fun save() {
        try { atlas.flush() } catch (e: Exception) { warning("Cannot save atlas: ${e.stackTraceToString()}") }
    }

    private fun join(p: Player) {
        if (settings.enabled && settings.auto && allowed(p)) views[p.uniqueId] = View(false)
    }
    @SubscribeEvent fun onJoin(e: PlayerJoinEvent) = join(e.player)
    @SubscribeEvent fun onQuit(e: PlayerQuitEvent) {
        if (views.remove(e.player.uniqueId) != null) worker.execute(::save)
    }
    private fun expanded(p: Player) = views[p.uniqueId]?.takeIf {
        it.large && allowed(p) && PlayerModule.hasAttachedProfile(p) && !p.isDead
    }

    @SubscribeEvent(ignoreCancelled = true, priority = EventPriority.HIGH)
    fun onSlot(e: PlayerItemHeldEvent) {
        val v = expanded(e.player) ?: return
        val delta = Math.floorMod(e.newSlot - e.previousSlot + 4, 9) - 4
        if (delta == 0) return
        e.isCancelled = true
        v.zoom = (v.zoom + delta).coerceIn(1, 8)
        v.dirty = true
        v.due = 0L
    }

    @SubscribeEvent(ignoreCancelled = true, priority = EventPriority.HIGH)
    fun onMove(e: PlayerMoveEvent) {
        if (e is PlayerTeleportEvent || expanded(e.player) == null || e.player.isInsideVehicle) return
        val from = e.from
        val to = e.to
        // Preserve gravity and head rotation while movement controls pan the map.
        if (from.x != to.x || from.z != to.z) {
            e.to = to.clone().apply { x = from.x; z = from.z }
        }
    }

    @SubscribeEvent(ignoreCancelled = true)
    fun onJump(e: PlayerJumpEvent) {
        if (expanded(e.player) != null) e.isCancelled = true
    }


    @SubscribeEvent fun onRespawn(e: PlayerRespawnEvent) {
        views.computeIfPresent(e.player.uniqueId) { _, _ -> View(false) }
    }

    @SubscribeEvent fun onWorld(e: PlayerChangedWorldEvent) {
        views.computeIfPresent(e.player.uniqueId) { _, _ -> View(false) }
    }
    @SubscribeEvent(ignoreCancelled = true, priority = EventPriority.HIGH)
    fun onSwap(e: PlayerSwapHandItemsEvent) {
        val p = e.player
        val view = views[p.uniqueId] ?: return
        if (settings.swap && PlayerModule.hasAttachedProfile(p) && p.isSneaking && allowed(p)) {
            e.isCancelled = true
            views[p.uniqueId] = View(!view.large)
        }
    }

    fun command(player: Player, action: String?) {
        if (task == null || !allowed(player) || !PlayerModule.hasAttachedProfile(player)) {
            return player.localized("map.disabled")
        }
        val id = player.uniqueId
        val mode = when (action?.lowercase()) {
            null -> if (id in views) "hidden" else "small"
            "on", "small" -> "small"
            "large" -> "large"
            "off" -> "hidden"
            else -> return player.localized("map.usage")
        }
        if (mode == "hidden") {
            views.remove(id)?.let { clear(player, it); worker.execute(::save) }
        } else views[id] = View(mode == "large")
        player.localized("map.$mode")
    }
}
