package com.erdavia.module.vault

import org.bukkit.Location
import org.bukkit.configuration.file.YamlConfiguration
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

data class VaultBlock(val world: UUID, val x: Int, val y: Int, val z: Int) {
    companion object {
        fun at(location: Location) = VaultBlock(checkNotNull(location.world).uid, location.blockX, location.blockY, location.blockZ)
    }
}

/** Coordinate registry only. No player items are stored in the physical block. */
class VaultStorage(private val file: File) {
    private var entries: Map<VaultBlock, VaultKind> = emptyMap()

    fun load() {
        if (!file.exists()) { entries = emptyMap(); return }
        val yaml = YamlConfiguration().apply { load(file) }
        require(yaml.getInt("schema-version") == 1)
        val section = requireNotNull(yaml.getConfigurationSection("blocks"))
        val result = linkedMapOf<VaultBlock, VaultKind>()
        section.getKeys(false).forEach { key ->
            val p = "blocks.$key"
            fun integer(field: String): Int {
                val n = yaml.get("$p.$field") as? Number ?: error("Invalid vault block $p.$field")
                require(n.toDouble() == n.toInt().toDouble())
                return n.toInt()
            }
            val block = VaultBlock(UUID.fromString(yaml.getString("$p.world")), integer("x"), integer("y"), integer("z"))
            val kind = VaultKind.valueOf(requireNotNull(yaml.getString("$p.kind")))
            require(result.put(block, kind) == null) { "Duplicate vault block: $block" }
        }
        entries = result
    }

    fun kind(location: Location): VaultKind? = entries[VaultBlock.at(location)]
    fun all(): Map<VaultBlock, VaultKind> = entries.toMap()

    fun add(location: Location, kind: VaultKind): Boolean {
        val block = VaultBlock.at(location)
        if (block in entries) return false
        commit(entries + (block to kind))
        return true
    }

    fun remove(location: Location): Boolean {
        val block = VaultBlock.at(location)
        if (block !in entries) return false
        commit(entries - block)
        return true
    }

    private fun commit(updated: Map<VaultBlock, VaultKind>) {
        check(file.parentFile.exists() || file.parentFile.mkdirs())
        val temporary = Files.createTempFile(file.parentFile.toPath(), ".blocks-", ".tmp")
        try {
            val yaml = YamlConfiguration()
            yaml.set("schema-version", 1)
            yaml.createSection("blocks")
            updated.entries.forEachIndexed { index, (block, kind) ->
                val p = "blocks.$index"
                yaml.set("$p.world", block.world.toString())
                yaml.set("$p.x", block.x)
                yaml.set("$p.y", block.y)
                yaml.set("$p.z", block.z)
                yaml.set("$p.kind", kind.name)
            }
            yaml.save(temporary.toFile())
            try {
                Files.move(temporary, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            entries = updated
        } finally { Files.deleteIfExists(temporary) }
    }
}
