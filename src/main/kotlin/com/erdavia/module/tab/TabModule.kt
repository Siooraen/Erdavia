package com.erdavia.module.tab

import com.erdavia.core.module.ErdaviaModule
import com.erdavia.module.friend.FriendModule
import com.erdavia.module.guild.GuildModule
import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.color
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket
import net.minecraft.world.level.GameType
import org.bukkit.Bukkit
import org.bukkit.craftbukkit.entity.CraftPlayer
import org.bukkit.entity.Player
import taboolib.common.platform.event.SubscribeEvent
import taboolib.common.platform.function.submit
import taboolib.common.platform.function.warning
import taboolib.common.platform.service.PlatformExecutor
import taboolib.module.configuration.Config
import taboolib.module.configuration.Configuration
import taboolib.module.nms.PacketSendEvent
import java.nio.charset.StandardCharsets
import java.util.EnumSet
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference

/** Packet-only tab projection. It never mutates Bukkit's global player list name. */
object TabModule : ErdaviaModule {

    override val id: String = "tab"

    @Config("tab.yml")
    lateinit var config: Configuration
        private set

    private val settingsReference = AtomicReference<TabSettings?>()
    private val partyMembers = ConcurrentHashMap<UUID, Set<UUID>>()
    private var refreshTask: PlatformExecutor.PlatformTask? = null
    private val grayAvatarWarningShown = java.util.concurrent.atomic.AtomicBoolean(false)
    private val fakeIds = (0 until TabLayout.COLUMNS * TabLayout.ROWS).map { index ->
        UUID.nameUUIDFromBytes("erdavia:tab:$index".toByteArray(StandardCharsets.UTF_8))
    }

    val isActive: Boolean get() = settingsReference.get()?.enabled == true
    val settings: TabSettings get() = checkNotNull(settingsReference.get()) { "Tab module is not initialized." }

    override fun enable() {
        loadSettings()
        refreshTask?.cancel()
        refreshTask = submit(period = settings.refreshTicks) { refreshAll() }
        refreshAll()
    }

    override fun reload() {
        config.reload()
        loadSettings()
        refreshTask?.cancel()
        refreshTask = submit(period = settings.refreshTicks) { refreshAll() }
        refreshAll()
    }

    override fun disable() {
        refreshTask?.cancel()
        refreshTask = null
        settingsReference.set(null)
        partyMembers.clear()
        Bukkit.getOnlinePlayers().forEach(::removeFakeEntries)
    }

    /** Integration point for a future Party module. UUIDs are rendered using known player names. */
    fun setPartyMembers(ownerId: UUID, members: Collection<UUID>) {
        partyMembers[ownerId] = members.toSet()
    }

    fun clearParty(ownerId: UUID) {
        partyMembers.remove(ownerId)
    }

    @SubscribeEvent
    fun onPacketSend(event: PacketSendEvent) {
        if (!isActive) return
        when (event.packet.source) {
            is ClientboundPlayerInfoUpdatePacket -> {
                val source = event.packet.source as ClientboundPlayerInfoUpdatePacket
                if (source.entries().any { it.profileId !in fakeIds }) event.packet.overwrite(emptyUpdatePacket())
            }
            is ClientboundPlayerInfoRemovePacket -> {
                val source = event.packet.source as ClientboundPlayerInfoRemovePacket
                if (source.profileIds().any { it !in fakeIds }) event.packet.overwrite(ClientboundPlayerInfoRemovePacket(emptyList()))
            }
        }
    }

    private fun loadSettings() {
        val loaded = TabSettings.from(config)
        LanguageModule.requireKeys(
            loaded.columns.values.flatMap { column ->
                listOf(column.title, column.playerFormat) + column.emptyLines
            }.mapNotNull { configured -> configured.removePrefix("@lang:").takeIf { configured.startsWith("@lang:") } },
        )
        settingsReference.set(loaded)
    }

    private fun refreshAll() {
        if (!isActive) return
        Bukkit.getOnlinePlayers().forEach { player ->
            runCatching { refresh(player) }.onFailure { error ->
                warning("Unable to render Erdavia tab for ${player.name}: ${error.message ?: error::class.simpleName}")
            }
        }
    }

    private fun refresh(viewer: Player) {
        val current = settings
        val names = mapOf(
            TabColumn.SERVER to Bukkit.getOnlinePlayers().map(Player::getName).sortedBy(String::lowercase),
            TabColumn.FRIENDS to if (FriendModule.isActive) FriendModule.friendsOf(viewer.uniqueId).map(FriendModule::knownName)
                .sortedBy(String::lowercase) else emptyList(),
            TabColumn.PARTY to partyMembers[viewer.uniqueId].orEmpty().map(FriendModule::knownName)
                .filterNot { it == viewer.name }.distinct().sortedBy(String::lowercase),
            TabColumn.GUILD to GuildModule.guild(viewer)?.members?.values?.map { it.lastKnownName }
                ?.filterNot { it == viewer.name }?.distinct()?.sortedBy(String::lowercase).orEmpty(),
        )
        val entries = ArrayList<ClientboundPlayerInfoUpdatePacket.Entry>(TabLayout.COLUMNS * TabLayout.ROWS)
        TabColumn.entries.forEachIndexed { columnIndex, column ->
            val columnSettings = current.columns.getValue(column)
            val values = names.getValue(column)
            repeat(TabLayout.ROWS) { row ->
                val text = when {
                    row == 0 -> columnSettings.title
                    values.isNotEmpty() && row - 1 < values.size -> columnSettings.playerFormat.replace("{name}", values[row - 1])
                    values.isEmpty() && row - 1 < columnSettings.emptyLines.size -> columnSettings.emptyLines[row - 1]
                    else -> ""
                }
                val order = TabLayout.listOrder(columnIndex, row)
                val id = fakeIds[order]
                val component = toComponent(viewer, text)
                entries += entry(id, component, order, current.avatarMode)
            }
        }
        send(viewer, updatePacket(entries))
    }

    private fun removeFakeEntries(viewer: Player) {
        send(viewer, ClientboundPlayerInfoRemovePacket(fakeIds))
    }

    private fun toComponent(viewer: Player, configured: String): Component {
        val resolved = LanguageModule.resolve(viewer, configured)
        return org.bukkit.craftbukkit.util.CraftChatMessage.fromStringOrEmpty(color(resolved))
    }

    private fun entry(
        id: UUID,
        displayName: Component,
        order: Int,
        avatarMode: TabAvatarMode,
    ): ClientboundPlayerInfoUpdatePacket.Entry {
        val profileClass = Class.forName("com.mojang.authlib.GameProfile")
        val profile = profileClass.getConstructor(UUID::class.java, String::class.java)
            .newInstance(id, "erdavia_tab_${order / TabLayout.COLUMNS}_${order % TabLayout.COLUMNS}")
        runCatching { avatarMode.apply(profile) }.onFailure { error ->
            if (avatarMode == TabAvatarMode.GRAY && grayAvatarWarningShown.compareAndSet(false, true)) {
                warning("Gray tab avatar is unavailable; using the default avatar: ${error.message ?: error::class.simpleName}")
            }
        }
        val constructor = ClientboundPlayerInfoUpdatePacket.Entry::class.java.getConstructor(
            UUID::class.java, profileClass, Boolean::class.javaPrimitiveType, Int::class.javaPrimitiveType,
            GameType::class.java, Component::class.java, Boolean::class.javaPrimitiveType,
            Int::class.javaPrimitiveType, Class.forName("net.minecraft.network.chat.RemoteChatSession\$Data"),
        )
        @Suppress("UNCHECKED_CAST")
        return constructor.newInstance(id, profile, true, 0, GameType.SURVIVAL, displayName, true, order, null)
            as ClientboundPlayerInfoUpdatePacket.Entry
    }

    private fun updatePacket(entries: List<ClientboundPlayerInfoUpdatePacket.Entry>): Any {
        val constructor = ClientboundPlayerInfoUpdatePacket::class.java.constructors.first {
            it.parameterTypes.size == 2 && EnumSet::class.java.isAssignableFrom(it.parameterTypes[0]) &&
                java.util.Collection::class.java.isAssignableFrom(it.parameterTypes[1])
        }
        return constructor.newInstance(EnumSet.allOf(ClientboundPlayerInfoUpdatePacket.Action::class.java), entries)
    }

    private fun emptyUpdatePacket(): Any = updatePacket(emptyList())

    private fun send(viewer: Player, packet: Any) {
        if (!viewer.isOnline) return
        val connection = (viewer as CraftPlayer).handle.connection
        connection.send(packet as net.minecraft.network.protocol.Packet<*>)
    }

}
