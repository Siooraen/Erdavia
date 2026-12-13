package com.erdavia.module.level

import com.erdavia.core.module.ErdaviaModule
import com.erdavia.module.item.ItemModule
import com.erdavia.module.language.LanguageModule
import com.erdavia.module.player.Player
import com.erdavia.module.player.PlayerModule
import com.erdavia.util.ActionBarUtil
import com.erdavia.util.CommandUtil.color
import org.bukkit.Bukkit
import org.bukkit.event.player.PlayerExpChangeEvent
import org.bukkit.event.player.PlayerJoinEvent
import taboolib.common.platform.event.SubscribeEvent
import taboolib.common.platform.function.submit
import taboolib.common.platform.function.warning
import taboolib.module.configuration.Config
import taboolib.module.configuration.Configuration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import org.bukkit.entity.Player as BukkitPlayer

object LevelModule : ErdaviaModule {

    const val ADMIN_PERMISSION = "erdavia.level.admin"

    override val id: String = "level"

    @Config("level.yml")
    lateinit var config: Configuration
        private set

    private val active = AtomicBoolean(false)
    private val settingsReference = AtomicReference<LevelSettings>()
    private val rewardHooks = CopyOnWriteArrayList<LevelRewardHook>()

    val settings: LevelSettings
        get() = checkNotNull(settingsReference.get()) { "Level module is not initialized." }

    val minimumLevel: Int
        get() = settings.minimumLevel

    val isActive: Boolean
        get() = active.get() && settingsReference.get()?.enabled == true

    override fun enable() {
        settingsReference.set(LevelSettings.from(config))
        active.set(true)
    }

    override fun reload() {
        config.reload()
        settingsReference.set(LevelSettings.from(config))
        if (active.get()) {
            Bukkit.getOnlinePlayers().forEach { player ->
                PlayerModule[player.uniqueId]?.let { data ->
                    if (data.activeProfileId.isNotBlank()) {
                        normalize(data)
                        synchronizeBar(player, data)
                    }
                }
            }
        }
    }

    override fun disable() {
        active.set(false)
        rewardHooks.clear()
    }

    fun registerRewardHook(hook: LevelRewardHook) {
        rewardHooks += hook
    }

    fun unregisterRewardHook(hook: LevelRewardHook) {
        rewardHooks -= hook
    }

    fun requiredExperience(level: Int): Long? {
        return if (level >= settings.maximumLevel) null else settings.requiredExperience(level)
    }

    fun addExperience(player: BukkitPlayer, amount: Long): LevelProgressResult {
        require(amount >= 0L) { "Experience amount must be non-negative." }
        val data = PlayerModule.get(player)
        normalize(data)
        var level = data.level
        var experience = saturatingAdd(data.experience, amount)
        var gainedLevels = 0
        while (level < settings.maximumLevel) {
            val required = settings.requiredExperience(level)
            if (experience < required) break
            experience -= required
            val previous = level
            level++
            gainedLevels++
            data.setLevelProgress(level, experience)
            notifyLevelUp(player, data, previous, level)
        }
        if (level >= settings.maximumLevel) experience = 0L
        data.setLevelProgress(level, experience)
        synchronizeBar(player, data)
        // Requirements are rendered per viewer. Re-project inventory and equipment
        // after the level has changed so requirement markers update immediately.
        ItemModule.refreshPlayerView(player)
        return LevelProgressResult(level, experience, gainedLevels)
    }

    fun setProgress(player: BukkitPlayer, level: Int, experience: Long): LevelProgressResult {
        require(level in settings.minimumLevel..settings.maximumLevel) {
            "Level must be between ${settings.minimumLevel} and ${settings.maximumLevel}."
        }
        require(experience >= 0L) { "Experience must be non-negative." }
        val data = PlayerModule.get(player)
        data.setLevelProgress(level, if (level == settings.maximumLevel) 0L else experience)
        normalize(data)
        synchronizeBar(player, data)
        ItemModule.refreshPlayerView(player)
        return LevelProgressResult(data.level, data.experience, 0)
    }

    fun synchronizeBar(player: BukkitPlayer, data: Player = PlayerModule.get(player)) {
        if (!isActive || !settings.vanillaBar.enabled) return
        normalize(data)
        player.level = data.level
        player.exp = if (data.level >= settings.maximumLevel) {
            settings.vanillaBar.maxLevelProgress
        } else {
            (data.experience.toDouble() / settings.requiredExperience(data.level).toDouble())
                .coerceIn(0.0, 1.0)
                .toFloat()
        }
    }

    fun normalize(data: Player) {
        var level = data.level.coerceIn(settings.minimumLevel, settings.maximumLevel)
        var experience = data.experience.coerceAtLeast(0L)
        while (level < settings.maximumLevel) {
            val required = settings.requiredExperience(level)
            if (experience < required) break
            experience -= required
            level++
        }
        if (level >= settings.maximumLevel) experience = 0L
        data.setLevelProgress(level, experience)
    }

    @SubscribeEvent
    fun onJoin(event: PlayerJoinEvent) {
        if (!active.get()) return
        submit(delay = 1L) {
            PlayerModule.getOrNull(event.player)?.let { synchronizeBar(event.player, it) }
        }
    }

    @SubscribeEvent
    fun onExperience(event: PlayerExpChangeEvent) {
        if (!isActive || !settings.vanillaBar.captureVanillaExperience || event.amount <= 0) return
        if (PlayerModule.getOrNull(event.player) == null) {
            event.amount = 0
            return
        }
        val amount = event.amount.toLong()
        event.amount = 0
        addExperience(event.player, amount)
    }

    private fun notifyLevelUp(player: BukkitPlayer, data: Player, previous: Int, current: Int) {
        val replacements = mapOf(
            "old-level" to previous.toString(),
            "level" to current.toString(),
            "experience" to data.experience.toString(),
            "required" to (requiredExperience(current)?.toString() ?: "0"),
        )
        settings.levelUpEffects(current).forEach { effect ->
            runCatching {
                when (effect) {
                    is MessageLevelUpEffect -> player.sendMessage(render(player, effect.text, replacements))
                    is ActionBarLevelUpEffect -> ActionBarUtil.send(player, render(player, effect.text, replacements))
                    is TitleLevelUpEffect -> player.sendTitle(
                        render(player, effect.title, replacements),
                        render(player, effect.subtitle, replacements),
                        effect.fadeIn,
                        effect.stay,
                        effect.fadeOut,
                    )
                }
            }.onFailure {
                warning(LanguageModule.defaultText("logs.level-effect-failed", "error" to it.message))
            }
        }
        val context = LevelUpContext(player, data, previous, current)
        rewardHooks.forEach { hook ->
            runCatching { hook.onLevelUp(context) }
                .onFailure { warning(LanguageModule.defaultText("logs.level-reward-failed", "error" to it.message)) }
        }
    }

    private fun render(player: BukkitPlayer, text: String, replacements: Map<String, String>): String {
        return color(replacements.entries.fold(LanguageModule.resolve(player, text)) { result, (key, value) ->
            result.replace("{$key}", value)
        })
    }

    private fun saturatingAdd(first: Long, second: Long): Long {
        return if (Long.MAX_VALUE - first < second) Long.MAX_VALUE else first + second
    }
}

data class LevelProgressResult(
    val level: Int,
    val experience: Long,
    val gainedLevels: Int,
)
