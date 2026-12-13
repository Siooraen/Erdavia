package com.erdavia.module.guild

import com.erdavia.module.vault.VaultSnapshot
import org.bukkit.configuration.file.YamlConfiguration
import java.io.File
import java.nio.file.Files
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.StandardCopyOption
import java.util.UUID

class GuildStorage(private val directory: File) {
    init { check(directory.exists() || directory.mkdirs()) { "Unable to create guild data directory." } }

    fun loadAll(): List<GuildSnapshot> = directory.listFiles().orEmpty()
        .filter { it.isFile && it.extension == "yml" }
        .sortedBy(File::getName)
        .map { file ->
            runCatching { load(file) }.getOrElse { cause ->
                throw IllegalStateException("Unable to load guild data '${file.absolutePath}': ${cause.message}", cause)
            }
        }

    fun save(guild: GuildSnapshot) {
        val target = File(directory, "${guild.id}.yml")
        val temporary = Files.createTempFile(directory.toPath(), ".guild-", ".tmp").toFile()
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
        try {
            yaml.save(temporary)
            try {
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }
        finally { temporary.delete() }
    }

    fun delete(id: UUID) {
        val file = File(directory, "$id.yml")
        check(!file.exists() || file.delete()) { "Unable to delete guild data '${file.absolutePath}'." }
    }

    private fun load(file: File): GuildSnapshot {
        val yaml = YamlConfiguration.loadConfiguration(file)
        require(yaml.getInt("schema-version") == 1) { "Unsupported guild schema in ${file.name}." }
        val id = UUID.fromString(yaml.getString("id") ?: file.nameWithoutExtension)
        require(file.nameWithoutExtension == id.toString()) { "Guild file name does not match its id." }
        val members = linkedMapOf<UUID, GuildMember>()
        yaml.getConfigurationSection("members")?.getKeys(false).orEmpty().forEach { raw ->
            val player = UUID.fromString(raw)
            members[player] = GuildMember(player, yaml.getString("members.$raw.name") ?: player.toString(),
                GuildRank.fromLevel(yaml.getInt("members.$raw.rank")), yaml.getInt("members.$raw.experience-share"))
        }
        val invitations = mutableListOf<GuildInvitation>()
        yaml.getConfigurationSection("invitations")?.getKeys(false).orEmpty().forEach { raw ->
            invitations += GuildInvitation(UUID.fromString(requiredString(yaml, "invitations.$raw.player")),
                UUID.fromString(requiredString(yaml, "invitations.$raw.invited-by")), yaml.getLong("invitations.$raw.created-at"),
                yaml.getBoolean("invitations.$raw.approved"))
        }
        val logs = mutableListOf<GuildLogEntry>()
        yaml.getConfigurationSection("logs")?.getKeys(false).orEmpty().forEach { raw ->
            logs += GuildLogEntry(
                yaml.getLong("logs.$raw.created-at"), UUID.fromString(requiredString(yaml, "logs.$raw.actor")),
                yaml.getString("logs.$raw.actor-name") ?: "",
                GuildLogType.valueOf(yaml.getString("logs.$raw.type") ?: error("Missing guild log type.")),
                GuildVaultKind.valueOf(yaml.getString("logs.$raw.vault") ?: error("Missing guild vault kind.")),
                yaml.getInt("logs.$raw.slot").takeIf { yaml.isInt("logs.$raw.slot") },
                yaml.getString("logs.$raw.item").orEmpty(), yaml.getInt("logs.$raw.amount"),
                yaml.getString("logs.$raw.target")?.let(UUID::fromString), yaml.getString("logs.$raw.target-name").orEmpty(),
                yaml.getString("logs.$raw.detail").orEmpty(),
            )
        }
        return GuildSnapshot(id, requiredString(yaml, "name"), requiredString(yaml, "tag"),
            yaml.getInt("level", 1), yaml.getLong("experience"), UUID.fromString(requiredString(yaml, "owner")), members, invitations,
            yaml.getString("banner").orEmpty(), yaml.getBoolean("approval-required"), readVault(yaml, "vault.public"), readVault(yaml, "vault.officer"), logs = logs)
    }

    private fun writeVault(yaml: YamlConfiguration, path: String, vault: VaultSnapshot) {
        yaml.set("$path.slots", vault.slotCount)
        yaml.set("$path.pages", vault.pages.map { page -> page.map { it } })
    }

    private fun readVault(yaml: YamlConfiguration, path: String): VaultSnapshot {
        require(yaml.isInt("$path.slots")) { "Missing guild vault capacity '$path.slots'." }
        val slots = yaml.getInt("$path.slots")
        val rawPages = yaml.getList("$path.pages") ?: error("Missing guild vault contents '$path.pages'.")
        val pages = rawPages.mapIndexed { index, page ->
            val values = page as? List<*> ?: error("Guild vault page '$path.pages.$index' is not a list.")
            values.map { value -> value as? String ?: error("Guild vault slot '$path.pages.$index' is not text.") }
        }
        return VaultSnapshot(slots, pages)
    }

    private fun requiredString(yaml: YamlConfiguration, path: String): String =
        yaml.getString(path)?.takeIf(String::isNotBlank) ?: error("Missing guild data '$path'.")
}
