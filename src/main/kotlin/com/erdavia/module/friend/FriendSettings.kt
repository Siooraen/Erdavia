package com.erdavia.module.friend

import com.erdavia.util.ConfiguredIcon
import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredInt
import com.erdavia.util.ConfigurationUtil.requiredIntegerList
import com.erdavia.util.ConfigurationUtil.requiredString
import com.erdavia.util.ConfigurationUtil.requiredStringList
import org.bukkit.Material
import taboolib.module.configuration.Configuration
import java.time.Duration

enum class FriendScreen(val configId: String) {
    FRIENDS("friends"), INCOMING("incoming"), OUTGOING("outgoing")
}

data class FriendNavigationSettings(val enabled: Boolean, val slot: Int, val icon: ConfiguredIcon)
data class FriendTabSettings(val slot: Int, val icon: ConfiguredIcon)
data class FriendScreenSettings(val title: String, val headName: String, val headLore: List<String>)
data class FriendDeleteSettings(
    val rows: Int,
    val title: String,
    val previewSlot: Int,
    val confirmSlot: Int,
    val cancelSlot: Int,
    val confirmIcon: ConfiguredIcon,
    val cancelIcon: ConfiguredIcon,
)
data class FriendUiSettings(
    val rows: Int,
    val playerSlots: List<Int>,
    val timeFormat: String,
    val previous: FriendNavigationSettings,
    val next: FriendNavigationSettings,
    val tabs: Map<FriendScreen, FriendTabSettings>,
    val screens: Map<FriendScreen, FriendScreenSettings>,
    val delete: FriendDeleteSettings,
)
data class FriendToastSettings(
    val enabled: Boolean,
    val material: Material,
    val customModelData: Int?,
    val frame: String,
    val title: String,
    val chatEnabled: Boolean,
    val chatMessage: String,
)
data class FriendSettings(
    val enabled: Boolean,
    val maximumFriends: Int,
    val maximumIncoming: Int,
    val maximumOutgoing: Int,
    val requestLifetimeMillis: Long,
    val privateMessageNameFormat: String,
    val toast: FriendToastSettings,
    val ui: FriendUiSettings,
) {
    companion object {
        fun from(config: Configuration): FriendSettings {
            val rows = config.requiredInt("ui.rows").also { require(it in 1..6) }
            val size = rows * 9
            val playerSlots = config.requiredIntegerList("ui.player-slots")
            require(playerSlots.isNotEmpty() && playerSlots.distinct().size == playerSlots.size)
            require(playerSlots.all { it in 0 until size })
            val previous = navigation(config, "ui.previous-button", size)
            val next = navigation(config, "ui.next-button", size)
            val tabs = FriendScreen.entries.associateWith { screen ->
                val path = "ui.tabs.${screen.configId}"
                FriendTabSettings(config.requiredInt("$path.slot").also { require(it in 0 until size) }, ConfiguredIcon.read(config, path))
            }
            val occupied = playerSlots + listOfNotNull(
                previous.slot.takeIf { previous.enabled }, next.slot.takeIf { next.enabled },
            ) + tabs.values.map(FriendTabSettings::slot)
            require(occupied.distinct().size == occupied.size) { "friend.yml UI slots overlap." }
            val screens = FriendScreen.entries.associateWith { screen ->
                val path = "ui.screens.${screen.configId}"
                FriendScreenSettings(
                    config.requiredString("$path.title"),
                    config.requiredString("$path.head-name"),
                    config.requiredStringList("$path.head-lore"),
                )
            }
            val deleteRows = config.requiredInt("ui.delete-confirmation.rows").also { require(it in 1..6) }
            val deleteSize = deleteRows * 9
            fun deleteSlot(path: String) = config.requiredInt(path).also { require(it in 0 until deleteSize) }
            val delete = FriendDeleteSettings(
                deleteRows,
                config.requiredString("ui.delete-confirmation.title"),
                deleteSlot("ui.delete-confirmation.preview-slot"),
                deleteSlot("ui.delete-confirmation.confirm.slot"),
                deleteSlot("ui.delete-confirmation.cancel.slot"),
                ConfiguredIcon.read(config, "ui.delete-confirmation.confirm"),
                ConfiguredIcon.read(config, "ui.delete-confirmation.cancel"),
            ).also { require(setOf(it.previewSlot, it.confirmSlot, it.cancelSlot).size == 3) }
            val expirationDays = config.requiredInt("requests.expiration-days").also { require(it > 0) }
            val toastMaterial = Material.matchMaterial(config.requiredString("online-notification.toast.material"))
                ?: error("Unknown friend toast material.")
            require(toastMaterial.isItem && !toastMaterial.isAir)
            val model = config.requiredInt("online-notification.toast.custom-model-data").also { require(it >= 0) }
            val frame = config.requiredString("online-notification.toast.frame").uppercase()
            require(frame in setOf("TASK", "GOAL", "CHALLENGE"))
            return FriendSettings(
                enabled = config.requiredBoolean("enabled"),
                maximumFriends = positive(config, "limits.friends"),
                maximumIncoming = positive(config, "limits.incoming-requests"),
                maximumOutgoing = positive(config, "limits.outgoing-requests"),
                requestLifetimeMillis = Duration.ofDays(expirationDays.toLong()).toMillis(),
                privateMessageNameFormat = config.requiredString("private-message.friend-name-format"),
                toast = FriendToastSettings(
                    config.requiredBoolean("online-notification.toast.enabled"), toastMaterial,
                    model.takeIf { it > 0 }, frame,
                    config.requiredString("online-notification.toast.title"),
                    config.requiredBoolean("online-notification.chat.enabled"),
                    config.requiredString("online-notification.chat.message"),
                ),
                ui = FriendUiSettings(rows, playerSlots, config.requiredString("ui.time-format"),
                    previous, next, tabs, screens, delete),
            )
        }

        private fun positive(config: Configuration, path: String): Int =
            config.requiredInt(path).also { require(it > 0) { "$path must be positive." } }

        private fun navigation(config: Configuration, path: String, size: Int): FriendNavigationSettings =
            FriendNavigationSettings(
                config.requiredBoolean("$path.enabled"),
                config.requiredInt("$path.slot").also { require(it in 0 until size) },
                ConfiguredIcon.read(config, path),
            )
    }
}
