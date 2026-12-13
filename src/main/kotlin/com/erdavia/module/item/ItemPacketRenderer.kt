package com.erdavia.module.item

import com.erdavia.module.item.packet.ItemPacketProjector
import com.erdavia.module.language.LanguageModule
import taboolib.common.platform.event.SubscribeEvent
import taboolib.common.platform.function.warning
import taboolib.module.nms.PacketSendEvent
import java.util.concurrent.ConcurrentHashMap

object ItemPacketRenderer {

    private val reportedFailures = ConcurrentHashMap.newKeySet<String>()

    @SubscribeEvent
    fun onPacketSend(event: PacketSendEvent) {
        if (!ItemModule.isActive) return
        runCatching {
            ItemPacketProjector.project(event.player, event.packet)
        }.onFailure { error ->
            if (reportedFailures.add(event.packet.fullyName)) {
                warning(
                    LanguageModule.defaultText(
                        "logs.item-packet-render-failed",
                        "packet" to event.packet.fullyName,
                        "error" to error.message,
                    ),
                )
            }
        }
    }
}
