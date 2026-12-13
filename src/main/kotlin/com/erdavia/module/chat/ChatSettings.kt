package com.erdavia.module.chat

import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredInt
import com.erdavia.util.ConfigurationUtil.requiredString
import taboolib.module.configuration.Configuration

data class ChatSettings(
    val enabled: Boolean,
    val format: String,
    val privateFormat: String,
    val nicknameEnabled: Boolean,
    val nicknameMaxLength: Int,
    val messageSound: Boolean,
) {
    companion object {
        fun from(config: Configuration): ChatSettings {
            val nicknameMaxLength = config.requiredInt("nickname.max-length")
            require(nicknameMaxLength in 1..32) { "chat.yml nickname.max-length must be between 1 and 32." }
            return ChatSettings(
                enabled = config.requiredBoolean("enabled"),
                format = config.requiredString("format"),
                privateFormat = config.requiredString("private-format"),
                nicknameEnabled = config.requiredBoolean("nickname.enabled"),
                nicknameMaxLength = nicknameMaxLength,
                messageSound = config.requiredBoolean("private-message-sound"),
            )
        }
    }
}
