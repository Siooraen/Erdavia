package com.erdavia.module.guild

import com.erdavia.module.vault.VaultSnapshot
import com.erdavia.util.YamlFiles
import org.bukkit.configuration.file.YamlConfiguration
import java.io.File
import java.util.UUID

class GuildStorage(private val directory: File) {
    init {
        check(directory.isDirectory || directory.mkdirs()) { "Unable to create guild directory '$directory'." }
    }

    fun loadAll(): List<GuildSnapshot> = checkNotNull(directory.listFiles()) {
        "Cannot list guild files in '$directory'."
    }
        .filter { it.isFile && it.extension == "yml" }
        .sortedBy(File::getName)
        .map { file ->
            runCatching { load(file) }.getOrElse { cause ->
                throw IllegalStateException("Unable to load guild data '${file.absolutePath}': ${cause.message}", cause)
            }
        }

    fun save(guild: GuildSnapshot) {
        val target = File(directory, "${guild.id}.yml")
        val yaml = YamlConfiguration()
        yaml.set("schema-version", 1)
        yaml.set("id", guild.id.toString())
        yaml.set("name", guild.fullName)
        yaml.set("tag", guild.tag)
        yaml.set("level", guild.level)
        yaml.set("experience", guild.experience)
        yaml.set("owner", guild.ownerId.toString())
        yaml.set("approval-required", guild.approvalRequired)
        yaml.set("banner", guild.banner)
        guild.members.forEach { (id, member) ->
            val path = "members.$id"
            yaml.set("$path.name", member.lastKnownName)
            yaml.set("$path.rank", member.rank.level)
            yaml.set("$path.experience-share", member.experienceShare)
        }
        guild.invitations.forEachIndexed { index, invitation ->
            val path = "invitations.$index"
            yaml.set("$path.player", invitation.playerId.toString())
            yaml.set("$path.invited-by", invitation.invitedBy.toString())
            yaml.set("$path.created-at", invitation.createdAt)
            yaml.set("$path.approved", invitation.approved)
        }
        writeVault(yaml, "vault.public", guild.publicVault)
        writeVault(yaml, "vault.officer", guild.officerVault)
        guild.logs.forEachIndexed { index, log ->
            val path = "logs.$index"
            yaml.set("$path.created-at", log.createdAt)
            yaml.set("$path.actor", log.actorId.toString())
            yaml.set("$path.actor-name", log.actorName)
            yaml.set("$path.type", log.type.name)
            yaml.set("$path.vault", log.vault.name)
            yaml.set("$path.slot", log.slot)
            yaml.set("$path.item", log.item)
            yaml.set("$path.amount", log.amount)
            yaml.set("$path.target", log.targetId?.toString())
            yaml.set("$path.target-name", log.targetName)
            yaml.set("$path.detail", log.detail)
        }
        YamlFiles.write(target, yaml)
    }

    fun delete(id: UUID) {
        val file = File(directory, "$id.yml")
        check(!file.exists() || file.delete()) { "Unable to delete guild data '${file.absolutePath}'." }
    }

    private fun load(file: File): GuildSnapshot {
        val yaml = YamlFiles.read(file)
        require(YamlFiles.requiredInt(yaml, "schema-version") == 1) { "Unsupported guild schema in ${file.name}." }
        val id = UUID.fromString(YamlFiles.requiredString(yaml, "id"))
        require(file.nameWithoutExtension == id.toString()) { "Guild file name does not match its id." }
        val members = linkedMapOf<UUID, GuildMember>()
        for (raw in keys(yaml, "members")) {
            val playerId = UUID.fromString(raw)
            val path = "members.$raw"
            val member = GuildMember(
                playerId = playerId,
                lastKnownName = YamlFiles.requiredString(yaml, "$path.name"),
                rank = GuildRank.fromLevel(YamlFiles.requiredInt(yaml, "$path.rank")),
                experienceShare = YamlFiles.requiredInt(yaml, "$path.experience-share"),
            )
            require(members.put(playerId, member) == null) { "Duplicate member '$playerId'." }
        }
        val invitations = keys(yaml, "invitations").mapTo(mutableListOf()) { index ->
            val path = "invitations.$index"
            GuildInvitation(
                playerId = UUID.fromString(YamlFiles.requiredString(yaml, "$path.player")),
                invitedBy = UUID.fromString(YamlFiles.requiredString(yaml, "$path.invited-by")),
                createdAt = YamlFiles.requiredLong(yaml, "$path.created-at"),
                approved = YamlFiles.requiredBoolean(yaml, "$path.approved"),
            )
        }
        return GuildSnapshot(
            id = id,
            fullName = YamlFiles.requiredString(yaml, "name"),
            tag = YamlFiles.requiredString(yaml, "tag"),
            level = YamlFiles.requiredInt(yaml, "level"),
            experience = YamlFiles.requiredLong(yaml, "experience"),
            ownerId = UUID.fromString(YamlFiles.requiredString(yaml, "owner")),
            members = members,
            invitations = invitations,
            banner = YamlFiles.requiredString(yaml, "banner"),
            approvalRequired = YamlFiles.requiredBoolean(yaml, "approval-required"),
            publicVault = readVault(yaml, "vault.public"),
            officerVault = readVault(yaml, "vault.officer"),
            logs = keys(yaml, "logs").mapTo(mutableListOf()) { readLog(yaml, "logs.$it") },
        )
    }

    // Empty lists of invitations and logs have no section in the schema 1 writer.
    private fun keys(yaml: YamlConfiguration, path: String): Set<String> {
        if (!yaml.contains(path)) return emptySet()
        return yaml.getConfigurationSection(path)?.getKeys(false) ?: error("'$path' must be a section.")
    }

    private fun readLog(yaml: YamlConfiguration, path: String) = GuildLogEntry(
        createdAt = YamlFiles.requiredLong(yaml, "$path.created-at"),
        actorId = UUID.fromString(YamlFiles.requiredString(yaml, "$path.actor")),
        actorName = YamlFiles.requiredString(yaml, "$path.actor-name"),
        type = GuildLogType.valueOf(YamlFiles.requiredString(yaml, "$path.type")),
        vault = GuildVaultKind.valueOf(YamlFiles.requiredString(yaml, "$path.vault")),
        slot = if (yaml.contains("$path.slot")) YamlFiles.requiredInt(yaml, "$path.slot") else null,
        item = YamlFiles.requiredString(yaml, "$path.item"),
        amount = YamlFiles.requiredInt(yaml, "$path.amount"),
        targetId = if (yaml.contains("$path.target")) UUID.fromString(YamlFiles.requiredString(yaml, "$path.target")) else null,
        targetName = YamlFiles.requiredString(yaml, "$path.target-name"),
        detail = YamlFiles.requiredString(yaml, "$path.detail"),
    )

    private fun writeVault(yaml: YamlConfiguration, path: String, vault: VaultSnapshot) {
        yaml.set("$path.slots", vault.slotCount)
        yaml.set("$path.pages", vault.pages)
    }

    private fun readVault(yaml: YamlConfiguration, path: String): VaultSnapshot {
        val slots = YamlFiles.requiredInt(yaml, "$path.slots")
        val rawPages = yaml.getList("$path.pages") ?: error("Missing guild vault contents '$path.pages'.")
        val pages = rawPages.mapIndexed { index, page ->
            val values = page as? List<*> ?: error("Guild vault page '$path.pages.$index' is not a list.")
            values.map { value -> value as? String ?: error("Guild vault slot '$path.pages.$index' is not text.") }
        }
        return VaultSnapshot(slots, pages)
    }
}
