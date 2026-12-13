package com.erdavia.module.guild

import com.erdavia.module.item.ItemViewRenderer
import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.color
import com.erdavia.util.CommandUtil.localized
import com.erdavia.util.ItemDisplayUtil
import com.erdavia.util.ItemStackSerialization
import com.erdavia.util.setModelData
import org.bukkit.Bukkit
import org.bukkit.DyeColor
import org.bukkit.Material
import org.bukkit.block.banner.Pattern
import org.bukkit.block.banner.PatternType
import org.bukkit.entity.Player
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.BannerMeta
import taboolib.module.ui.openMenu
import taboolib.module.ui.type.Chest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object GuildMenu {
    private val open = ConcurrentHashMap<UUID, UUID>()
    internal fun track(player: Player): UUID = UUID.randomUUID().also { open[player.uniqueId] = it }
    internal fun release(player: Player, token: UUID) { open.remove(player.uniqueId, token) }
    internal fun playButton(player: Player, action: String) {
        GuildModule.settings.ui.buttonSounds[action]?.let { sound ->
            if (sound.enabled) player.playSound(player.location, sound.sound, sound.volume, sound.pitch)
        }
    }

    fun open(player: Player) {
        if (!GuildModule.active) return player.localized("guild.disabled")
        val guild = GuildModule.guild(player) ?: return player.localized("guild.not-member")
        val ui = GuildModule.settings.ui.main
        val token = track(player)
        player.openMenu<Chest>(title(player, ui.title, guild)) {
            rows(ui.rows); handLocked(true); onClick { it.isCancelled = true }
            button(ui, "info")?.let { set(it.slot, guildIcon(it.icon, player, guild)) { playButton(player, "info"); openInfo(player) } }
            button(ui, "members")?.let { set(it.slot, icon(it.icon, player, guild, "members" to guild.members.size, "maximum-members" to GuildModule.settings.level(guild.level).maximumMembers, "count" to guild.members.size, "maximum" to GuildModule.settings.level(guild.level).maximumMembers)) { playButton(player, "members"); openMembers(player) } }
            button(ui, "vault")?.let { set(it.slot, icon(it.icon, player, guild)) { playButton(player, "vault"); GuildVaultMenu.open(player, false) } }
            button(ui, "banner")?.let { set(it.slot, icon(it.icon, player, guild)) { playButton(player, "banner"); GuildBannerMenu.open(player) } }
            button(ui, "logs")?.let { set(it.slot, icon(it.icon, player, guild)) { playButton(player, "logs"); GuildLogMenu.open(player) } }
            button(ui, "close")?.let { set(it.slot, icon(it.icon, player, guild)) { playButton(player, "close"); player.closeInventory() } }
            onClose { release(player, token) }
        }
    }

    fun openInfo(player: Player) {
        val guild = GuildModule.guild(player) ?: return player.localized("guild.not-member")
        val ui = GuildModule.settings.ui.info
        val token = track(player)
        player.openMenu<Chest>(title(player, ui.title, guild)) {
            rows(ui.rows); handLocked(true); onClick { it.isCancelled = true }
            set(ui.contentSlots.single(), guildIcon(GuildModule.settings.ui.main.button("info").icon, player, guild,
                "owner" to (guild.members[guild.ownerId]?.lastKnownName ?: guild.ownerId),
                "members" to guild.members.size, "maximum-members" to GuildModule.settings.level(guild.level).maximumMembers,
            ))
            button(ui, "back")?.let { set(it.slot, icon(it.icon, player, guild)) { playButton(player, "back"); open(player) } }
            onClose { release(player, token) }
        }
    }

    private fun openMembers(player: Player) {
        val guild = GuildModule.guild(player) ?: return player.localized("guild.not-member")
        val ui = GuildModule.settings.ui.members
        val token = track(player)
        player.openMenu<Chest>(title(player, ui.title, guild)) {
            rows(ui.rows); handLocked(true); onClick { it.isCancelled = true }
            guild.members.values.sortedByDescending { it.rank.level }.zip(ui.contentSlots).forEach { (member, slot) ->
                val rank = LanguageModule.text(player, "guild.ranks.${member.rank.name.lowercase()}")
                set(slot, icon(GuildModule.settings.ui.memberIcon, player, guild, "player" to member.lastKnownName, "rank" to rank, "percentage" to member.experienceShare))
            }
            button(ui, "back")?.let { set(it.slot, icon(it.icon, player, guild)) { playButton(player, "back"); open(player) } }
            onClose { release(player, token) }
        }
    }

    fun closeAll() { Bukkit.getOnlinePlayers().filter { open.containsKey(it.uniqueId) }.forEach(Player::closeInventory); open.clear() }
    fun close(playerId: UUID) { if (open.remove(playerId) != null) Bukkit.getPlayer(playerId)?.closeInventory() }

    internal fun icon(settings: GuildIconSettings, player: Player, guild: GuildSnapshot?, vararg replacements: Pair<String, Any?>): ItemStack =
        ItemStack(settings.material).also { stack ->
            val meta = stack.itemMeta ?: return@also
            meta.setDisplayName(color(render(player, settings.name, guild, *replacements)))
            meta.lore = settings.lore.flatMap { render(player, it, guild, *replacements).lines() }.map(::color)
            meta.setModelData(settings.customModelData); ItemDisplayUtil.hideVanillaData(meta); stack.itemMeta = meta
        }

    private fun guildIcon(settings: GuildIconSettings, player: Player, guild: GuildSnapshot, vararg replacements: Pair<String, Any?>): ItemStack {
        val source = guild.banner.takeIf(String::isNotBlank)?.let(ItemStackSerialization::decode)?.takeUnless { it.type.isAir }
            ?: ItemStack(settings.material)
        return source.also { stack ->
            val meta = stack.itemMeta ?: return@also
            meta.setDisplayName(color(render(player, settings.name, guild, *replacements)))
            meta.lore = settings.lore.flatMap { render(player, it, guild, *replacements).lines() }.map(::color)
            meta.setModelData(settings.customModelData); ItemDisplayUtil.hideBannerData(meta); stack.itemMeta = meta
        }
    }

    internal fun bannerIcon(stack: ItemStack, settings: GuildIconSettings, player: Player, guild: GuildSnapshot? = null, vararg replacements: Pair<String, Any?>): ItemStack =
        stack.clone().also { value ->
            val meta = value.itemMeta ?: return@also
            meta.setDisplayName(color(render(player, settings.name, guild, *replacements)))
            meta.lore = settings.lore.flatMap { render(player, it, guild, *replacements).lines() }.map(::color)
            meta.setModelData(settings.customModelData)
            ItemDisplayUtil.hideBannerData(meta); value.itemMeta = meta
        }

    private fun button(ui: GuildScreenSettings, id: String): GuildButtonSettings? = ui.buttons[id]?.takeIf { it.enabled }
    internal fun title(player: Player, value: String, guild: GuildSnapshot?, vararg replacements: Pair<String, Any?>): String = color(render(player, value, guild, *replacements))
    internal fun render(player: Player, value: String, guild: GuildSnapshot?, vararg replacements: Pair<String, Any?>): String {
        val all = linkedMapOf<String, Any?>("guild" to guild?.fullName.orEmpty(), "tag" to guild?.tag.orEmpty(), "level" to guild?.level,
            "experience" to guild?.experience, "members" to guild?.members?.size,
            "maximum-members" to guild?.let { GuildModule.settings.level(it.level).maximumMembers }).apply { replacements.forEach { (key, v) -> put(key, v) } }
        return all.entries.fold(LanguageModule.resolve(player, value)) { text, (key, value) -> text.replace("{$key}", value?.toString().orEmpty()) }
    }
}

object GuildVaultMenu {
    private data class Session(val officer: Boolean, val token: UUID = UUID.randomUUID(), var inventory: org.bukkit.inventory.Inventory? = null)
    private val sessions = ConcurrentHashMap<UUID, Session>()

    fun open(player: Player, officer: Boolean) {
        if (!GuildModule.active) return player.localized("guild.disabled")
        val guild = GuildModule.guild(player) ?: return player.localized("guild.not-member")
        if (officer && !GuildModule.can(player.uniqueId, GuildPermission.VAULT_OFFICER)) return player.localized("guild.no-permission")
        val ui = GuildModule.settings.ui.vault
        val session = Session(officer); sessions[player.uniqueId] = session; val menuToken = GuildMenu.track(player)
        player.openMenu<Chest>(GuildMenu.title(player, ui.title, guild)) {
            rows(ui.rows); handLocked(true); onInventoryCreate { session.inventory = it; render(player, session) }
            onClick { event ->
                event.isCancelled = true
                val entry = ui.buttons.entries.firstOrNull { it.value.enabled && it.value.slot == event.rawSlot }
                if (entry != null) when (entry.key) {
                    "switch" -> { GuildMenu.playButton(player, "switch"); open(player, !officer) }
                    "logs" -> { GuildMenu.playButton(player, "logs"); GuildLogMenu.open(player) }
                    "back" -> { GuildMenu.playButton(player, "back"); GuildMenu.open(player) }
                }
                else event.clickEventOrNull()?.let { click ->
                    if (click.click == org.bukkit.event.inventory.ClickType.LEFT) transfer(player, session, click)
                }
            }
            onClose { sessions.remove(player.uniqueId, session); GuildMenu.release(player, menuToken) }
        }
    }

    private fun render(player: Player, session: Session) {
        val guild = GuildModule.guild(player) ?: return; val ui = GuildModule.settings.ui.vault
        val vault = if (session.officer) guild.officerVault else guild.publicVault; val inventory = session.inventory ?: return
        inventory.clear(); val values = vault.pages.firstOrNull().orEmpty()
        ui.contentSlots.forEachIndexed { index, slot -> inventory.setItem(slot, if (index < vault.slotCount) ItemStackSerialization.decode(values[index]) else GuildMenu.icon(GuildModule.settings.ui.lockedRowIcon, player, guild)) }
        ui.buttons.values.filter { it.enabled }.forEach { button ->
            val currentVault = LanguageModule.text(player, "guild.vaults.${if (session.officer) "officer" else "public"}")
            inventory.setItem(button.slot, GuildMenu.icon(button.icon, player, guild, "vault" to currentVault))
        }
    }

    private fun transfer(player: Player, session: Session, event: InventoryClickEvent) {
        val guild = GuildModule.guild(player) ?: return; val ui = GuildModule.settings.ui.vault
        val vault = if (session.officer) guild.officerVault else guild.publicVault; val contentIndex = ui.contentSlots.indexOf(event.rawSlot)
        val fromPlayer = event.clickedInventory == player.inventory && event.slot in 0..35
        val success = if (contentIndex >= 0 && contentIndex < vault.slotCount) withdraw(player, guild, session, contentIndex)
        else if (fromPlayer) deposit(player, guild, session, event.slot) else false
        play(player, if (fromPlayer) if (success) "deposit-success" else "deposit-failure" else if (success) "withdraw-success" else "withdraw-failure")
        if (!success) player.localized("guild.vault-no-space")
    }

    private fun withdraw(player: Player, guild: GuildSnapshot, session: Session, index: Int): Boolean {
        val vault = if (session.officer) guild.officerVault else guild.publicVault; val source = ItemStackSerialization.decode(vault.pages.first()[index]) ?: return false
        if (!canFit(player, source)) return false
        val updated = vault.withPage(0, vault.pages.first().toMutableList().also { it[index] = "" })
        if (!GuildModule.update(guild.id) { candidate ->
                if (session.officer) candidate.officerVault = updated else candidate.publicVault = updated
                GuildModule.record(candidate, player, GuildLogType.WITHDRAW, if (session.officer) GuildVaultKind.OFFICER else GuildVaultKind.PUBLIC, index, ItemStackSerialization.encode(source), source.amount)
            }) return false
        player.inventory.addItem(source); render(player, session); return true
    }

    private fun deposit(player: Player, guild: GuildSnapshot, session: Session, slot: Int): Boolean {
        val source = player.inventory.getItem(slot)?.clone()?.takeUnless { it.type.isAir } ?: return false
        val vault = if (session.officer) guild.officerVault else guild.publicVault; val values = vault.pages.first().map(ItemStackSerialization::decode).toMutableList()
        val targetIndex = put(values, source); if (targetIndex < 0) return false
        val updated = vault.withPage(0, values.map(ItemStackSerialization::encode))
        if (!GuildModule.update(guild.id) { candidate ->
                if (session.officer) candidate.officerVault = updated else candidate.publicVault = updated
                GuildModule.record(candidate, player, GuildLogType.DEPOSIT, if (session.officer) GuildVaultKind.OFFICER else GuildVaultKind.PUBLIC, targetIndex, ItemStackSerialization.encode(source), source.amount)
            }) return false
        player.inventory.setItem(slot, null); render(player, session); return true
    }

    private fun put(values: MutableList<ItemStack?>, source: ItemStack): Int {
        var remaining = source.amount; var first = -1
        values.forEachIndexed { index, target -> if (target != null && target.isSimilar(source)) { if (first < 0) first = index; remaining -= (target.maxStackSize - target.amount).coerceAtMost(remaining) } }
        values.forEachIndexed { index, target -> if (target == null || target.type.isAir) { if (first < 0) first = index; remaining -= source.maxStackSize } }
        if (remaining > 0) return -1
        var left = source.amount
        values.forEach { target -> if (target != null && target.isSimilar(source) && left > 0) { val move = (target.maxStackSize - target.amount).coerceAtMost(left); target.amount += move; left -= move } }
        values.indices.forEach { index -> if ((values[index] == null || values[index]!!.type.isAir) && left > 0) { val move = source.maxStackSize.coerceAtMost(left); values[index] = source.clone().also { it.amount = move }; left -= move } }
        return first
    }

    private fun canFit(player: Player, source: ItemStack): Boolean {
        var remaining = source.amount
        player.inventory.storageContents.forEach { target -> if (target != null && target.isSimilar(source)) remaining -= (target.maxStackSize - target.amount).coerceAtMost(remaining) }
        player.inventory.storageContents.forEach { target -> if (target == null || target.type.isAir) remaining -= source.maxStackSize }
        return remaining <= 0
    }

    private fun play(player: Player, key: String) { GuildModule.settings.ui.sounds[key]?.takeIf { it.enabled }?.let { player.playSound(player.location, it.sound, it.volume, it.pitch) } }
}

object GuildBannerMenu {
    private data class Draft(var baseColor: DyeColor, val patterns: MutableList<Pattern>)
    private data class Session(val draft: Draft, val token: UUID)
    private val sessions = ConcurrentHashMap<UUID, Session>()

    fun open(player: Player) {
        if (!GuildModule.active) return player.localized("guild.disabled")
        if (!GuildModule.can(player.uniqueId, GuildPermission.EDIT_GUILD)) return player.localized("guild.no-permission")
        val guild = GuildModule.guild(player) ?: return player.localized("guild.not-member")
        val existing = guild.banner.takeIf(String::isNotBlank)?.let(ItemStackSerialization::decode)
        val color = existing?.type?.name?.removeSuffix("_BANNER")?.let { runCatching { DyeColor.valueOf(it) }.getOrNull() } ?: GuildModule.settings.defaultBannerColor
        openEditor(player, Draft(color, (existing?.itemMeta as? BannerMeta)?.patterns?.take(6)?.toMutableList() ?: mutableListOf()))
    }

    private fun openEditor(player: Player, draft: Draft) {
        val guild = GuildModule.guild(player) ?: return; val ui = GuildModule.settings.ui.banner; val session = Session(draft, GuildMenu.track(player)); sessions[player.uniqueId] = session
        player.openMenu<Chest>(GuildMenu.title(player, ui.title, guild)) {
            rows(ui.rows); handLocked(true); onClick { it.isCancelled = true }
            ui.buttons["base-color"]?.takeIf { it.enabled }?.let { set(it.slot, GuildMenu.icon(it.icon, player, guild, "color" to colorName(player, draft.baseColor))) { GuildMenu.playButton(player, "base-color"); openBaseColors(player, draft) } }
            ui.buttons["preview"]?.takeIf { it.enabled }?.let { set(it.slot, preview(draft, player, guild)) }
            ui.buttons["confirm"]?.takeIf { it.enabled }?.let { set(it.slot, GuildMenu.icon(it.icon, player, guild)) { GuildMenu.playButton(player, "confirm"); if (GuildModule.setBanner(player, ItemStackSerialization.encode(rawBanner(draft))) == GuildResult.Success) { sessions.remove(player.uniqueId); player.localized("guild.banner-updated"); GuildMenu.open(player) } } }
            GuildModule.settings.ui.bannerLayerSlots.forEachIndexed { index, slot ->
                val item = if (index < draft.patterns.size) { val p = draft.patterns[index]; GuildMenu.icon(GuildModule.settings.ui.layerIcon, player, guild, "layer" to index + 1, "pattern" to patternName(player, p.pattern), "color" to colorName(player, p.color)) } else GuildMenu.icon(GuildModule.settings.ui.layerIcon, player, guild, "layer" to index + 1)
                if (index <= draft.patterns.size) set(slot, item) { openPatterns(player, draft, index) } else set(slot, item)
            }
            ui.buttons["cancel"]?.takeIf { it.enabled }?.let { set(it.slot, GuildMenu.icon(it.icon, player, guild)) { GuildMenu.playButton(player, "cancel"); sessions.remove(player.uniqueId); GuildMenu.open(player) } }
            onClose { if (sessions.remove(player.uniqueId, session)) GuildMenu.release(player, session.token) }
        }
    }

    private fun openBaseColors(player: Player, draft: Draft) {
        val guild = GuildModule.guild(player) ?: return; val ui = GuildModule.settings.ui.bannerColors; val session = Session(draft, GuildMenu.track(player)); sessions[player.uniqueId] = session
        player.openMenu<Chest>(GuildMenu.title(player, ui.title, guild)) { rows(ui.rows); handLocked(true); onClick { it.isCancelled = true }
            GuildBannerCatalog.colors.forEachIndexed { index, value -> set(ui.contentSlots[index], colorPreview(value, player, guild)) { draft.baseColor = value; openEditor(player, draft) } }
            ui.buttons["back"]?.takeIf { it.enabled }?.let { set(it.slot, GuildMenu.icon(it.icon, player, guild)) { GuildMenu.playButton(player, "back"); openEditor(player, draft) } }
            onClose { if (sessions.remove(player.uniqueId, session)) GuildMenu.release(player, session.token) }
        }
    }

    private fun openPatterns(player: Player, draft: Draft, layer: Int) {
        val guild = GuildModule.guild(player) ?: return; val ui = GuildModule.settings.ui.bannerPatterns; val session = Session(draft, GuildMenu.track(player)); sessions[player.uniqueId] = session
        player.openMenu<Chest>(GuildMenu.title(player, ui.title, guild, "layer" to layer + 1)) { rows(ui.rows); handLocked(true); onClick { it.isCancelled = true }
            GuildBannerCatalog.patterns.filter { it != PatternType.BASE }.take(ui.contentSlots.size).forEachIndexed { index, type -> set(ui.contentSlots[index], patternPreview(type, player, guild)) { openPatternColors(player, draft, layer, type) } }
            ui.buttons["clear"]?.takeIf { it.enabled && layer < draft.patterns.size }?.let { set(it.slot, GuildMenu.icon(it.icon, player, guild, "layer" to layer + 1)) { GuildMenu.playButton(player, "clear"); draft.patterns.removeAt(layer); openEditor(player, draft) } }
            ui.buttons["back"]?.takeIf { it.enabled }?.let { set(it.slot, GuildMenu.icon(it.icon, player, guild)) { GuildMenu.playButton(player, "back"); openEditor(player, draft) } }
            onClose { if (sessions.remove(player.uniqueId, session)) GuildMenu.release(player, session.token) }
        }
    }

    private fun openPatternColors(player: Player, draft: Draft, layer: Int, type: PatternType) {
        val guild = GuildModule.guild(player) ?: return; val ui = GuildModule.settings.ui.bannerPatternColors; val session = Session(draft, GuildMenu.track(player)); sessions[player.uniqueId] = session
        player.openMenu<Chest>(GuildMenu.title(player, ui.title, guild, "layer" to layer + 1)) { rows(ui.rows); handLocked(true); onClick { it.isCancelled = true }
            GuildBannerCatalog.colors.forEachIndexed { index, value -> set(ui.contentSlots[index], colorPreview(value, player, guild, patternColor = true)) { val pattern = Pattern(value, type); if (layer < draft.patterns.size) draft.patterns[layer] = pattern else if (draft.patterns.size < 6) draft.patterns += pattern; openEditor(player, draft) } }
            ui.buttons["back"]?.takeIf { it.enabled }?.let { set(it.slot, GuildMenu.icon(it.icon, player, guild)) { GuildMenu.playButton(player, "back"); openPatterns(player, draft, layer) } }
            onClose { if (sessions.remove(player.uniqueId, session)) GuildMenu.release(player, session.token) }
        }
    }

    private fun rawBanner(draft: Draft): ItemStack = ItemStack(Material.matchMaterial("${draft.baseColor.name}_BANNER") ?: Material.WHITE_BANNER).also { (it.itemMeta as? BannerMeta)?.let { meta -> meta.patterns = draft.patterns.take(6); ItemDisplayUtil.hideBannerData(meta); it.itemMeta = meta } }
    private fun preview(draft: Draft, player: Player, guild: GuildSnapshot): ItemStack {
        val icon = GuildModule.settings.ui.banner.button("preview").icon
        return GuildMenu.bannerIcon(rawBanner(draft), icon, player, guild)
    }

    private fun patternPreview(type: PatternType, player: Player, guild: GuildSnapshot): ItemStack {
        val preview = ItemStack(Material.WHITE_BANNER).also {
            (it.itemMeta as? BannerMeta)?.let { meta ->
                meta.patterns = listOf(Pattern(DyeColor.BLACK, type))
                ItemDisplayUtil.hideBannerData(meta)
                it.itemMeta = meta
            }
        }
        return GuildMenu.bannerIcon(preview, GuildModule.settings.ui.bannerPatternIcon, player, guild,
            "pattern" to patternName(player, type))
    }

    private fun colorPreview(color: DyeColor, player: Player, guild: GuildSnapshot, patternColor: Boolean = false): ItemStack {
        val preview = ItemStack(Material.matchMaterial("${color.name}_BANNER") ?: Material.WHITE_BANNER)
        val icon = if (patternColor) GuildModule.settings.ui.bannerPatternColorIcon else GuildModule.settings.ui.bannerColorIcon
        return GuildMenu.bannerIcon(preview, icon, player, guild, "color" to colorName(player, color))
    }
    private fun colorName(player: Player, color: DyeColor): String = LanguageModule.text(player, GuildBannerCatalog.colorLanguageKey(color))
    private fun patternName(player: Player, pattern: PatternType): String = LanguageModule.text(player, GuildBannerCatalog.patternLanguageKey(pattern))
}

object GuildLogMenu {
    fun open(player: Player) {
        if (!GuildModule.active) return player.localized("guild.disabled")
        val guild = GuildModule.guild(player) ?: return player.localized("guild.not-member"); val ui = GuildModule.settings.ui.logs; val token = GuildMenu.track(player)
        player.openMenu<Chest>(GuildMenu.title(player, ui.title, guild)) { rows(ui.rows); handLocked(true); onClick { it.isCancelled = true }
            guild.logs.asReversed().zip(ui.contentSlots).forEach { (log, slot) ->
                val icon = GuildModule.settings.ui.logIcons[iconKey(log)] ?: GuildModule.settings.ui.logIcons["default"] ?: return@forEach
                val itemName = log.item.takeIf(String::isNotBlank)?.let(ItemStackSerialization::decode)?.let { ItemViewRenderer.render(it, player).itemMeta?.displayName }.orEmpty()
                val rank = log.detail.takeIf(String::isNotBlank)
                    ?.let { LanguageModule.text(player, "guild.ranks.$it") }
                    .orEmpty()
                val vault = LanguageModule.text(player, "guild.vaults.${log.vault.name.lowercase()}")
                set(slot, GuildMenu.icon(icon, player, guild, "actor" to log.actorName, "target" to log.targetName,
                    "amount" to log.amount, "item" to itemName, "rank" to rank, "vault" to vault,
                    "slot" to ((log.slot ?: 0) + 1), "type" to log.type.name.lowercase()))
            }
            ui.buttons["back"]?.takeIf { it.enabled }?.let { set(it.slot, GuildMenu.icon(it.icon, player, guild)) { GuildMenu.playButton(player, "back"); GuildMenu.open(player) } }
            onClose { GuildMenu.release(player, token) }
        }
    }
    private fun iconKey(log: GuildLogEntry): String = when (log.type) {
        GuildLogType.DEPOSIT -> "vault-deposit-${log.vault.name.lowercase()}"
        GuildLogType.WITHDRAW -> "vault-withdraw-${log.vault.name.lowercase()}"
        else -> log.type.name.lowercase()
    }
}
