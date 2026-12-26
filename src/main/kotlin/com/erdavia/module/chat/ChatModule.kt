package com.erdavia.module.chat

import com.erdavia.core.module.ErdaviaModule
import com.erdavia.module.chat.storage.YamlChatStorage
import com.erdavia.module.friend.FriendModule
import com.erdavia.module.guild.GuildChatChannel
import com.erdavia.module.guild.GuildModule
import com.erdavia.module.guild.GuildChat
import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.color
import org.bukkit.Bukkit
import org.bukkit.Sound
import org.bukkit.entity.Player as BukkitPlayer
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import taboolib.common.platform.event.SubscribeEvent
import taboolib.common.platform.function.getDataFolder
import taboolib.common.platform.function.warning
import taboolib.module.configuration.Config
import taboolib.module.configuration.Configuration
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

object ChatModule : ErdaviaModule {

    override val id: String = "chat"

    @Config("chat.yml")
    lateinit var config: Configuration
        private set

    private val active = AtomicBoolean(false)
    private val data = ConcurrentHashMap<UUID, ChatData>()
    private lateinit var storage: YamlChatStorage
    private val settingsReference = AtomicReference<ChatSettings>()
    private val colorCodes = Regex("§[0-9a-fk-or]")
    private var pendingSave = false

    val isActive: Boolean
        get() = active.get() && settingsReference.get()?.enabled == true

    val settings: ChatSettings
        get() = checkNotNull(settingsReference.get()) { "Chat module is not initialized." }

    override fun enable() {
        storage = YamlChatStorage(File(getDataFolder(), "chat-data.yml"))
        loadData()
        settingsReference.set(ChatSettings.from(config))
        active.set(true)
        Bukkit.getOnlinePlayers().forEach { data(it) }
    }

    override fun reload() {
        config.reload()
        settingsReference.set(ChatSettings.from(config))
    }

    override fun disable() {
        active.set(false)
        if (pendingSave) saveData()
        data.clear()
    }

    fun data(player: BukkitPlayer): ChatData = data.computeIfAbsent(player.uniqueId) { ChatData() }

    fun data(uniqueId: UUID): ChatData = data.computeIfAbsent(uniqueId) { ChatData() }

    fun displayName(player: BukkitPlayer): String = data(player).nickname ?: player.name

    fun setChannel(player: BukkitPlayer, channel: String) {
        data(player).channel = channel.uppercase()
        saveData()
    }

    fun sendGlobal(player: BukkitPlayer, message: String) {
        if (GuildModule.active && data(player).channel == GuildChatChannel.GUILD.name && GuildModule.guild(player) != null) {
            GuildChat.send(player, message)
            return
        }
        val cleanMessage = message.stripColors()
        val name = displayName(player)
        Bukkit.getOnlinePlayers().forEach { receiver ->
            if (!data(receiver).ignored.contains(player.uniqueId)) {
                receiver.sendMessage(color(LanguageModule.resolve(receiver, settings.format)
                    .replace("{player}", player.name)
                    .replace("{display_name}", name)
                    .replace("{message}", cleanMessage)))
            }
        }
    }

    fun sendPrivate(sender: BukkitPlayer, target: BukkitPlayer, message: String) {
        val cleanMessage = message.stripColors()
        listOf(sender, target).forEach { receiver ->
            val senderName = if (receiver.uniqueId == sender.uniqueId) displayName(sender)
                else FriendModule.formatPrivateName(receiver, sender.uniqueId, displayName(sender))
            val targetName = if (receiver.uniqueId == target.uniqueId) displayName(target)
                else FriendModule.formatPrivateName(receiver, target.uniqueId, displayName(target))
            receiver.sendMessage(color(LanguageModule.resolve(receiver, settings.privateFormat)
                .replace("{sender}", senderName)
                .replace("{receiver}", targetName)
                .replace("{message}", cleanMessage)))
        }
        if (settings.messageSound) {
            sender.playSound(sender.location, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.6f)
            target.playSound(target.location, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.6f)
        }
        data(sender).replyTarget = target.uniqueId
        data(target).replyTarget = sender.uniqueId
        pendingSave = true
    }

    fun setNickname(player: BukkitPlayer, nickname: String?) {
        data(player).nickname = nickname
        saveData()
    }

    private fun String.stripColors(): String {
        return color(this).replace(colorCodes, "")
    }

    fun saveData() {
        pendingSave = true
        runCatching {
            storage.save(data)
            pendingSave = false
        }.onFailure {
            warning(LanguageModule.defaultText("logs.chat-save-failed", "error" to it.message))
        }
    }

    private fun loadData() {
        val loaded = try {
            storage.load()
        } catch (ex: Exception) {
            throw IllegalStateException(LanguageModule.defaultText("logs.chat-load-failed", "error" to ex.message), ex)
        }
        data.clear()
        data.putAll(loaded)
        pendingSave = false
    }

    @SubscribeEvent
    fun onJoin(event: PlayerJoinEvent) {
        if (active.get()) data(event.player)
    }

    @SubscribeEvent
    fun onQuit(event: PlayerQuitEvent) {
        if (active.get() && pendingSave) saveData()
    }
}
