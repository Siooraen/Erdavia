package com.erdavia.module.friend

import java.util.UUID

data class FriendPair(val first: UUID, val second: UUID) {
    init {
        require(first != second) { "A player cannot befriend itself." }
        require(first.toString() < second.toString()) { "FriendPair UUIDs must use canonical order." }
    }

    fun contains(playerId: UUID): Boolean = playerId == first || playerId == second

    fun other(playerId: UUID): UUID = when (playerId) {
        first -> second
        second -> first
        else -> error("Player $playerId is not part of this friendship.")
    }

    companion object {
        fun of(left: UUID, right: UUID): FriendPair {
            require(left != right) { "A player cannot befriend itself." }
            return if (left.toString() < right.toString()) FriendPair(left, right) else FriendPair(right, left)
        }
    }
}

data class FriendRequest(
    val senderId: UUID,
    val targetId: UUID,
    val createdAt: Long,
    val expiresAt: Long,
) {
    init {
        require(senderId != targetId)
        require(createdAt > 0L)
        require(expiresAt > createdAt)
    }
}

data class FriendSnapshot(
    val friendships: Set<FriendPair> = emptySet(),
    val requests: List<FriendRequest> = emptyList(),
    val acceptedNotifications: Map<UUID, Set<UUID>> = emptyMap(),
)

sealed interface FriendOperationResult {
    data object Success : FriendOperationResult
    data object AutoAccepted : FriendOperationResult
    data object PlayerMissing : FriendOperationResult
    data object Self : FriendOperationResult
    data object Ignored : FriendOperationResult
    data object AlreadyFriends : FriendOperationResult
    data object AlreadySent : FriendOperationResult
    data object RequestMissing : FriendOperationResult
    data object SenderFriendLimit : FriendOperationResult
    data object TargetFriendLimit : FriendOperationResult
    data object IncomingLimit : FriendOperationResult
    data object OutgoingLimit : FriendOperationResult
    data object StorageFailure : FriendOperationResult
}
