package com.erdavia.module.friend

import com.erdavia.core.module.ErdaviaModule
import com.erdavia.module.chat.ChatModule
import com.erdavia.module.language.LanguageModule
import com.erdavia.module.player.PlayerModule
import com.erdavia.module.player.PlayerProfileSelectedEvent
import com.erdavia.util.CommandUtil.color
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.player.PlayerQuitEvent
import taboolib.common.platform.event.SubscribeEvent
import taboolib.common.platform.function.getDataFolder
import taboolib.common.platform.function.warning
import taboolib.module.configuration.Config
import taboolib.module.configuration.Configuration
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

object FriendModule : ErdaviaModule {

    override val id: String = "friend"

    @Config("friend.yml")
    lateinit var config: Configuration
        private set

    private val active = AtomicBoolean(false)
    private val settingsReference = AtomicReference<FriendSettings>()
    private lateinit var storage: FriendStorage
    private val lock = Any()
    private var friendships = linkedSetOf<FriendPair>()
    private var requests = mutableListOf<FriendRequest>()
    private var acceptedNotifications = linkedMapOf<UUID, MutableSet<UUID>>()

    val isActive: Boolean get() = active.get() && settingsReference.get()?.enabled == true
    val settings: FriendSettings get() = checkNotNull(settingsReference.get()) { "Friend module is not initialized." }

    override fun enable() {
        storage = YamlFriendStorage(File(getDataFolder(), "friend-data.yml"))
        settingsReference.set(FriendSettings.from(config))
        applySnapshot(storage.load())
        active.set(true)
        if (pruneExpired(System.currentTimeMillis())) saveCurrent()
    }

    override fun reload() {
        config.reload()
        settingsReference.set(FriendSettings.from(config))
        FriendMenu.closeAll()
        if (pruneExpired(System.currentTimeMillis())) saveCurrent()
    }

    override fun disable() {
        active.set(false)
        FriendMenu.closeAll()
        saveCurrent()
    }

    fun resolvePlayerId(name: String): UUID? {
        val normalized = name.trim()
        if (normalized.isEmpty()) return null
        Bukkit.getOnlinePlayers().firstOrNull { it.name.equals(normalized, true) }?.let { return it.uniqueId }
        return PlayerModule.accountIds().firstOrNull { id ->
            runCatching { PlayerModule.loadStrict(id)?.name?.equals(normalized, true) == true }.getOrDefault(false)
        }
    }

    fun knownName(playerId: UUID): String = Bukkit.getPlayer(playerId)?.name
        ?: runCatching { PlayerModule.loadStrict(playerId)?.name }.getOrNull()
        ?: playerId.toString()

    fun suggestions(): List<String> = PlayerModule.accountIds().mapNotNull { id ->
        runCatching { PlayerModule.loadStrict(id)?.name }.getOrNull()
    }.plus(Bukkit.getOnlinePlayers().map(Player::getName)).distinctBy { it.lowercase(Locale.ROOT) }.sorted()

    fun areFriends(left: UUID, right: UUID): Boolean = synchronized(lock) {
        left != right && FriendPair.of(left, right) in friendships
    }

    fun areVisibleFriends(viewerId: UUID, targetId: UUID): Boolean =
        isActive && areFriends(viewerId, targetId) && !isIgnoredEitherWay(viewerId, targetId)

    fun formatPrivateName(viewer: Player, targetId: UUID, baseName: String): String {
        if (!areVisibleFriends(viewer.uniqueId, targetId)) return baseName
        return color(LanguageModule.resolve(viewer, settings.privateMessageNameFormat).replace("{name}", baseName))
    }

    fun sendRequest(senderId: UUID, targetId: UUID): FriendOperationResult {
        if (!isActive) return FriendOperationResult.StorageFailure
        if (senderId == targetId) return FriendOperationResult.Self
        if (isIgnoredEitherWay(senderId, targetId)) return FriendOperationResult.Ignored
        var accepted = false
        val result = mutate {
            val pair = FriendPair.of(senderId, targetId)
            when {
                pair in friendships -> FriendOperationResult.AlreadyFriends
                requests.any { it.senderId == senderId && it.targetId == targetId } -> FriendOperationResult.AlreadySent
                requests.any { it.senderId == targetId && it.targetId == senderId } -> {
                    friendshipLimit(senderId, targetId)?.let { return@mutate it }
                    requests.removeIf { it.senderId == targetId && it.targetId == senderId }
                    friendships += pair
                    clearRequests(senderId, targetId)
                    accepted = true
                    FriendOperationResult.AutoAccepted
                }
                friendCount(senderId) >= settings.maximumFriends -> FriendOperationResult.SenderFriendLimit
                friendCount(targetId) >= settings.maximumFriends -> FriendOperationResult.TargetFriendLimit
                requests.count { it.senderId == senderId } >= settings.maximumOutgoing -> FriendOperationResult.OutgoingLimit
                requests.count { it.targetId == targetId } >= settings.maximumIncoming -> FriendOperationResult.IncomingLimit
                else -> {
                    val now = System.currentTimeMillis()
                    requests += FriendRequest(senderId, targetId, now, Math.addExact(now, settings.requestLifetimeMillis))
                    FriendOperationResult.Success
                }
            }
        }
        if (accepted && result == FriendOperationResult.AutoAccepted) notifyAccepted(targetId, senderId)
        return result
    }

    fun accept(targetId: UUID, senderId: UUID): FriendOperationResult {
        if (isIgnoredEitherWay(targetId, senderId)) return FriendOperationResult.Ignored
        val result = mutate {
            val request = requests.firstOrNull { it.senderId == senderId && it.targetId == targetId }
                ?: return@mutate FriendOperationResult.RequestMissing
            friendshipLimit(targetId, senderId)?.let { return@mutate it }
            requests.remove(request)
            friendships += FriendPair.of(targetId, senderId)
            clearRequests(targetId, senderId)
            FriendOperationResult.Success
        }
        if (result == FriendOperationResult.Success) notifyAccepted(senderId, targetId)
        return result
    }

    fun deny(targetId: UUID, senderId: UUID): FriendOperationResult = mutate {
        if (requests.removeIf { it.senderId == senderId && it.targetId == targetId }) FriendOperationResult.Success
        else FriendOperationResult.RequestMissing
    }

    fun cancel(senderId: UUID, targetId: UUID): FriendOperationResult = mutate {
        if (requests.removeIf { it.senderId == senderId && it.targetId == targetId }) FriendOperationResult.Success
        else FriendOperationResult.RequestMissing
    }

    fun remove(ownerId: UUID, friendId: UUID): FriendOperationResult = mutate {
        if (friendships.remove(FriendPair.of(ownerId, friendId))) FriendOperationResult.Success
        else FriendOperationResult.RequestMissing
    }

    fun friendsOf(ownerId: UUID): List<UUID> = synchronized(lock) {
        friendships.filter { it.contains(ownerId) }.map { it.other(ownerId) }
    }

    fun incoming(ownerId: UUID): List<FriendRequest> = synchronized(lock) {
        pruneExpiredInMemory(System.currentTimeMillis())
        requests.filter { it.targetId == ownerId }.sortedBy(FriendRequest::createdAt)
    }

    fun outgoing(ownerId: UUID): List<FriendRequest> = synchronized(lock) {
        pruneExpiredInMemory(System.currentTimeMillis())
        requests.filter { it.senderId == ownerId }.sortedBy(FriendRequest::createdAt)
    }

    fun isIgnoredEitherWay(left: UUID, right: UUID): Boolean =
        ChatModule.data(left).ignored.contains(right) || ChatModule.data(right).ignored.contains(left)

    fun onIgnoreAdded(ownerId: UUID, targetId: UUID) {
        if (!active.get()) return
        mutate {
            requests.removeIf {
                (it.senderId == ownerId && it.targetId == targetId) ||
                    (it.senderId == targetId && it.targetId == ownerId)
            }
            FriendOperationResult.Success
        }
    }

    @SubscribeEvent
    fun onProfileSelected(event: PlayerProfileSelectedEvent) {
        if (!isActive) return
        val player = event.player
        if (event.initialLogin) {
            val incomingCount = incoming(player.uniqueId).size
            if (incomingCount > 0) {
                player.sendMessage(LanguageModule.text(player, "friend.notification.pending", "count" to incomingCount))
            }
            val accepted = synchronized(lock) { acceptedNotifications.remove(player.uniqueId)?.toSet().orEmpty() }
            if (accepted.isNotEmpty()) {
                saveCurrent()
                accepted.forEach { actor ->
                    player.sendMessage(LanguageModule.text(player, "friend.messages.accepted-offline", "player" to knownName(actor)))
                }
            }
        }
        friendsOf(player.uniqueId).mapNotNull(Bukkit::getPlayer).forEach { friend ->
            if (areVisibleFriends(friend.uniqueId, player.uniqueId)) FriendToast.show(friend, player)
        }
    }

    @SubscribeEvent
    fun onQuit(event: PlayerQuitEvent) {
        FriendMenu.forget(event.player.uniqueId)
    }

    private fun notifyAccepted(recipientId: UUID, actorId: UUID) {
        val recipient = Bukkit.getPlayer(recipientId)
        if (recipient != null && !PlayerModule.requiresProfileSelection(recipient)) {
            recipient.sendMessage(LanguageModule.text(recipient, "friend.messages.accepted-by", "player" to knownName(actorId)))
            return
        }
        mutate {
            acceptedNotifications.getOrPut(recipientId, ::linkedSetOf) += actorId
            FriendOperationResult.Success
        }
    }

    private fun friendshipLimit(first: UUID, second: UUID): FriendOperationResult? = when {
        friendCount(first) >= settings.maximumFriends -> FriendOperationResult.SenderFriendLimit
        friendCount(second) >= settings.maximumFriends -> FriendOperationResult.TargetFriendLimit
        else -> null
    }

    private fun friendCount(ownerId: UUID): Int = friendships.count { it.contains(ownerId) }

    private fun clearRequests(first: UUID, second: UUID) {
        requests.removeIf {
            (it.senderId == first && it.targetId == second) || (it.senderId == second && it.targetId == first)
        }
    }

    private fun mutate(block: () -> FriendOperationResult): FriendOperationResult = synchronized(lock) {
        pruneExpiredInMemory(System.currentTimeMillis())
        val before = snapshot()
        val result = block()
        if (result !in setOf(FriendOperationResult.Success, FriendOperationResult.AutoAccepted)) return@synchronized result
        runCatching { storage.save(snapshot()) }.fold(
            onSuccess = { result },
            onFailure = {
                applySnapshot(before)
                warning(LanguageModule.defaultText("logs.friend-save-failed", "error" to it.message))
                FriendOperationResult.StorageFailure
            },
        )
    }

    private fun pruneExpired(now: Long): Boolean = synchronized(lock) { pruneExpiredInMemory(now) }

    private fun pruneExpiredInMemory(now: Long): Boolean = requests.removeIf { it.expiresAt <= now }

    private fun saveCurrent() = synchronized(lock) {
        runCatching { storage.save(snapshot()) }
            .onFailure { warning(LanguageModule.defaultText("logs.friend-save-failed", "error" to it.message)) }
    }

    private fun snapshot(): FriendSnapshot = FriendSnapshot(
        friendships.toSet(), requests.toList(), acceptedNotifications.mapValues { it.value.toSet() },
    )

    private fun applySnapshot(snapshot: FriendSnapshot) {
        friendships = snapshot.friendships.toCollection(linkedSetOf())
        requests = snapshot.requests.toMutableList()
        acceptedNotifications = snapshot.acceptedNotifications
            .mapValuesTo(linkedMapOf()) { (_, value) -> value.toMutableSet() }
    }
}
