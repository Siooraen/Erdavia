package com.erdavia.module.guild

import com.erdavia.core.module.ErdaviaModule
import com.erdavia.module.language.LanguageModule
import com.erdavia.module.player.AccountDirectory
import com.erdavia.module.player.PlayerModule
import com.erdavia.util.CommandUtil.localized
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.player.PlayerExpChangeEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import taboolib.common.platform.event.EventPriority
import taboolib.common.platform.event.SubscribeEvent
import taboolib.common.platform.function.getDataFolder
import taboolib.common.platform.function.warning
import taboolib.module.configuration.Config
import taboolib.module.configuration.Configuration
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object GuildModule : ErdaviaModule {
    override val id = "guild"

    @Config("guild.yml") lateinit var config: Configuration
        private set

    lateinit var settings: GuildSettings
        private set
    private lateinit var storage: GuildStorage
    private val guilds = ConcurrentHashMap<UUID, GuildSnapshot>()
    private val playerGuilds = ConcurrentHashMap<UUID, UUID>()
    var active = false
        private set

    override fun enable() {
        settings = GuildSettings.from(config)
        validateDynamicLanguageKeys()
        storage = GuildStorage(File(getDataFolder(), "guilds"))
        guilds.clear()
        playerGuilds.clear()
        val names = mutableSetOf<String>()
        val tags = mutableSetOf<String>()
        storage.loadAll().forEach { guild ->
            GuildDataValidator.validate(guild, settings)
            require(names.add(guild.fullName.lowercase(Locale.ROOT))) { "Duplicate guild name '${guild.fullName}'." }
            require(tags.add(guild.tag.lowercase(Locale.ROOT))) { "Duplicate guild tag '${guild.tag}'." }
            val duplicateMember = guild.members.keys.firstOrNull(playerGuilds::containsKey)
            require(duplicateMember == null) { "Player $duplicateMember belongs to multiple guilds." }
            guilds[guild.id] = guild
            guild.members.keys.forEach { playerGuilds[it] = guild.id }
        }
        active = settings.enabled
    }

    override fun reload() {
        config.reload()
        val candidate = GuildSettings.from(config)
        validateDynamicLanguageKeys()
        guilds.values.forEach { GuildDataValidator.validate(it, candidate) }
        settings = candidate
        active = candidate.enabled
        GuildMenu.closeAll()
    }

    override fun disable() {
        active = false
        GuildMenu.closeAll()
        // Successful mutations have already been persisted. Never overwrite files on shutdown.
        guilds.clear()
        playerGuilds.clear()
    }

    fun guild(playerId: UUID): GuildSnapshot? = playerGuilds[playerId]?.let(guilds::get)
    fun guild(player: Player): GuildSnapshot? = guild(player.uniqueId)
    fun rank(playerId: UUID): GuildRank? = guild(playerId)?.members?.get(playerId)?.rank
    fun resolveGuild(value: String): UUID? {
        val input = value.trim()
        runCatching { UUID.fromString(input) }.getOrNull()?.takeIf(guilds::containsKey)?.let { return it }
        return guilds.values.firstOrNull { it.tag.equals(input, true) || it.fullName.equals(input, true) }?.id
    }
    fun resolvePlayer(name: String): UUID? = AccountDirectory.resolve(name)

    fun create(player: Player, fullName: String, rawTag: String): GuildResult {
        if (!active) return GuildResult.Disabled
        if (guild(player) != null) return GuildResult.AlreadyMember
        val name = fullName.trim()
        val tag = rawTag.trim().uppercase(Locale.ROOT)
        if (name.length !in settings.nameMinimumLength..settings.nameMaximumLength) return GuildResult.InvalidName
        if (!settings.validTag(tag)) return GuildResult.InvalidTag
        if (guilds.values.any { it.fullName.equals(name, true) }) return GuildResult.NameTaken
        if (guilds.values.any { it.tag.equals(tag, true) }) return GuildResult.TagTaken
        val id = UUID.randomUUID()
        val snapshot = GuildSnapshot(id, name, tag, ownerId = player.uniqueId,
            members = linkedMapOf(player.uniqueId to GuildMember(player.uniqueId, player.name, GuildRank.OWNER)),
            publicVault = GuildVaultDefaults.empty(), officerVault = GuildVaultDefaults.empty())
        resizeVault(snapshot, officer = false)
        resizeVault(snapshot, officer = true)
        snapshot.logs += GuildLogEntry(System.currentTimeMillis(), player.uniqueId, player.name, GuildLogType.CREATE,
            GuildVaultKind.PUBLIC, targetId = player.uniqueId, targetName = player.name)
        if (runCatching { storage.save(snapshot) }.isFailure) return GuildResult.StorageFailure
        guilds[id] = snapshot
        playerGuilds[player.uniqueId] = id
        return GuildResult.Success
    }

    fun invite(sender: Player, targetId: UUID): GuildResult {
        if (!active) return GuildResult.Disabled
        val guild = guild(sender) ?: return GuildResult.NotMember
        if (!guild.members.containsKey(sender.uniqueId)) return GuildResult.NotMember
        if (!can(sender.uniqueId, GuildPermission.INVITE)) return GuildResult.NoPermission
        if (playerGuilds.containsKey(targetId)) return GuildResult.AlreadyMember
        if (guild.members.size >= settings.level(guild.level).maximumMembers) return GuildResult.MemberLimit
        val now = System.currentTimeMillis()
        if (guild.invitations.any { it.playerId == targetId && it.createdAt + settings.invitationLifetimeMillis > now }) return GuildResult.InvitationExists
        if (!update(guild.id) { candidate ->
                candidate.invitations.removeIf { it.createdAt + settings.invitationLifetimeMillis <= now }
                candidate.invitations += GuildInvitation(targetId, sender.uniqueId, now, approved = !candidate.approvalRequired)
            }) return GuildResult.StorageFailure
        Bukkit.getPlayer(targetId)?.localized(
            if (guild.approvalRequired) "guild.invited-approval" else "guild.invited",
            "guild" to guild.fullName,
            "id" to guild.tag,
        )
        return GuildResult.Success
    }

    fun accept(player: Player, guildId: UUID): GuildResult {
        if (!active) return GuildResult.Disabled
        if (guild(player) != null) return GuildResult.AlreadyMember
        val guild = guilds[guildId] ?: return GuildResult.GuildMissing
        val now = System.currentTimeMillis()
        if (guild.invitations.any { it.playerId == player.uniqueId && !it.approved && it.createdAt + settings.invitationLifetimeMillis > now }) {
            return GuildResult.ApprovalPending
        }
        if (guild.invitations.none {
                it.playerId == player.uniqueId && it.approved && it.createdAt + settings.invitationLifetimeMillis > now
            }) return GuildResult.InvitationMissing
        if (guild.members.size >= settings.level(guild.level).maximumMembers) return GuildResult.MemberLimit
        val result = updateResult(guild.id) { candidate ->
            candidate.invitations.removeIf { it.playerId == player.uniqueId || it.createdAt + settings.invitationLifetimeMillis <= now }
            candidate.members[player.uniqueId] = GuildMember(player.uniqueId, player.name)
            record(candidate, player, GuildLogType.JOIN, targetId = player.uniqueId, targetName = player.name)
        }
        if (result == GuildResult.Success) player.localized("guild.joined", "guild" to guild.fullName)
        return result
    }

    fun leave(player: Player): GuildResult {
        if (!active) return GuildResult.Disabled
        val guild = guild(player) ?: return GuildResult.NotMember
        if (guild.ownerId == player.uniqueId) return GuildResult.OwnerCannotLeave
        val result = updateResult(guild.id) { candidate ->
            candidate.members.remove(player.uniqueId)
            record(candidate, player, GuildLogType.LEAVE, targetId = player.uniqueId, targetName = player.name)
        }
        if (result == GuildResult.Success) GuildMenu.close(player.uniqueId)
        return result
    }

    fun kick(actor: Player, targetId: UUID): GuildResult {
        if (!active) return GuildResult.Disabled
        val guild = guild(actor) ?: return GuildResult.NotMember
        val actorRank = guild.members[actor.uniqueId]?.rank ?: GuildRank.MEMBER
        val target = guild.members[targetId] ?: return GuildResult.TargetMissing
        if (!can(actor.uniqueId, GuildPermission.KICK)) return GuildResult.NoPermission
        if (target.rank.level >= actorRank.level || targetId == guild.ownerId) return GuildResult.NoPermission
        if (!update(guild.id) { candidate ->
                candidate.members.remove(targetId)
                record(candidate, actor, GuildLogType.KICK, targetId = targetId, targetName = target.lastKnownName)
            }) return GuildResult.StorageFailure
        GuildMenu.close(targetId)
        Bukkit.getPlayer(targetId)?.localized("guild.kicked", "guild" to guild.fullName)
        return GuildResult.Success
    }

    fun setRank(actor: Player, targetId: UUID, rank: GuildRank): GuildResult {
        if (!active) return GuildResult.Disabled
        val guild = guild(actor) ?: return GuildResult.NotMember
        if (!can(actor.uniqueId, GuildPermission.MANAGE_MEMBERS)) return GuildResult.NoPermission
        val actorRank = guild.members[actor.uniqueId]?.rank ?: return GuildResult.NotMember
        val target = guild.members[targetId] ?: return GuildResult.TargetMissing
        if (targetId == guild.ownerId || rank == GuildRank.OWNER) return GuildResult.NoPermission
        if (target.rank.level >= actorRank.level || rank.level >= actorRank.level) return GuildResult.NoPermission
        val result = updateResult(guild.id) { candidate ->
            candidate.members.getValue(targetId).rank = rank
            record(candidate, actor, GuildLogType.RANK, targetId = targetId, targetName = target.lastKnownName, detail = rank.name.lowercase())
        }
        if (result == GuildResult.Success && rank.level < GuildRank.CHIEF.level) GuildMenu.close(targetId)
        return result
    }

    fun transfer(actor: Player, targetId: UUID): GuildResult {
        if (!active) return GuildResult.Disabled
        val guild = guild(actor) ?: return GuildResult.NotMember
        if (guild.ownerId != actor.uniqueId) return GuildResult.NoPermission
        if (targetId == actor.uniqueId) return GuildResult.NoPermission
        val target = guild.members[targetId] ?: return GuildResult.TargetMissing
        return updateResult(guild.id) { candidate ->
            candidate.members.getValue(actor.uniqueId).rank = GuildRank.CHIEF
            candidate.members.getValue(targetId).rank = GuildRank.OWNER
            candidate.ownerId = targetId
            record(candidate, actor, GuildLogType.TRANSFER, targetId = targetId, targetName = target.lastKnownName)
        }
    }

    fun disband(actor: Player): GuildResult {
        if (!active) return GuildResult.Disabled
        val guild = guild(actor) ?: return GuildResult.NotMember
        if (guild.ownerId != actor.uniqueId) return GuildResult.NoPermission
        if (runCatching { storage.delete(guild.id) }.isFailure) return GuildResult.StorageFailure
        guild.members.keys.forEach(GuildMenu::close)
        guild.members.keys.forEach { playerGuilds.remove(it, guild.id) }
        guilds.remove(guild.id)
        return GuildResult.Success
    }

    fun setExperienceShare(player: Player, percentage: Int): GuildResult {
        if (!active) return GuildResult.Disabled
        if (percentage !in 0..100) return GuildResult.InvalidPercentage
        val guild = guild(player) ?: return GuildResult.NotMember
        return updateResult(guild.id) { candidate -> candidate.members.getValue(player.uniqueId).experienceShare = percentage }
    }

    fun approveInvitation(actor: Player, targetId: UUID): GuildResult {
        if (!active) return GuildResult.Disabled
        val guild = guild(actor) ?: return GuildResult.NotMember
        if (!can(actor.uniqueId, GuildPermission.MANAGE_MEMBERS)) return GuildResult.NoPermission
        if (playerGuilds.containsKey(targetId)) return GuildResult.AlreadyMember
        val now = System.currentTimeMillis()
        if (guild.invitations.none { it.playerId == targetId && it.createdAt + settings.invitationLifetimeMillis > now }) return GuildResult.InvitationMissing
        if (guild.members.size >= settings.level(guild.level).maximumMembers) return GuildResult.MemberLimit
        val targetName = AccountDirectory.name(targetId)
        val result = updateResult(guild.id) { candidate ->
            candidate.invitations.removeIf { it.createdAt + settings.invitationLifetimeMillis <= now }
            candidate.invitations.first { it.playerId == targetId }.approved = true
            record(candidate, actor, GuildLogType.APPROVE, targetId = targetId, targetName = targetName)
        }
        if (result == GuildResult.Success) Bukkit.getPlayer(targetId)?.localized("guild.invitation-approved", "guild" to guild.fullName, "id" to guild.tag)
        return result
    }

    fun denyInvitation(actor: Player, targetId: UUID): GuildResult {
        if (!active) return GuildResult.Disabled
        val guild = guild(actor) ?: return GuildResult.NotMember
        if (!can(actor.uniqueId, GuildPermission.MANAGE_MEMBERS)) return GuildResult.NoPermission
        if (guild.invitations.none { it.playerId == targetId }) return GuildResult.InvitationMissing
        return updateResult(guild.id) { candidate -> candidate.invitations.removeIf { it.playerId == targetId } }
    }

    fun setApproval(actor: Player, enabled: Boolean): GuildResult {
        if (!active) return GuildResult.Disabled
        val guild = guild(actor) ?: return GuildResult.NotMember
        if (!can(actor.uniqueId, GuildPermission.EDIT_GUILD)) return GuildResult.NoPermission
        return updateResult(guild.id) { candidate ->
            candidate.approvalRequired = enabled
            if (!enabled) candidate.invitations.forEach { it.approved = true }
        }
    }

    fun rename(actor: Player, fullName: String): GuildResult {
        if (!active) return GuildResult.Disabled
        val guild = guild(actor) ?: return GuildResult.NotMember
        if (!can(actor.uniqueId, GuildPermission.EDIT_GUILD)) return GuildResult.NoPermission
        val name = fullName.trim()
        if (name.length !in settings.nameMinimumLength..settings.nameMaximumLength) return GuildResult.InvalidName
        if (guilds.values.any { it.id != guild.id && it.fullName.equals(name, true) }) return GuildResult.NameTaken
        return updateResult(guild.id) { candidate ->
            candidate.fullName = name
            record(candidate, actor, GuildLogType.RENAME, targetId = guild.id, targetName = name)
        }
    }

    fun retag(actor: Player, rawTag: String): GuildResult {
        if (!active) return GuildResult.Disabled
        val guild = guild(actor) ?: return GuildResult.NotMember
        if (!can(actor.uniqueId, GuildPermission.EDIT_GUILD)) return GuildResult.NoPermission
        val tag = rawTag.trim().uppercase(Locale.ROOT)
        if (!settings.validTag(tag)) return GuildResult.InvalidTag
        if (guilds.values.any { it.id != guild.id && it.tag.equals(tag, true) }) return GuildResult.TagTaken
        return updateResult(guild.id) { candidate ->
            candidate.tag = tag
            record(candidate, actor, GuildLogType.RETAG, targetId = guild.id, targetName = tag)
        }
    }

    fun addExperience(player: Player, amount: Long) {
        if (amount <= 0L) return
        val guild = guild(player) ?: return
        val member = guild.members[player.uniqueId] ?: return
        val share = amount / 100L * member.experienceShare + amount % 100L * member.experienceShare / 100L
        if (share <= 0L) return
        update(guild.id) { candidate ->
            val oldLevel = candidate.level
            candidate.experience = Math.addExact(candidate.experience, share)
            while (candidate.level < settings.maximumLevel && candidate.experience >= settings.level(candidate.level).experiencePerLevel) {
                candidate.experience -= settings.level(candidate.level).experiencePerLevel
                candidate.level++
            }
            if (candidate.level > oldLevel) {
                resizeVault(candidate, officer = false)
                resizeVault(candidate, officer = true)
                record(candidate, player, GuildLogType.LEVEL_UP, targetId = guild.id, targetName = candidate.level.toString())
            }
        }
    }

    fun can(playerId: UUID, permission: GuildPermission): Boolean {
        val rank = rank(playerId) ?: return false
        val minimum = when (permission) {
            GuildPermission.INVITE -> GuildRank.MEMBER
            GuildPermission.KICK -> GuildRank.CAPTAIN
            GuildPermission.MANAGE_MEMBERS -> GuildRank.CHIEF
            GuildPermission.EDIT_GUILD -> GuildRank.CHIEF
            GuildPermission.VAULT_OFFICER -> GuildRank.CHIEF
        }
        return rank.level >= minimum.level
    }

    fun setBanner(player: Player, encoded: String): GuildResult {
        if (!active) return GuildResult.Disabled
        val guild = guild(player) ?: return GuildResult.NotMember
        if (!can(player.uniqueId, GuildPermission.EDIT_GUILD)) return GuildResult.NoPermission
        return updateResult(guild.id) { candidate ->
            candidate.banner = encoded
            record(candidate, player, GuildLogType.BANNER, targetId = guild.id, targetName = candidate.fullName)
        }
    }

    private fun update(guildId: UUID, mutation: (GuildSnapshot) -> Unit): Boolean = try {
        commit(guildId, mutation)
        true
    } catch (error: Exception) {
        warning(LanguageModule.defaultText("logs.guild-save-failed", "guild" to guildId, "error" to error.message))
        false
    }

    /** A caller coordinating the player inventory must receive the original storage failure. */
    @Synchronized
    internal fun commit(guildId: UUID, mutation: (GuildSnapshot) -> Unit) {
        val current = checkNotNull(guilds[guildId]) { "Guild '$guildId' no longer exists." }
        val candidate = current.deepCopy()
        mutation(candidate)
        while (candidate.logs.size > settings.maximumLogs) candidate.logs.removeAt(0)
        GuildDataValidator.validate(candidate, settings, validateBanner = candidate.banner != current.banner)
        storage.save(candidate)
        guilds[guildId] = candidate
        if (current.members.keys != candidate.members.keys) {
            (current.members.keys - candidate.members.keys).forEach { playerGuilds.remove(it, guildId) }
            (candidate.members.keys - current.members.keys).forEach { playerGuilds[it] = guildId }
        }
        if (current.publicVault != candidate.publicVault || current.officerVault != candidate.officerVault) {
            // A view error cannot undo a successful transfer. A stale view is checked again on click.
            runCatching { GuildVaultMenu.refresh(guildId) }.onFailure { warning(it.stackTraceToString()) }
        }
    }

    private fun updateResult(guildId: UUID, mutation: (GuildSnapshot) -> Unit): GuildResult =
        if (update(guildId, mutation)) GuildResult.Success else GuildResult.StorageFailure

    private fun validateDynamicLanguageKeys() {
        val keys = buildList {
            GuildRank.entries.forEach { add("guild.ranks.${it.name.lowercase()}") }
            GuildBannerCatalog.colors.forEach { add(GuildBannerCatalog.colorLanguageKey(it)) }
            GuildBannerCatalog.patterns.forEach { add(GuildBannerCatalog.patternLanguageKey(it)) }
            addAll(listOf("guild.operations.deposit", "guild.operations.withdraw", "guild.vaults.public", "guild.vaults.officer"))
        }
        LanguageModule.requireKeys(keys)
    }

    internal fun record(
        guild: GuildSnapshot,
        actor: Player,
        type: GuildLogType,
        vault: GuildVaultKind = GuildVaultKind.PUBLIC,
        slot: Int? = null,
        item: String = "",
        amount: Int = 0,
        targetId: UUID? = null,
        targetName: String = "",
        detail: String = "",
    ) {
        guild.logs += GuildLogEntry(System.currentTimeMillis(), actor.uniqueId, actor.name, type, vault, slot, item, amount, targetId, targetName, detail)
        while (guild.logs.size > settings.maximumLogs) guild.logs.removeAt(0)
    }

    private fun resizeVault(guild: GuildSnapshot, officer: Boolean) {
        val current = if (officer) guild.officerVault else guild.publicVault
        val maximum = (if (officer) settings.level(guild.level).officerVaultRows else settings.level(guild.level).publicVaultRows)
            .coerceAtMost(settings.vaultMaximumRows)
        if (current.slotCount / 9 < maximum) {
            val resized = current.resized(maximum * 9)
            if (officer) guild.officerVault = resized else guild.publicVault = resized
        }
    }

    // Level claims vanilla experience at NORMAL and clears the event amount.
    @SubscribeEvent(priority = EventPriority.LOW)
    fun onExperience(event: PlayerExpChangeEvent) {
        if (active && event.amount > 0 && PlayerModule.getOrNull(event.player) != null) addExperience(event.player, event.amount.toLong())
    }

    @SubscribeEvent
    fun onQuit(event: PlayerQuitEvent) {
        updateKnownName(event.player)
    }

    @SubscribeEvent
    fun onJoin(event: PlayerJoinEvent) {
        updateKnownName(event.player)
        notifyInvitations(event.player)
    }

    private fun updateKnownName(player: Player) {
        val guild = guild(player) ?: return
        if (guild.members[player.uniqueId]?.lastKnownName == player.name) return
        update(guild.id) { it.members[player.uniqueId]?.lastKnownName = player.name }
    }

    private fun notifyInvitations(player: Player) {
        if (guild(player) != null) return
        val now = System.currentTimeMillis()
        guilds.values.forEach { guild ->
            guild.invitations.firstOrNull { it.playerId == player.uniqueId && it.createdAt + settings.invitationLifetimeMillis > now }
                ?.let { invitation ->
                    player.localized(
                        if (invitation.approved) "guild.invited" else "guild.invited-approval",
                        "guild" to guild.fullName,
                        "id" to guild.tag,
                    )
                }
        }
    }
}

enum class GuildPermission { INVITE, KICK, MANAGE_MEMBERS, EDIT_GUILD, VAULT_OFFICER }

sealed interface GuildResult {
    data object Success : GuildResult
    data object Disabled : GuildResult
    data object AlreadyMember : GuildResult
    data object NotMember : GuildResult
    data object InvalidName : GuildResult
    data object InvalidTag : GuildResult
    data object NameTaken : GuildResult
    data object TagTaken : GuildResult
    data object NoPermission : GuildResult
    data object GuildMissing : GuildResult
    data object InvitationMissing : GuildResult
    data object InvitationExists : GuildResult
    data object MemberLimit : GuildResult
    data object OwnerCannotLeave : GuildResult
    data object TargetMissing : GuildResult
    data object InvalidPercentage : GuildResult
    data object InvalidRank : GuildResult
    data object InvalidBoolean : GuildResult
    data object StorageFailure : GuildResult
    data object ApprovalPending : GuildResult
}
