package com.erdavia.module.guild

import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.color
import com.erdavia.util.CommandUtil.localized
import com.erdavia.util.ItemDisplayUtil
import com.erdavia.util.ItemStackSerialization
import com.erdavia.util.setModelData
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import taboolib.module.ui.openMenu
import taboolib.module.ui.type.Chest
import java.util.UUID

/** Navigation and shared rendering for the read-only guild screens. */
object GuildMenu {
    private val open = mutableMapOf<UUID, UUID>()

    internal fun track(player: Player): UUID = UUID.randomUUID().also { open[player.uniqueId] = it }

    internal fun release(player: Player, token: UUID) {
        open.remove(player.uniqueId, token)
    }

    internal fun playButton(player: Player, action: String) {
        GuildModule.settings.ui.buttonSounds[action]?.play(player)
    }

    fun open(player: Player) {
        screen(player, GuildModule.settings.ui.main) {
            button("info", banner = true) { openInfo(player) }
            button("members") { openMembers(player) }
            button("vault") { GuildVaultMenu.open(player, officer = false) }
            button("banner") { GuildBannerMenu.open(player) }
            button("logs") { GuildLogMenu.open(player) }
            button("close") { player.closeInventory() }
        }
    }

    fun openInfo(player: Player) {
        val ui = GuildModule.settings.ui
        screen(player, ui.info) {
            val settings = ui.main.button("info").icon
            put(ui.info.contentSlots.single(), guildIcon(settings, player, guild))
            button("back") { open(player) }
        }
    }

    private fun openMembers(player: Player) {
        val ui = GuildModule.settings.ui
        screen(player, ui.members) {
            guild.members.values.sortedByDescending { it.rank.level }.zip(ui.members.contentSlots).forEach { (member, slot) ->
                val rank = LanguageModule.text(player, "guild.ranks.${member.rank.name.lowercase()}")
                put(slot, icon(ui.memberIcon, player, guild, "player" to member.lastKnownName,
                    "rank" to rank, "percentage" to member.experienceShare))
            }
            button("back") { open(player) }
        }
    }

    fun closeAll() {
        open.keys.toList().forEach(::close)
    }

    fun close(playerId: UUID) {
        if (open.remove(playerId) != null) Bukkit.getPlayer(playerId)?.closeInventory()
    }

    internal fun screen(
        player: Player,
        ui: GuildScreenSettings,
        vararg parameters: Pair<String, Any?>,
        build: Screen.() -> Unit,
    ) {
        if (!GuildModule.active) return player.localized("guild.disabled")
        val guild = GuildModule.guild(player) ?: return player.localized("guild.not-member")
        val token = track(player)
        player.openMenu<Chest>(title(player, ui.title, guild, *parameters)) {
            rows(ui.rows)
            handLocked(true)
            onClick { it.isCancelled = true }
            Screen(this, ui, player, guild, token).build()
            onClose { release(player, token) }
        }
    }

    internal class Screen(
        private val chest: Chest,
        private val ui: GuildScreenSettings,
        private val player: Player,
        val guild: GuildSnapshot,
        private val token: UUID,
    ) {
        fun put(slot: Int, item: ItemStack, action: (() -> Unit)? = null) {
            if (action == null) {
                chest.set(slot, item)
            } else {
                chest.set(slot, item) {
                    if (open[player.uniqueId] == token && GuildModule.guild(player)?.id == guild.id) action()
                }
            }
        }

        fun button(id: String, vararg parameters: Pair<String, Any?>, banner: Boolean = false, action: () -> Unit) {
            val button = ui.buttons[id]?.takeIf { it.enabled } ?: return
            val item = if (banner) guildIcon(button.icon, player, guild)
                else icon(button.icon, player, guild, *parameters)
            put(button.slot, item) {
                playButton(player, id)
                action()
            }
        }
    }

    internal fun icon(
        settings: GuildIconSettings, player: Player, guild: GuildSnapshot, vararg replacements: Pair<String, Any?>,
    ): ItemStack = decorate(ItemStack(settings.material), settings, player, guild, false, *replacements)

    private fun guildIcon(settings: GuildIconSettings, player: Player, guild: GuildSnapshot): ItemStack {
        val banner = guild.banner.takeIf(String::isNotBlank)?.let(ItemStackSerialization::decode)
            ?.takeUnless { it.type.isAir } ?: ItemStack(settings.material)
        return bannerIcon(banner, settings, player, guild)
    }

    internal fun bannerIcon(
        stack: ItemStack, settings: GuildIconSettings, player: Player, guild: GuildSnapshot,
        vararg replacements: Pair<String, Any?>,
    ): ItemStack = decorate(stack, settings, player, guild, true, *replacements)

    private fun decorate(
        stack: ItemStack, settings: GuildIconSettings, player: Player, guild: GuildSnapshot,
        banner: Boolean, vararg replacements: Pair<String, Any?>,
    ): ItemStack {
        val meta = stack.itemMeta ?: return stack
        meta.setDisplayName(title(player, settings.name, guild, *replacements))
        meta.lore = settings.lore.flatMap { title(player, it, guild, *replacements).lines() }
        meta.setModelData(settings.customModelData)
        if (banner) ItemDisplayUtil.hideBannerData(meta) else ItemDisplayUtil.hideVanillaData(meta)
        stack.itemMeta = meta
        return stack
    }

    internal fun title(
        player: Player, value: String, guild: GuildSnapshot, vararg parameters: Pair<String, Any?>,
    ): String {
        val maximum = GuildModule.settings.level(guild.level).maximumMembers
        val text = LanguageModule.resolve(player, value)
        return color(placeholder.replace(text) { match ->
            val key = match.groupValues[1]
            parameters.firstOrNull { it.first == key }?.let { return@replace it.second?.toString().orEmpty() }
            when (key) {
                "guild" -> guild.fullName
                "tag" -> guild.tag
                "level" -> guild.level.toString()
                "experience" -> guild.experience.toString()
                "members", "count" -> guild.members.size.toString()
                "maximum-members", "maximum" -> maximum.toString()
                "owner" -> guild.members[guild.ownerId]?.lastKnownName ?: guild.ownerId.toString()
                else -> match.value
            }
        })
    }

    private val placeholder = Regex("""\{([A-Za-z0-9_-]+)}""")
}
