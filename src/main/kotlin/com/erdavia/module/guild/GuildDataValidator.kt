package com.erdavia.module.guild

import com.erdavia.module.vault.VaultSnapshot
import com.erdavia.util.ItemStackSerialization
import org.bukkit.inventory.meta.BannerMeta

/** Validates persisted and mutated guild state before it becomes observable. */
internal object GuildDataValidator {
    fun validate(guild: GuildSnapshot, settings: GuildSettings, validateBanner: Boolean = true) {
        require(guild.fullName.trim() == guild.fullName &&
            guild.fullName.length in settings.nameMinimumLength..settings.nameMaximumLength) {
            "Guild ${guild.id} has an invalid name."
        }
        require(guild.tag.matches(Regex("[A-Z]{${settings.tagMinimumLength},${settings.tagMaximumLength}}"))) {
            "Guild ${guild.id} has an invalid tag."
        }
        require(guild.level in 1..settings.maximumLevel) {
            "Guild ${guild.id} has invalid level ${guild.level}."
        }
        require(guild.experience >= 0L) { "Guild ${guild.id} has negative experience." }

        val level = settings.level(guild.level)
        require(guild.members.isNotEmpty() && guild.members.size <= level.maximumMembers) {
            "Guild ${guild.id} has an invalid member count."
        }
        require(guild.members.all { (id, member) ->
            member.playerId == id && member.lastKnownName.isNotBlank() && member.experienceShare in 0..100
        }) { "Guild ${guild.id} has invalid member records." }
        val owner = guild.members[guild.ownerId] ?: error("Guild ${guild.id} owner is not a member.")
        require(owner.rank == GuildRank.OWNER && guild.members.values.count { it.rank == GuildRank.OWNER } == 1) {
            "Guild ${guild.id} must have exactly one OWNER matching its owner id."
        }

        require(guild.invitations.all { it.createdAt > 0L && it.playerId !in guild.members }) {
            "Guild ${guild.id} has invalid invitation records."
        }
        require(guild.invitations.map(GuildInvitation::playerId).distinct().size == guild.invitations.size) {
            "Guild ${guild.id} contains duplicate invitations."
        }

        if (validateBanner && guild.banner.isNotBlank()) {
            val banner = ItemStackSerialization.decode(guild.banner)
                ?: error("Guild ${guild.id} has unreadable banner data.")
            val meta = banner.itemMeta as? BannerMeta
            require(banner.type.name.endsWith("_BANNER") && meta != null && meta.numberOfPatterns() in 0..6) {
                "Guild ${guild.id} has invalid banner data."
            }
        }

        validateVault(guild, guild.publicVault, level.publicVaultRows, "public", settings)
        validateVault(guild, guild.officerVault, level.officerVaultRows, "officer", settings)
        require(guild.logs.size <= settings.maximumLogs) { "Guild ${guild.id} exceeds its log limit." }
        require(guild.logs.all { log ->
            val vault = if (log.vault == GuildVaultKind.PUBLIC) guild.publicVault else guild.officerVault
            log.createdAt > 0L && log.actorName.isNotBlank() &&
                (log.type !in setOf(GuildLogType.DEPOSIT, GuildLogType.WITHDRAW) || (log.amount > 0 && log.item.isNotBlank())) &&
                (log.slot == null || log.slot in 0 until vault.slotCount)
        }) { "Guild ${guild.id} has invalid vault log records." }
    }

    private fun validateVault(
        guild: GuildSnapshot,
        vault: VaultSnapshot,
        levelMaximumRows: Int,
        name: String,
        settings: GuildSettings,
    ) {
        require(vault.slotCount in 9..settings.vaultMaximumRows * 9 && vault.slotCount % 9 == 0) {
            "Guild ${guild.id} has invalid $name vault capacity."
        }
        require(vault.pages.size == 1 && vault.pages.single().size == vault.slotCount) {
            "Guild ${guild.id} has malformed $name vault contents."
        }
        require(vault.slotCount / 9 <= levelMaximumRows) {
            "Guild ${guild.id} has more unlocked $name vault rows than its level permits."
        }
    }
}
