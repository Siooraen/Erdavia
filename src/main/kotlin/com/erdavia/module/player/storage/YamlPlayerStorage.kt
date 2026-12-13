package com.erdavia.module.player.storage

import com.erdavia.module.player.Player
import com.erdavia.module.player.PlayerClass
import com.erdavia.module.player.PlayerInventorySnapshot
import com.erdavia.module.player.PlayerProfileSnapshot
import com.erdavia.module.player.PlayerSnapshot
import com.erdavia.module.player.RecycledProfileSnapshot
import com.erdavia.module.vault.VaultSnapshot
import org.bukkit.configuration.file.YamlConfiguration
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

class YamlPlayerStorage(private val directory: File) : PlayerStorage {

    private val locks = Array(64) { Any() }

    init {
        check(directory.exists() || directory.mkdirs()) {
            "Unable to create player data directory: ${directory.absolutePath}"
        }
    }

    override fun load(uniqueId: UUID): Player? = synchronized(lockFor(uniqueId)) {
        val file = fileOf(uniqueId)
        if (!file.isFile) return@synchronized null
        val yaml = YamlConfiguration().apply { load(file) }
        val schemaVersion = requiredInt(yaml, "schema-version")
        require(schemaVersion == SCHEMA_VERSION) {
            "Player file ${file.name} has unsupported schema $schemaVersion; expected $SCHEMA_VERSION."
        }
        val storedUniqueId = runCatching { UUID.fromString(requiredString(yaml, "uuid")) }
            .getOrElse { error("Player file ${file.name} contains an invalid UUID.") }
        require(storedUniqueId == uniqueId) { "Player file UUID does not match its filename: ${file.name}" }
        val profilesSection = yaml.getConfigurationSection("profiles")
            ?: error("Player data path 'profiles' must be a section.")
        val profiles = profilesSection.getKeys(false).map { rawId ->
            val id = Player.normalizeProfileId(rawId)
            readProfile(yaml, "profiles.$rawId", id)
        }
        val trashSection = yaml.getConfigurationSection("trash")
            ?: error("Player data path 'trash' must be a section.")
        val trash = trashSection.getKeys(false).map { rawId ->
            val id = Player.normalizeProfileId(rawId)
            RecycledProfileSnapshot(
                readProfile(yaml, "trash.$rawId.profile", id),
                requiredLong(yaml, "trash.$rawId.expires-at"),
            )
        }
        Player.from(
            PlayerSnapshot(
                uniqueId = storedUniqueId,
                name = requiredString(yaml, "last-known-name"),
                badges = requiredStringList(yaml, "badges").toSet(),
                language = requiredString(yaml, "language"),
                currency = requiredLong(yaml, "currency").also { require(it >= 0L) },
                activeProfileId = requiredString(yaml, "active-profile"),
                profiles = profiles,
                sharedVault = readVault(yaml, "shared-vault"),
                trash = trash,
            ),
        )
    }

    override fun accountIds(): List<UUID> = directory.listFiles().orEmpty()
        .filter { it.isFile && it.extension == "yml" }
        .map { UUID.fromString(it.nameWithoutExtension) }

    private fun readProfile(yaml: YamlConfiguration, path: String, id: String): PlayerProfileSnapshot =
        PlayerProfileSnapshot(
            id = id,
            creationOrder = requiredLong(yaml, "$path.creation-order").also { require(it > 0L) },
            displayName = requiredString(yaml, "$path.name"),
            playerClass = PlayerClass.parse(requiredString(yaml, "$path.class")),
            level = requiredInt(yaml, "$path.level"),
            experience = requiredLong(yaml, "$path.experience").also { require(it >= 0L) },
            health = requiredDouble(yaml, "$path.health"),
            maxHealth = requiredDouble(yaml, "$path.max-health"),
            mana = requiredDouble(yaml, "$path.mana"),
            maxMana = requiredDouble(yaml, "$path.max-mana"),
            stamina = requiredDouble(yaml, "$path.stamina"),
            maxStamina = requiredDouble(yaml, "$path.max-stamina"),
            skillPoints = requiredIntMap(yaml, "$path.skill-points"),
            inventory = PlayerInventorySnapshot(
                heldSlot = requiredInt(yaml, "$path.inventory.held-slot"),
                storage = requiredStringList(yaml, "$path.inventory.storage"),
                armor = requiredStringList(yaml, "$path.inventory.armor"),
                offHand = requiredString(yaml, "$path.inventory.off-hand"),
                cursor = requiredString(yaml, "$path.inventory.cursor"),
            ),
            vault = readVault(yaml, "$path.vault"),
        )

    override fun save(player: Player) {
        synchronized(player) {
            synchronized(lockFor(player.uniqueId)) {
                val snapshot = player.snapshot()
                val target = fileOf(snapshot.uniqueId)
                val temporary = Files.createTempFile(directory.toPath(), ".${snapshot.uniqueId}.", ".tmp").toFile()
                val yaml = YamlConfiguration()
                yaml.set("schema-version", SCHEMA_VERSION)
                yaml.set("uuid", snapshot.uniqueId.toString())
                yaml.set("last-known-name", snapshot.name)
                yaml.set("badges", snapshot.badges.sorted())
                yaml.set("language", snapshot.language)
                yaml.set("currency", snapshot.currency)
                yaml.set("active-profile", snapshot.activeProfileId)
                yaml.createSection("profiles")
                snapshot.profiles.forEach { profile ->
                    writeProfile(yaml, "profiles.${profile.id}", profile)
                }
                writeVault(yaml, "shared-vault", snapshot.sharedVault)
                yaml.createSection("trash")
                snapshot.trash.forEach {
                    val path = "trash.${it.profile.id}"
                    yaml.set("$path.expires-at", it.expiresAt)
                    writeProfile(yaml, "$path.profile", it.profile)
                }
                yaml.set("updated-at", System.currentTimeMillis())
                try {
                    yaml.save(temporary)
                    try {
                        Files.move(temporary.toPath(), target.toPath(),
                            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                    } catch (_: AtomicMoveNotSupportedException) {
                        Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    }
                } finally {
                    if (temporary.exists()) temporary.delete()
                }
            }
        }
    }

    private fun writeProfile(yaml: YamlConfiguration, path: String, profile: PlayerProfileSnapshot) {
        yaml.set("$path.creation-order", profile.creationOrder)
        yaml.set("$path.name", profile.displayName)
        yaml.set("$path.class", profile.playerClass.id)
        yaml.set("$path.level", profile.level)
        yaml.set("$path.experience", profile.experience)
        yaml.set("$path.health", profile.health)
        yaml.set("$path.max-health", profile.maxHealth)
        yaml.set("$path.mana", profile.mana)
        yaml.set("$path.max-mana", profile.maxMana)
        yaml.set("$path.stamina", profile.stamina)
        yaml.set("$path.max-stamina", profile.maxStamina)
        yaml.set("$path.skill-points", profile.skillPoints.toSortedMap())
        yaml.set("$path.inventory.held-slot", profile.inventory.heldSlot)
        yaml.set("$path.inventory.storage", profile.inventory.storage)
        yaml.set("$path.inventory.armor", profile.inventory.armor)
        yaml.set("$path.inventory.off-hand", profile.inventory.offHand)
        yaml.set("$path.inventory.cursor", profile.inventory.cursor)
        writeVault(yaml, "$path.vault", profile.vault)
    }

    private fun readVault(yaml: YamlConfiguration, path: String): VaultSnapshot {
        val slots = requiredInt(yaml, "$path.slots")
        val count = requiredInt(yaml, "$path.unlocked-pages")
        require(count in 1..10000) { "Invalid unlocked vault page count." }
        return VaultSnapshot(slots, (1..count).map { requiredStringList(yaml, "$path.pages.$it") })
    }

    private fun writeVault(yaml: YamlConfiguration, path: String, vault: VaultSnapshot) {
        yaml.set("$path.slots", vault.slotCount)
        yaml.set("$path.unlocked-pages", vault.pages.size)
        vault.pages.forEachIndexed { index, page -> yaml.set("$path.pages.${index + 1}", page) }
    }

    private fun fileOf(uniqueId: UUID): File = File(directory, "$uniqueId.yml")

    private fun lockFor(uniqueId: UUID): Any = locks[(uniqueId.hashCode() and Int.MAX_VALUE) % locks.size]

    private fun requiredString(yaml: YamlConfiguration, path: String): String {
        return yaml.get(path) as? String ?: error("Player data path '$path' must be a string.")
    }

    private fun requiredInt(yaml: YamlConfiguration, path: String): Int {
        val value = yaml.get(path) as? Number ?: error("Player data path '$path' must be an integer.")
        val result = value.toLong()
        require(value.toDouble() == result.toDouble() && result in Int.MIN_VALUE..Int.MAX_VALUE) {
            "Player data path '$path' must be an integer in the Int range."
        }
        return result.toInt()
    }

    private fun requiredDouble(yaml: YamlConfiguration, path: String): Double {
        val value = yaml.get(path) as? Number ?: error("Player data path '$path' must be a number.")
        return value.toDouble().also { require(it.isFinite()) { "Player data path '$path' must be finite." } }
    }

    private fun requiredLong(yaml: YamlConfiguration, path: String): Long {
        val value = yaml.get(path) as? Number ?: error("Player data path '$path' must be an integer.")
        val result = value.toLong()
        require(value.toDouble() == result.toDouble()) { "Player data path '$path' must be an integer." }
        return result
    }

    private fun requiredStringList(yaml: YamlConfiguration, path: String): List<String> {
        val value = yaml.get(path)
        require(value is List<*> && value.all { it is String }) {
            "Player data path '$path' must be a list of strings."
        }
        return value.filterIsInstance<String>()
    }

    private fun requiredIntMap(yaml: YamlConfiguration, path: String): Map<String, Int> {
        val section = yaml.getConfigurationSection(path)
            ?: error("Player data path '$path' must be a section.")
        return section.getKeys(false).associateWith { key ->
            requiredInt(yaml, "$path.$key").also { require(it >= 0) }
        }
    }

    companion object {
        const val SCHEMA_VERSION = 1
    }
}
