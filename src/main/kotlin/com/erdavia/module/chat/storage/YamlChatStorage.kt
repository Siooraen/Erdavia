package com.erdavia.module.chat.storage

import com.erdavia.module.chat.ChatData
import com.erdavia.util.YamlFiles
import org.bukkit.configuration.file.YamlConfiguration
import java.io.File
import java.util.UUID

/** Keeps the existing chat-data.yml format and replaces the file only after a complete write. */
internal class YamlChatStorage(private val file: File) {

    fun load(): Map<UUID, ChatData> {
        if (!file.exists()) return emptyMap()
        val yaml = YamlFiles.read(file)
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
        YamlFiles.write(file, yaml)
    }
}
