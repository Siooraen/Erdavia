package com.erdavia.module.player.storage

import com.erdavia.module.player.Player
import com.erdavia.module.player.PlayerClass
import com.erdavia.module.player.PlayerInventorySnapshot
import com.erdavia.module.player.PlayerProfileSnapshot
import com.erdavia.module.player.PlayerSnapshot
import com.erdavia.module.player.RecycledProfileSnapshot
import com.erdavia.module.vault.VaultSnapshot
import com.erdavia.util.YamlFiles
import org.bukkit.configuration.file.YamlConfiguration
import java.io.File
import java.util.UUID

class YamlPlayerStorage(private val directory: File) : PlayerStorage {

    private val locks = Array(64) { Any() }

    init {
        check(directory.isDirectory || directory.mkdirs()) {
            "Unable to create player data directory: ${directory.absolutePath}"
        }
    }

    override fun load(uniqueId: UUID): Player? = synchronized(lockFor(uniqueId)) {
        val file = fileOf(uniqueId)
        if (!file.exists()) return@synchronized null
        val yaml = YamlFiles.read(file)
        val schemaVersion = YamlFiles.requiredInt(yaml, "schema-version")
        require(schemaVersion == SCHEMA_VERSION) {
            "Player file ${file.name} has unsupported schema $schemaVersion; expected $SCHEMA_VERSION."
        }
        val storedUniqueId = runCatching { UUID.fromString(YamlFiles.requiredString(yaml, "uuid")) }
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
                YamlFiles.requiredLong(yaml, "trash.$rawId.expires-at"),
            )
        }
        Player.from(
            PlayerSnapshot(
                uniqueId = storedUniqueId,
                name = YamlFiles.requiredString(yaml, "last-known-name"),
                badges = YamlFiles.requiredStringList(yaml, "badges").toSet(),
                language = YamlFiles.requiredString(yaml, "language"),
                currency = YamlFiles.requiredLong(yaml, "currency").also { require(it >= 0L) },
                activeProfileId = YamlFiles.requiredString(yaml, "active-profile"),
                profiles = profiles,
                sharedVault = readVault(yaml, "shared-vault"),
                trash = trash,
            ),
        )
    }

    override fun accountIds(): List<UUID> = checkNotNull(directory.listFiles()) {
        "Cannot list player files in '$directory'."
    }
        .filter { it.isFile && it.extension == "yml" }
        .mapNotNull { file -> runCatching { UUID.fromString(file.nameWithoutExtension) }.getOrNull() }

    private fun readProfile(yaml: YamlConfiguration, path: String, id: String): PlayerProfileSnapshot =
        PlayerProfileSnapshot(
            id = id,
            creationOrder = YamlFiles.requiredLong(yaml, "$path.creation-order").also { require(it > 0L) },
            displayName = YamlFiles.requiredString(yaml, "$path.name"),
            playerClass = PlayerClass.parse(YamlFiles.requiredString(yaml, "$path.class")),
            level = YamlFiles.requiredInt(yaml, "$path.level"),
            experience = YamlFiles.requiredLong(yaml, "$path.experience").also { require(it >= 0L) },
            health = YamlFiles.requiredDouble(yaml, "$path.health"),
            maxHealth = YamlFiles.requiredDouble(yaml, "$path.max-health"),
            mana = YamlFiles.requiredDouble(yaml, "$path.mana"),
            maxMana = YamlFiles.requiredDouble(yaml, "$path.max-mana"),
            stamina = YamlFiles.requiredDouble(yaml, "$path.stamina"),
            maxStamina = YamlFiles.requiredDouble(yaml, "$path.max-stamina"),
            skillPoints = YamlFiles.requiredIntMap(yaml, "$path.skill-points"),
            inventory = PlayerInventorySnapshot(
                heldSlot = YamlFiles.requiredInt(yaml, "$path.inventory.held-slot"),
                storage = YamlFiles.requiredStringList(yaml, "$path.inventory.storage"),
                armor = YamlFiles.requiredStringList(yaml, "$path.inventory.armor"),
                offHand = YamlFiles.requiredString(yaml, "$path.inventory.off-hand"),
                cursor = YamlFiles.requiredString(yaml, "$path.inventory.cursor"),
            ),
            vault = readVault(yaml, "$path.vault"),
        )

    override fun save(player: Player) {
        synchronized(player) {
            synchronized(lockFor(player.uniqueId)) {
                val snapshot = player.snapshot()
                val target = fileOf(snapshot.uniqueId)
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
                YamlFiles.write(target, yaml)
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
        val slots = YamlFiles.requiredInt(yaml, "$path.slots")
        val count = YamlFiles.requiredInt(yaml, "$path.unlocked-pages")
        require(count in 1..10000) { "Invalid unlocked vault page count." }
        return VaultSnapshot(slots, (1..count).map { YamlFiles.requiredStringList(yaml, "$path.pages.$it") })
    }

    private fun writeVault(yaml: YamlConfiguration, path: String, vault: VaultSnapshot) {
        yaml.set("$path.slots", vault.slotCount)
        yaml.set("$path.unlocked-pages", vault.pages.size)
        vault.pages.forEachIndexed { index, page -> yaml.set("$path.pages.${index + 1}", page) }
    }

    private fun fileOf(uniqueId: UUID): File = File(directory, "$uniqueId.yml")

    private fun lockFor(uniqueId: UUID): Any = locks[(uniqueId.hashCode() and Int.MAX_VALUE) % locks.size]

    companion object {
        const val SCHEMA_VERSION = 1
    }
}
