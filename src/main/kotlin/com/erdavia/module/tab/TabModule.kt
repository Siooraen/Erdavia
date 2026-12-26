package com.erdavia.module.tab

import com.erdavia.core.module.ErdaviaModule
import com.erdavia.module.friend.FriendModule
import com.erdavia.module.guild.GuildModule
import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.color
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.player.PlayerQuitEvent
import taboolib.common.platform.event.SubscribeEvent
import taboolib.common.platform.function.submit
import taboolib.common.platform.function.warning
import taboolib.common.platform.service.PlatformExecutor
import taboolib.module.configuration.Config
import taboolib.module.configuration.Configuration
import taboolib.module.nms.PacketSendEvent
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object TabModule : ErdaviaModule {
    override val id = "tab"

    @Config("tab.yml")
    lateinit var config: Configuration
        private set

    @Volatile
    private var current: TabSettings? = null
    private val partyMembers = ConcurrentHashMap<UUID, Set<UUID>>()
    private val lastView = mutableMapOf<UUID, List<String>>()
    private var refreshTask: PlatformExecutor.PlatformTask? = null

    val isActive: Boolean get() = current?.enabled == true
    val settings: TabSettings get() = checkNotNull(current) { "Tab module is not initialized." }

    override fun enable() = configure()

    override fun reload() {
        config.reload()
        configure()
    }

    override fun disable() {
        stop()
        partyMembers.clear()
    }

    fun setPartyMembers(ownerId: UUID, members: Collection<UUID>) {
        partyMembers[ownerId] = members.toSet()
    }

    fun clearParty(ownerId: UUID) {
        partyMembers.remove(ownerId)
    }

    @SubscribeEvent
    fun onQuit(event: PlayerQuitEvent) {
        lastView.remove(event.player.uniqueId)
    }

    @SubscribeEvent
    fun onPacketSend(event: PacketSendEvent) {
        if (!isActive) return
        val packet = event.packet.source as? ClientboundPlayerInfoUpdatePacket ?: return
        TabPackets.unlist(packet)?.let { event.packet.overwrite(it) }
    }

    private fun configure() {
        val next = TabSettings.from(config)
        LanguageModule.requireKeys(next.columns.values.flatMap { column ->
            (listOf(column.title, column.playerFormat) + column.emptyLines)
                .filter { it.startsWith("@lang:") }.map { it.removePrefix("@lang:") }
        })
        if (!next.enabled || current?.avatarMode != next.avatarMode) stop()
        refreshTask?.cancel()
        current = next
        if (!next.enabled) return
        refreshTask = submit(period = next.refreshTicks) { refreshAll() }
        refreshAll()
    }

    private fun stop() {
        refreshTask?.cancel()
        refreshTask = null
        val wasActive = isActive
        current = null
        lastView.clear()
        if (!wasActive) return
        val players = Bukkit.getOnlinePlayers()
        for (viewer in players) {
            TabPackets.clear(viewer)
            TabPackets.list(viewer, players, listed = true)
        }
    }

    private fun refreshAll() {
        if (!isActive) return
        val online = Bukkit.getOnlinePlayers().sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, Player::getName))
        for (viewer in online) {
            try {
                refresh(viewer, online)
            } catch (ex: Exception) {
                warning("Unable to render tab for ${viewer.name}: ${ex.message}")
            }
        }
    }

    private fun refresh(viewer: Player, online: List<Player>) {
        val id = viewer.uniqueId
        val names = mapOf(
            TabColumn.SERVER to online.asSequence().filter { TabPackets.visible(viewer, it) }
                .take(TabLayout.ROWS - 1).map(Player::getName).toList(),
            TabColumn.FRIENDS to if (FriendModule.isActive) FriendModule.friendsOf(id)
                .map(FriendModule::knownName).sortedWith(String.CASE_INSENSITIVE_ORDER) else emptyList(),
            TabColumn.PARTY to partyMembers[id].orEmpty().filterNot { it == id }
                .map(FriendModule::knownName).distinct().sortedWith(String.CASE_INSENSITIVE_ORDER),
            TabColumn.GUILD to GuildModule.guild(viewer)?.members?.values?.map { it.lastKnownName }
                ?.filterNot { it == viewer.name }?.distinct()?.sortedWith(String.CASE_INSENSITIVE_ORDER).orEmpty(),
        )
        val lines = TabLayout.render(settings.columns, names) { color(LanguageModule.resolve(viewer, it)) }
        val previous = lastView[id]
        val packet = TabPackets.update(settings.avatarMode, previous, lines) ?: return
        if (previous == null) TabPackets.list(viewer, online, listed = false)
        TabPackets.send(viewer, packet)
        lastView[id] = lines
    }
}
