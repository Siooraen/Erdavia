package com.erdavia.module.chat

import java.util.UUID

data class ChatData(
    var nickname: String? = null,
    val ignored: MutableSet<UUID> = linkedSetOf(),
    var replyTarget: UUID? = null,
    var channel: String = "PUBLIC",
)
