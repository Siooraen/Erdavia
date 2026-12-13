package com.erdavia.module.player.storage

import com.erdavia.module.player.Player
import java.util.UUID

interface PlayerStorage {

    fun accountIds(): List<UUID>

    fun load(uniqueId: UUID): Player?

    fun save(player: Player)
}
