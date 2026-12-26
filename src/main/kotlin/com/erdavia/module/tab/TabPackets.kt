package com.erdavia.module.tab

import com.google.common.collect.ImmutableMultimap
import com.mojang.authlib.GameProfile
import com.mojang.authlib.properties.Property
import com.mojang.authlib.properties.PropertyMap
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket as PlayerInfo
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Action
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Entry
import net.minecraft.world.level.GameType
import org.bukkit.craftbukkit.entity.CraftPlayer
import org.bukkit.craftbukkit.util.CraftChatMessage
import org.bukkit.entity.Player
import java.util.EnumSet
import java.util.UUID

/** Paper's List<Entry> overload is different from the vanilla Collection<ServerPlayer> overload. */
internal object TabPackets {
    private val constructor = PlayerInfo::class.java.getConstructor(EnumSet::class.java, List::class.java)
    private val isListed = Player::class.java.getMethod("isListed", Player::class.java)
    private val ids = List(TabLayout.SIZE) { UUID.nameUUIDFromBytes("erdavia:tab:$it".toByteArray()) }
    private val synthetic = ids.toHashSet()
    private val profiles = TabAvatarMode.entries.associateWith { mode ->
        val properties = when (mode) {
            TabAvatarMode.DEFAULT -> PropertyMap.EMPTY
            TabAvatarMode.GRAY -> PropertyMap(
                ImmutableMultimap.of("textures", Property("textures", TabSkin.TEXTURE_VALUE, TabSkin.TEXTURE_SIGNATURE)),
            )
        }
        ids.mapIndexed { index, id ->
            GameProfile(id, "erdavia_tab_${index / TabLayout.COLUMNS}_${index % TabLayout.COLUMNS}", properties)
        }
    }

    fun visible(viewer: Player, target: Player): Boolean =
        viewer.canSee(target) && isListed.invoke(viewer, target) == true

    /** All real player info (skin, chat key, game mode, etc.) must still reach the client. */
    fun unlist(packet: PlayerInfo): PlayerInfo? {
        if (Action.UPDATE_LISTED !in packet.actions()) return null
        val entries = packet.entries()
        if (entries.none { it.listed && it.profileId !in synthetic }) return null
        val hidden = entries.map {
            if (!it.listed || it.profileId in synthetic) it
            else Entry(
                it.profileId, it.profile, false, it.latency, it.gameMode, it.displayName,
                it.showHat, it.listOrder, it.chatSession,
            )
        }
        return constructor.newInstance(packet.actions(), hidden)
    }

    fun update(mode: TabAvatarMode, previous: List<String>?, lines: List<String>): PlayerInfo? {
        if (previous == lines) return null
        val entries = ArrayList<Entry>(if (previous == null) TabLayout.SIZE else 4)
        val avatars = profiles.getValue(mode)
        lines.forEachIndexed { index, text ->
            if (previous != null && previous[index] == text) return@forEachIndexed
            val order = TabLayout.listOrder(index / TabLayout.ROWS, index % TabLayout.ROWS)
            val name = CraftChatMessage.fromStringOrEmpty(text)
            entries += Entry(ids[order], avatars[order], true, 0, GameType.SURVIVAL, name, true, order, null)
        }
        val actions = if (previous == null) {
            EnumSet.of(
                Action.ADD_PLAYER, Action.UPDATE_LISTED, Action.UPDATE_GAME_MODE, Action.UPDATE_DISPLAY_NAME,
                Action.UPDATE_HAT, Action.UPDATE_LIST_ORDER,
            )
        } else EnumSet.of(Action.UPDATE_DISPLAY_NAME)
        return constructor.newInstance(actions, entries)
    }

    fun list(viewer: Player, players: Collection<Player>, listed: Boolean) {
        val entries = players.filter { visible(viewer, it) }.map {
            Entry(it.uniqueId, null, listed, 0, GameType.SURVIVAL, null, false, 0, null)
        }
        if (entries.isNotEmpty()) send(viewer, constructor.newInstance(EnumSet.of(Action.UPDATE_LISTED), entries))
    }

    fun clear(viewer: Player) = send(viewer, ClientboundPlayerInfoRemovePacket(ids))

    fun send(viewer: Player, packet: Packet<*>) {
        if (viewer.isOnline) (viewer as CraftPlayer).handle.connection.send(packet)
    }
}
