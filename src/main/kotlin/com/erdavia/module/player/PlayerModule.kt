package com.erdavia.module.player

import com.erdavia.core.module.ErdaviaModule
import com.erdavia.module.currency.CurrencyModule
import com.erdavia.module.item.ItemModule
import com.erdavia.module.language.LanguageModule
import com.erdavia.module.level.LevelModule
import com.erdavia.module.player.storage.PlayerStorage
import com.erdavia.module.player.storage.YamlPlayerStorage
import com.erdavia.util.CommandUtil.localized
import org.bukkit.Bukkit
import org.bukkit.ChatColor
import org.bukkit.attribute.Attribute
import org.bukkit.event.player.PlayerCommandPreprocessEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import taboolib.common.platform.event.SubscribeEvent
import taboolib.common.platform.function.getDataFolder
import taboolib.common.platform.function.submit
import taboolib.common.platform.function.warning
import taboolib.common.platform.service.PlatformExecutor
import taboolib.module.configuration.Config
import taboolib.module.configuration.Configuration
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import org.bukkit.entity.Player as BukkitPlayer

object PlayerModule : ErdaviaModule {

    override val id: String = "player"

    @Config("player.yml")
    lateinit var config: Configuration
        private set

    private val onlinePlayers = ConcurrentHashMap<UUID, Player>()
    private val playersWithoutProfiles = ConcurrentHashMap.newKeySet<UUID>()
    private val selectionRequired = ConcurrentHashMap.newKeySet<UUID>()
    private val initialLoginSelection = ConcurrentHashMap.newKeySet<UUID>()
    /** Players who intentionally left the active profile while browsing /profile. */
    private val detachedProfiles = ConcurrentHashMap.newKeySet<UUID>()
    private lateinit var storage: PlayerStorage
    private lateinit var settings: PlayerSettings
    private var staminaTask: PlatformExecutor.PlatformTask? = null
    private var autosaveTask: PlatformExecutor.PlatformTask? = null
    private var trashTask: PlatformExecutor.PlatformTask? = null

    val currentSettings: PlayerSettings
        get() = settings

    override fun enable() {
        storage = YamlPlayerStorage(File(getDataFolder(), "players"))
        settings = PlayerSettings.from(config)
        Bukkit.getOnlinePlayers().forEach { player -> prepareLogin(player) }
        restartTasks()
    }

    override fun reload() {
        config.reload()
        val candidate = PlayerSettings.from(config)
        PlayerProfileMenu.closeAll()
        PlayerProfileInputController.cancelAll()
        settings = candidate
        restartTasks()
        Bukkit.getOnlinePlayers().filter(::requiresProfileSelection).forEach(PlayerProfileMenu::openRequired)
    }

    override fun disable() {
        val detachedAtShutdown = detachedProfiles.toSet()
        trashTask?.cancel()
        trashTask = null
        staminaTask?.cancel()
        staminaTask = null
        autosaveTask?.cancel()
        autosaveTask = null
        selectionRequired.clear()
        initialLoginSelection.clear()
        playersWithoutProfiles.clear()
        PlayerProfileMenu.closeAll()
        PlayerProfileInputController.cancelAll()
        Bukkit.getOnlinePlayers().forEach { bukkitPlayer ->
            onlinePlayers[bukkitPlayer.uniqueId]?.let {
                if (bukkitPlayer.uniqueId !in detachedAtShutdown) synchronizeActiveProfile(bukkitPlayer, it)
            }
        }
        onlinePlayers.values.forEach(::saveSafely)
        detachedProfiles.clear()
        onlinePlayers.clear()
    }

    operator fun get(uniqueId: UUID): Player? = onlinePlayers[uniqueId]

    fun get(bukkitPlayer: BukkitPlayer): Player = getOrNull(bukkitPlayer)
        ?: error("Player ${bukkitPlayer.uniqueId} has not created a profile yet.")

    fun getOrNull(bukkitPlayer: BukkitPlayer): Player? {
        if (bukkitPlayer.uniqueId in detachedProfiles || bukkitPlayer.uniqueId in selectionRequired) return null
        onlinePlayers[bukkitPlayer.uniqueId]?.let { return it }
        if (bukkitPlayer.uniqueId in playersWithoutProfiles) return null
        return loadOnlinePlayer(bukkitPlayer)
    }

    /** Account aggregate lookup that remains available while the player is in the selector. */
    fun accountData(bukkitPlayer: BukkitPlayer): Player? = onlinePlayers[bukkitPlayer.uniqueId]
        ?: load(bukkitPlayer.uniqueId)

    fun hasAttachedProfile(bukkitPlayer: BukkitPlayer): Boolean =
        onlinePlayers.containsKey(bukkitPlayer.uniqueId) && bukkitPlayer.uniqueId !in detachedProfiles &&
            bukkitPlayer.uniqueId !in selectionRequired

    fun requiresProfileSelection(player: BukkitPlayer): Boolean = player.uniqueId in selectionRequired

    /** Saves the active profile and removes its live inventory from the player until a profile is selected. */
    fun enterProfileSelection(player: BukkitPlayer) {
        if (player.uniqueId in selectionRequired && player.uniqueId in detachedProfiles) return
        val data = accountData(player) ?: run {
            selectionRequired += player.uniqueId
            detachedProfiles += player.uniqueId
            return
        }
        synchronizeActiveProfile(player, data)
        saveSafely(data)
        selectionRequired += player.uniqueId
        detachedProfiles += player.uniqueId
        clearDetachedState(player)
    }

    fun completeProfileSelection(player: BukkitPlayer) {
        if (selectionRequired.remove(player.uniqueId)) {
            detachedProfiles.remove(player.uniqueId)
            val initialLogin = initialLoginSelection.remove(player.uniqueId)
            Bukkit.getPluginManager().callEvent(PlayerProfileSelectedEvent(player, initialLogin))
        }
    }

    fun language(uniqueId: UUID): String? = onlinePlayers[uniqueId]?.language

    fun setLanguage(bukkitPlayer: BukkitPlayer, language: String) {
        val player = getOrNull(bukkitPlayer) ?: return
        player.setLanguage(language)
        saveSafely(player)
    }

    fun load(uniqueId: UUID): Player? {
        return onlinePlayers[uniqueId] ?: runCatching { storage.load(uniqueId) }
            .onFailure {
                warning(LanguageModule.defaultText("logs.player-load-failed", "player" to uniqueId, "error" to it.message))
            }
            .getOrNull()
    }

    fun save(player: Player) {
        storage.save(player)
    }

    fun online(): Collection<Player> = onlinePlayers.values.toList()

    fun accountIds(): List<UUID> = storage.accountIds()

    /** Strict lookup used by data validation; failures must not look like an empty account. */
    fun loadStrict(uniqueId: UUID): Player? = onlinePlayers[uniqueId] ?: storage.load(uniqueId)

    fun grantBadge(uniqueId: UUID, badgeId: String): Boolean {
        val player = load(uniqueId) ?: return false
        if (!player.grantBadge(badgeId)) return false
        saveSafely(player)
        return true
    }

    fun revokeBadge(uniqueId: UUID, badgeId: String): Boolean {
        val player = load(uniqueId) ?: return false
        if (!player.revokeBadge(badgeId)) return false
        saveSafely(player)
        return true
    }

    fun switchProfile(bukkitPlayer: BukkitPlayer, requestedId: String): PlayerProfileOperationResult {
        val id = runCatching { Player.normalizeProfileId(requestedId) }
            .getOrElse { return PlayerProfileOperationResult.InvalidId }
        val data = accountData(bukkitPlayer) ?: return PlayerProfileOperationResult.NoActiveProfile
        if (!data.hasProfile(id)) return PlayerProfileOperationResult.Missing
        val detached = bukkitPlayer.uniqueId in detachedProfiles || bukkitPlayer.uniqueId in selectionRequired
        if (data.activeProfileId == id && !detached) return PlayerProfileOperationResult.AlreadyActive
        if (!bukkitPlayer.itemOnCursor.type.isAir) return PlayerProfileOperationResult.InventoryBusy
        bukkitPlayer.closeInventory()
        if (!detached) synchronizeActiveProfile(bukkitPlayer, data)
        val before = data.snapshot()
        check(data.activateProfile(id))
        LevelModule.normalize(data)
        applyActiveProfile(data, bukkitPlayer)
        ItemModule.refreshPlayerView(bukkitPlayer)
        return persistOrRollback(bukkitPlayer, data, before) {
            detachedProfiles.remove(bukkitPlayer.uniqueId)
            completeProfileSelection(bukkitPlayer)
            PlayerProfileOperationResult.Success(id)
        }
    }

    fun createProfile(
        bukkitPlayer: BukkitPlayer,
        requestedName: String,
        playerClass: PlayerClass,
    ): PlayerProfileOperationResult {
        val id = UUID.randomUUID().toString()
        val name = runCatching { Player.normalizeProfileName(requestedName) }
            .getOrElse { return PlayerProfileOperationResult.InvalidName }
        if (name.length > settings.profileNameMaximumLength) return PlayerProfileOperationResult.InvalidName
        val data = accountData(bukkitPlayer)
            ?: return createInitialProfile(bukkitPlayer, id, name, playerClass)
        if (data.profileCount() >= settings.maximumProfiles) return PlayerProfileOperationResult.Limit
        if (!bukkitPlayer.itemOnCursor.type.isAir) return PlayerProfileOperationResult.InventoryBusy
        if (bukkitPlayer.uniqueId !in detachedProfiles) synchronizeActiveProfile(bukkitPlayer, data)
        val before = data.snapshot()
        check(data.createProfile(newProfile(id, name, playerClass, PlayerInventorySnapshot.EMPTY, data.nextCreationOrder())))
        return persistOrRollback(bukkitPlayer, data, before) {
            PlayerProfileOperationResult.Success(id)
        }
    }

    /** Creates an automatically named profile after the player explicitly chooses a class. */
    fun createGeneratedProfile(
        bukkitPlayer: BukkitPlayer,
        playerClass: PlayerClass,
    ): PlayerProfileOperationResult {
        val data = accountData(bukkitPlayer)
        if (data == null) {
            return createInitialProfile(
                bukkitPlayer,
                UUID.randomUUID().toString(),
            profileNameForClass(bukkitPlayer, playerClass),
                playerClass,
            )
        }
        if (data.profileCount() >= settings.maximumProfiles) return PlayerProfileOperationResult.Limit
        val name = profileNameForClass(bukkitPlayer, playerClass)
        return createProfile(bukkitPlayer, name, playerClass)
    }

    fun renameProfile(
        bukkitPlayer: BukkitPlayer,
        requestedId: String,
        requestedName: String,
    ): PlayerProfileOperationResult {
        val id = runCatching { Player.normalizeProfileId(requestedId) }
            .getOrElse { return PlayerProfileOperationResult.InvalidId }
        val name = runCatching { Player.normalizeProfileName(requestedName) }
            .getOrElse { return PlayerProfileOperationResult.InvalidName }
        if (name.length > settings.profileNameMaximumLength) return PlayerProfileOperationResult.InvalidName
        val data = accountData(bukkitPlayer) ?: return PlayerProfileOperationResult.NoActiveProfile
        if (!data.hasProfile(id)) return PlayerProfileOperationResult.Missing
        synchronizeActiveProfile(bukkitPlayer, data)
        val before = data.snapshot()
        check(data.renameProfile(id, name))
        return persistOrRollback(bukkitPlayer, data, before) {
            PlayerProfileOperationResult.Success(id)
        }
    }

    fun deleteProfile(bukkitPlayer: BukkitPlayer, requestedId: String): PlayerProfileOperationResult {
        val id = runCatching { Player.normalizeProfileId(requestedId) }
            .getOrElse { return PlayerProfileOperationResult.InvalidId }
        val data = accountData(bukkitPlayer) ?: return PlayerProfileOperationResult.NoActiveProfile
        if (!data.hasProfile(id)) return PlayerProfileOperationResult.Missing
        val now = System.currentTimeMillis()
        if (data.trash().count { it.expiresAt > now } >= settings.trash.maximumEntries) {
            return PlayerProfileOperationResult.TrashFull
        }
        synchronizeActiveProfile(bukkitPlayer, data)
        val before = data.snapshot()
        data.expireTrash(now)
        check(data.recycleProfile(id, Math.addExact(now, settings.trash.retentionMillis)))
        return persistOrRollback(bukkitPlayer, data, before) {
            PlayerProfileOperationResult.Success(id)
        }
    }

    fun restoreProfile(bukkitPlayer: BukkitPlayer, id: String): PlayerProfileOperationResult {
        val data = accountData(bukkitPlayer) ?: return PlayerProfileOperationResult.NoActiveProfile
        val entry = data.trash().firstOrNull { it.profile.id == id } ?: return PlayerProfileOperationResult.Missing
        if (entry.expiresAt <= System.currentTimeMillis()) return PlayerProfileOperationResult.Expired
        if (data.profileCount() >= settings.maximumProfiles) return PlayerProfileOperationResult.Limit
        synchronizeActiveProfile(bukkitPlayer, data)
        val before = data.snapshot()
        check(data.restoreProfile(id))
        return persistOrRollback(bukkitPlayer, data, before) { PlayerProfileOperationResult.Success(id) }
    }

    fun updatePlayerClass(
        bukkitPlayer: BukkitPlayer,
        playerClass: PlayerClass,
    ): PlayerProfileOperationResult {
        val data = getOrNull(bukkitPlayer) ?: return PlayerProfileOperationResult.NoActiveProfile
        synchronizeActiveProfile(bukkitPlayer, data)
        val before = data.snapshot()
        data.setPlayerClass(playerClass)
        ItemModule.refreshPlayerView(bukkitPlayer)
        return persistOrRollback(bukkitPlayer, data, before) {
            PlayerProfileOperationResult.Success(data.activeProfileId)
        }
    }

    fun updateSkillPoints(
        bukkitPlayer: BukkitPlayer,
        skillId: String,
        points: Int,
    ): PlayerProfileOperationResult {
        val data = getOrNull(bukkitPlayer) ?: return PlayerProfileOperationResult.NoActiveProfile
        synchronizeActiveProfile(bukkitPlayer, data)
        val before = data.snapshot()
        data.setSkillPoints(skillId, points)
        ItemModule.refreshPlayerView(bukkitPlayer)
        return persistOrRollback(bukkitPlayer, data, before) {
            PlayerProfileOperationResult.Success(data.activeProfileId)
        }
    }

    fun applyHealth(player: Player, bukkitPlayer: BukkitPlayer) {
        val attribute = bukkitPlayer.getAttribute(Attribute.MAX_HEALTH)
        attribute?.baseValue = player.maxHealth
        val actualMaximum = attribute?.value ?: player.maxHealth
        bukkitPlayer.health = player.health.coerceIn(0.0, actualMaximum)
    }

    @SubscribeEvent
    fun onJoin(event: PlayerJoinEvent) {
        prepareLogin(event.player)
    }

    @SubscribeEvent
    fun onCommand(event: PlayerCommandPreprocessEvent) {
        if (!requiresProfileSelection(event.player)) return
        event.isCancelled = true
        event.player.localized("player.profile.selection-required")
        submit(delay = 1L) {
            if (event.player.isOnline && requiresProfileSelection(event.player)) {
                PlayerProfileMenu.openRequired(event.player)
            }
        }
    }

    @SubscribeEvent
    fun onQuit(event: PlayerQuitEvent) {
        val detached = event.player.uniqueId in detachedProfiles
        initialLoginSelection.remove(event.player.uniqueId)
        selectionRequired.remove(event.player.uniqueId)
        detachedProfiles.remove(event.player.uniqueId)
        playersWithoutProfiles.remove(event.player.uniqueId)
        PlayerProfileMenu.forget(event.player.uniqueId)
        PlayerProfileInputController.cancel(event.player.uniqueId)
        val data = onlinePlayers.remove(event.player.uniqueId) ?: return
        if (!detached) synchronizeActiveProfile(event.player, data)
        saveSafely(data)
    }

    private fun prepareLogin(bukkitPlayer: BukkitPlayer) {
        val data = loadOnlinePlayer(bukkitPlayer)
        if (data == null) {
            playersWithoutProfiles += bukkitPlayer.uniqueId
            detachedProfiles += bukkitPlayer.uniqueId
        } else {
            detachedProfiles += bukkitPlayer.uniqueId
        }
        clearDetachedState(bukkitPlayer)
        selectionRequired += bukkitPlayer.uniqueId
        initialLoginSelection += bukkitPlayer.uniqueId
        submit(delay = 1L) {
            if (bukkitPlayer.isOnline && requiresProfileSelection(bukkitPlayer)) {
                PlayerProfileMenu.openRequired(bukkitPlayer)
            }
        }
    }

    private fun loadOnlinePlayer(bukkitPlayer: BukkitPlayer): Player? {
        onlinePlayers[bukkitPlayer.uniqueId]?.let { return it }
        val loaded = storage.load(bukkitPlayer.uniqueId) ?: return null
        require(LanguageModule.canonicalId(loaded.language) == loaded.language) {
            "Player ${loaded.uniqueId} has unsupported language '${loaded.language}'."
        }
        loaded.updateName(bukkitPlayer.name)
        if (loaded.activeProfileId.isNotBlank()) LevelModule.normalize(loaded)
        onlinePlayers[bukkitPlayer.uniqueId] = loaded
        playersWithoutProfiles.remove(bukkitPlayer.uniqueId)
        return loaded
    }

    private fun createInitialProfile(
        bukkitPlayer: BukkitPlayer,
        id: String,
        name: String,
        playerClass: PlayerClass,
    ): PlayerProfileOperationResult {
        val profile = PlayerProfileSnapshot(
            id = id,
            creationOrder = 1L,
            displayName = name,
            playerClass = playerClass,
            level = LevelModule.minimumLevel,
            experience = 0L,
            health = settings.defaultMaxHealth,
            maxHealth = settings.defaultMaxHealth,
            mana = settings.defaultMaxMana,
            maxMana = settings.defaultMaxMana,
            stamina = settings.defaultMaxStamina,
            maxStamina = settings.defaultMaxStamina,
            skillPoints = settings.defaultSkillPoints,
            inventory = PlayerInventorySnapshot.EMPTY,
        )
        val data = Player(
            uniqueId = bukkitPlayer.uniqueId,
            name = bukkitPlayer.name,
            language = LanguageModule.defaultLanguageId(),
            currency = CurrencyModule.settings.defaultBalance,
            activeProfileId = profile.id,
            profiles = listOf(profile),
        )
        return runCatching {
            storage.save(data)
            onlinePlayers[bukkitPlayer.uniqueId] = data
            playersWithoutProfiles.remove(bukkitPlayer.uniqueId)
            detachedProfiles += bukkitPlayer.uniqueId
            selectionRequired += bukkitPlayer.uniqueId
            PlayerProfileOperationResult.Success(profile.id)
        }.getOrElse { error ->
            warning(
                LanguageModule.defaultText(
                    "logs.player-profile-operation-failed",
                    "player" to bukkitPlayer.uniqueId,
                    "error" to (error.message ?: error.javaClass.simpleName),
                ),
            )
            PlayerProfileOperationResult.StorageFailure
        }
    }

    private fun newProfile(
        id: String,
        name: String,
        playerClass: PlayerClass,
        inventory: PlayerInventorySnapshot,
        creationOrder: Long,
    ): PlayerProfileSnapshot = PlayerProfileSnapshot(
        id = id,
        creationOrder = creationOrder,
        displayName = name,
        playerClass = playerClass,
        level = LevelModule.minimumLevel,
        experience = 0L,
        health = settings.defaultMaxHealth,
        maxHealth = settings.defaultMaxHealth,
        mana = settings.defaultMaxMana,
        maxMana = settings.defaultMaxMana,
        stamina = settings.defaultMaxStamina,
        maxStamina = settings.defaultMaxStamina,
        skillPoints = settings.defaultSkillPoints,
        inventory = inventory,
    )

    private fun applyActiveProfile(data: Player, bukkitPlayer: BukkitPlayer) {
        data.inventorySnapshot().apply(bukkitPlayer)
        applyHealth(data, bukkitPlayer)
        LevelModule.synchronizeBar(bukkitPlayer, data)
    }

    private fun synchronizeActiveProfile(bukkitPlayer: BukkitPlayer, data: Player = get(bukkitPlayer)) {
        if (bukkitPlayer.uniqueId in detachedProfiles) return
        data.updateName(bukkitPlayer.name)
        data.setHealth(bukkitPlayer.health)
        data.setInventorySnapshot(PlayerInventorySnapshot.capture(bukkitPlayer))
    }

    private fun persistOrRollback(
        bukkitPlayer: BukkitPlayer,
        data: Player,
        before: PlayerSnapshot,
        success: () -> PlayerProfileOperationResult,
    ): PlayerProfileOperationResult {
        return runCatching {
            storage.save(data)
            success()
        }.getOrElse { error ->
            data.restore(before)
            if (bukkitPlayer.uniqueId in detachedProfiles || bukkitPlayer.uniqueId in selectionRequired) {
                clearDetachedState(bukkitPlayer)
            } else {
                applyActiveProfile(data, bukkitPlayer)
            }
            warning(
                LanguageModule.defaultText(
                    "logs.player-profile-operation-failed",
                    "player" to bukkitPlayer.uniqueId,
                    "error" to (error.message ?: error.javaClass.simpleName),
                ),
            )
            PlayerProfileOperationResult.StorageFailure
        }
    }

    private fun restartTasks() {
        trashTask?.cancel()
        val pendingCleanup = java.util.ArrayDeque<UUID>()
        var nextSweepAt = 0L
        // Bound offline cleanup to one account per tick rather than scanning/loading everyone in one tick.
        trashTask = submit(period = 1L) {
            val now = System.currentTimeMillis()
            if (pendingCleanup.isEmpty() && now >= nextSweepAt) {
                pendingCleanup.addAll(storage.accountIds())
                nextSweepAt = now + settings.trash.cleanupPeriodTicks * 50L
            }
            val account = pendingCleanup.pollFirst() ?: return@submit
            runCatching {
                val data = loadStrict(account) ?: return@runCatching
                synchronized(data) {
                    Bukkit.getPlayer(account)?.let { if (account !in detachedProfiles) synchronizeActiveProfile(it, data) }
                    val before = data.snapshot()
                    if (data.expireTrash(now)) {
                        try { storage.save(data) } catch (error: Exception) {
                            data.restore(before)
                            throw error
                        }
                    }
                }
            }.onFailure {
                warning(LanguageModule.defaultText("logs.player-save-failed", "player" to account, "error" to it.message))
            }
        }
        staminaTask?.cancel()
        autosaveTask?.cancel()
        staminaTask = submit(period = settings.staminaPeriodTicks) {
            Bukkit.getOnlinePlayers().forEach { bukkitPlayer ->
                if (!hasAttachedProfile(bukkitPlayer)) return@forEach
                val data = onlinePlayers[bukkitPlayer.uniqueId] ?: return@forEach
                data.setHealth(bukkitPlayer.health)
                updateStamina(bukkitPlayer, data)
            }
        }
        autosaveTask = if (settings.autosaveEnabled) {
            val pending = java.util.ArrayDeque<UUID>()
            var nextSaveAt = System.currentTimeMillis() + settings.autosavePeriodTicks * 50L
            submit(period = 1L) {
                val now = System.currentTimeMillis()
                if (pending.isEmpty() && now >= nextSaveAt) {
                    pending.addAll(onlinePlayers.keys)
                    nextSaveAt = now + settings.autosavePeriodTicks * 50L
                }
                val account = pending.pollFirst() ?: return@submit
                val bukkitPlayer = Bukkit.getPlayer(account) ?: return@submit
                val data = onlinePlayers[account] ?: return@submit
                if (account !in detachedProfiles) synchronizeActiveProfile(bukkitPlayer, data)
                saveSafely(data)
            }
        } else {
            null
        }
    }

    private fun updateStamina(bukkitPlayer: BukkitPlayer, data: Player) {
        if (!settings.staminaEnabled) return
        if (bukkitPlayer.isSprinting) {
            if (!data.consumeStamina(settings.staminaDrain)) bukkitPlayer.isSprinting = false
        } else {
            data.addStamina(settings.staminaRegeneration)
        }
    }

    /** Removes all profile-owned live state while the mandatory selector is open. */
    private fun clearDetachedState(player: BukkitPlayer) {
        PlayerInventorySnapshot.EMPTY.apply(player)
        player.isSprinting = false
        player.level = 0
        player.exp = 0.0f
        player.totalExperience = 0
        player.getAttribute(Attribute.MAX_HEALTH)?.baseValue = 20.0
        player.health = 20.0.coerceAtMost(player.getAttribute(Attribute.MAX_HEALTH)?.value ?: 20.0)
        player.updateInventory()
    }

    private fun saveSafely(player: Player) {
        runCatching { storage.save(player) }
            .onFailure {
                warning(
                    LanguageModule.defaultText(
                        "logs.player-save-failed",
                        "player" to player.uniqueId,
                        "error" to it.message,
                    ),
                )
            }
    }

    private fun profileNameForClass(player: BukkitPlayer, playerClass: PlayerClass): String {
        val visible = ChatColor.stripColor(LanguageModule.text(player, "item.classes.${playerClass.id}"))
            ?.trim()
            ?.takeIf(String::isNotEmpty)
            ?: playerClass.id
        return visible.take(settings.profileNameMaximumLength)
    }
}

sealed interface PlayerProfileOperationResult {
    data class Success(val profileId: String) : PlayerProfileOperationResult
    data object InvalidId : PlayerProfileOperationResult
    data object InvalidName : PlayerProfileOperationResult
    data object Missing : PlayerProfileOperationResult
    data object Limit : PlayerProfileOperationResult
    data object ActiveDelete : PlayerProfileOperationResult
    data object TrashFull : PlayerProfileOperationResult
    data object Expired : PlayerProfileOperationResult
    data object InventoryBusy : PlayerProfileOperationResult
    data object AlreadyActive : PlayerProfileOperationResult
    data object NoActiveProfile : PlayerProfileOperationResult
    data object StorageFailure : PlayerProfileOperationResult
}
