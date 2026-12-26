package com.erdavia.module.guild

import com.erdavia.module.vault.VaultSnapshot
import java.util.UUID

enum class GuildRank(val level: Int) {
    MEMBER(0), RECRUIT(1), OFFICER(2), CAPTAIN(3), CHIEF(4), OWNER(5);

    companion object {
        fun fromLevel(level: Int): GuildRank = entries.firstOrNull { it.level == level }
            ?: error("Unsupported guild rank $level")
    }
}

data class GuildMember(
    val playerId: UUID,
    var lastKnownName: String,
    var rank: GuildRank = GuildRank.MEMBER,
    var experienceShare: Int = 0,
)

data class GuildInvitation(
    val playerId: UUID,
    val invitedBy: UUID,
    val createdAt: Long,
    var approved: Boolean = false,
)

enum class GuildVaultKind { PUBLIC, OFFICER }
enum class GuildLogType {
    CREATE, JOIN, LEAVE, KICK, RANK, TRANSFER, RENAME, RETAG, APPROVE,
    DEPOSIT, WITHDRAW, LEVEL_UP, BANNER,
}

data class GuildLogEntry(
    val createdAt: Long,
    val actorId: UUID,
    val actorName: String,
    val type: GuildLogType,
    val vault: GuildVaultKind,
    val slot: Int? = null,
    val item: String = "",
    val amount: Int = 0,
    val targetId: UUID? = null,
    val targetName: String = "",
    val detail: String = "",
)

data class GuildSnapshot(
    val id: UUID,
    var fullName: String,
    var tag: String,
    var level: Int = 1,
    var experience: Long = 0L,
    var ownerId: UUID,
    val members: MutableMap<UUID, GuildMember> = linkedMapOf(),
    val invitations: MutableList<GuildInvitation> = mutableListOf(),
    var banner: String = "",
    var approvalRequired: Boolean = false,
    var publicVault: VaultSnapshot = GuildVaultDefaults.empty(),
    var officerVault: VaultSnapshot = GuildVaultDefaults.empty(),
    val logs: MutableList<GuildLogEntry> = mutableListOf(),
)

object GuildVaultDefaults {
    fun empty(): VaultSnapshot = VaultSnapshot(9, listOf(List(9) { "" }))
}

fun GuildSnapshot.deepCopy(): GuildSnapshot = copy(
    members = members.mapValuesTo(linkedMapOf()) { (_, member) -> member.copy() },
    invitations = invitations.mapTo(mutableListOf()) { it.copy() },
    publicVault = publicVault.copy(pages = publicVault.pages.map(List<String>::toList)),
    officerVault = officerVault.copy(pages = officerVault.pages.map(List<String>::toList)),
    logs = logs.toMutableList(),
)
