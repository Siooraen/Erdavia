package com.erdavia.module.friend

import org.bukkit.configuration.file.YamlConfiguration
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

class YamlFriendStorage(private val file: File) : FriendStorage {

    private val lock = Any()

    override fun load(): FriendSnapshot = synchronized(lock) {
        if (!file.isFile) return@synchronized FriendSnapshot()
        val yaml = YamlConfiguration().apply { load(file) }
        require(requiredInt(yaml, "schema-version") == SCHEMA_VERSION) {
            "friend-data.yml schema-version must be $SCHEMA_VERSION."
        }
        val friendships = requiredSection(yaml, "friendships").getKeys(false).map { key ->
            val path = "friendships.$key"
            FriendPair.of(requiredUuid(yaml, "$path.first"), requiredUuid(yaml, "$path.second"))
        }.toSet()
        val requests = requiredSection(yaml, "requests").getKeys(false).map { key ->
            val path = "requests.$key"
            FriendRequest(
                requiredUuid(yaml, "$path.sender"),
                requiredUuid(yaml, "$path.target"),
                requiredLong(yaml, "$path.created-at"),
                requiredLong(yaml, "$path.expires-at"),
            )
        }
        require(requests.map { it.senderId to it.targetId }.distinct().size == requests.size) {
            "friend-data.yml contains duplicate requests."
        }
        val notifications = requiredSection(yaml, "accepted-notifications").getKeys(false).associate { owner ->
            UUID.fromString(owner) to requiredStringList(yaml, "accepted-notifications.$owner")
                .map(UUID::fromString).toSet()
        }
        FriendSnapshot(friendships, requests, notifications)
    }

    override fun save(snapshot: FriendSnapshot): Unit = synchronized(lock) {
        file.parentFile?.let { require(it.isDirectory || it.mkdirs()) }
        val yaml = YamlConfiguration()
        yaml.set("schema-version", SCHEMA_VERSION)
        yaml.createSection("friendships")
        snapshot.friendships.sortedBy { "${it.first}:${it.second}" }.forEachIndexed { index, pair ->
            val path = "friendships.$index"
            yaml.set("$path.first", pair.first.toString())
            yaml.set("$path.second", pair.second.toString())
        }
        yaml.createSection("requests")
        snapshot.requests.sortedWith(compareBy(FriendRequest::createdAt, { it.senderId.toString() }, { it.targetId.toString() }))
            .forEachIndexed { index, request ->
                val path = "requests.$index"
                yaml.set("$path.sender", request.senderId.toString())
                yaml.set("$path.target", request.targetId.toString())
                yaml.set("$path.created-at", request.createdAt)
                yaml.set("$path.expires-at", request.expiresAt)
            }
        yaml.createSection("accepted-notifications")
        snapshot.acceptedNotifications.toSortedMap(compareBy(UUID::toString)).forEach { (owner, actors) ->
            yaml.set("accepted-notifications.$owner", actors.map(UUID::toString).sorted())
        }
        val temporary = File(file.parentFile, ".${file.name}.${UUID.randomUUID()}.tmp")
        try {
            yaml.save(temporary)
            try {
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            temporary.delete()
        }
    }

    private fun requiredSection(yaml: YamlConfiguration, path: String) =
        requireNotNull(yaml.getConfigurationSection(path)) { "friend-data.yml path '$path' must be a section." }

    private fun requiredUuid(yaml: YamlConfiguration, path: String): UUID = UUID.fromString(requiredString(yaml, path))

    private fun requiredString(yaml: YamlConfiguration, path: String): String =
        requireNotNull(yaml.getString(path)) { "friend-data.yml path '$path' must be a string." }

    private fun requiredInt(yaml: YamlConfiguration, path: String): Int {
        require(yaml.isInt(path)) { "friend-data.yml path '$path' must be an integer." }
        return yaml.getInt(path)
    }

    private fun requiredLong(yaml: YamlConfiguration, path: String): Long {
        require(yaml.isLong(path) || yaml.isInt(path)) { "friend-data.yml path '$path' must be an integer." }
        return yaml.getLong(path)
    }

    private fun requiredStringList(yaml: YamlConfiguration, path: String): List<String> {
        require(yaml.isList(path) && yaml.getList(path).orEmpty().all { it is String }) {
            "friend-data.yml path '$path' must be a string list."
        }
        return yaml.getStringList(path)
    }

    companion object { const val SCHEMA_VERSION = 1 }
}
