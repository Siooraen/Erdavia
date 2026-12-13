package com.erdavia.module.chat.storage

import com.erdavia.module.chat.ChatData
import org.bukkit.configuration.file.YamlConfiguration
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/** Keeps the existing chat-data.yml format and replaces the file only after a complete write. */
internal class YamlChatStorage(private val file: File) {

    fun load(): Map<UUID, ChatData> {
        if (!file.isFile) return emptyMap()
        val yaml = YamlConfiguration.loadConfiguration(file)
        return buildMap {
            yaml.getKeys(false).forEach { key ->
                val uuid = runCatching { UUID.fromString(key) }.getOrNull() ?: return@forEach
                val ignored = yaml.getStringList("$key.ignored")
                    .mapNotNull { runCatching { UUID.fromString(it) }.getOrNull() }
                    .toMutableSet()
                val reply = yaml.getString("$key.reply-target")
                    ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                put(uuid, ChatData(yaml.getString("$key.nickname"), ignored, reply, yaml.getString("$key.channel") ?: "PUBLIC"))
            }
        }
    }

    fun save(data: Map<UUID, ChatData>) {
        val yaml = YamlConfiguration()
        data.forEach { (uuid, value) ->
            val path = uuid.toString()
            yaml.set("$path.nickname", value.nickname)
            yaml.set("$path.ignored", value.ignored.map(UUID::toString))
            yaml.set("$path.reply-target", value.replyTarget?.toString())
            yaml.set("$path.channel", value.channel)
        }
        val directory = file.absoluteFile.parentFile
        check(directory.isDirectory || directory.mkdirs()) { "Unable to create chat data directory: $directory" }
        val temporary = Files.createTempFile(directory.toPath(), ".chat-data.", ".tmp")
        try {
            yaml.save(temporary.toFile())
            try {
                Files.move(temporary, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }
}
