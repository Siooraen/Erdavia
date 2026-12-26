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
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import taboolib.common.platform.event.EventPriority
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
    private val pendingSaves = ConcurrentHashMap<UUID, Player>()
    private var saveRetry: PlatformExecutor.PlatformTask? = null
    // Accounts remain addressable for shared balances and language while profiles are detached.
    private enum class Selection { LOGIN, BROWSING, LOAD_FAILED }
    private val selection = ConcurrentHashMap<UUID, Selection>()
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
        saveRetry = submit(period = 100L) {
            pendingSaves.values.toList().forEach { data ->
                if (pendingSaves[data.uniqueId] === data) saveSafely(data)
            }
        }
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
        saveRetry?.cancel()
        saveRetry = null
        trashTask?.cancel()
        trashTask = null
        staminaTask?.cancel()
        staminaTask = null
        autosaveTask?.cancel()
        autosaveTask = null
        PlayerProfileMenu.closeAll()
        PlayerProfileInputController.cancelAll()
        Bukkit.getOnlinePlayers().forEach { bukkitPlayer ->
            onlinePlayers[bukkitPlayer.uniqueId]?.let {
                synchronizeActiveProfile(bukkitPlayer, it)
            }
        }
        onlinePlayers.values.forEach(::saveSafely)
        pendingSaves.values.toList().forEach(::saveSafely)
        selection.clear()
        onlinePlayers.clear()
        AccountDirectory.clear()
    }

    /** Only callers that have an attached, playable profile can read profile-scoped properties. */
    operator fun get(uniqueId: UUID): Player? =
        if (selection.containsKey(uniqueId)) null else onlinePlayers[uniqueId]?.takeIf { it.activeProfileId.isNotEmpty() }

    fun get(bukkitPlayer: BukkitPlayer): Player = getOrNull(bukkitPlayer)
        ?: error("Player ${bukkitPlayer.uniqueId} has no attached profile.")

    fun getOrNull(bukkitPlayer: BukkitPlayer): Player? = get(bukkitPlayer.uniqueId)

    fun accountData(bukkitPlayer: BukkitPlayer): Player? = onlinePlayers[bukkitPlayer.uniqueId]

    fun hasAttachedProfile(bukkitPlayer: BukkitPlayer): Boolean = getOrNull(bukkitPlayer) != null

    fun requiresProfileSelection(player: BukkitPlayer): Boolean = selection.containsKey(player.uniqueId)

    /** Detach only after saving the live inventory. A failed write must leave the player in the game. */
    fun enterProfileSelection(player: BukkitPlayer): Boolean {
        val id = player.uniqueId
        selection[id]?.let { return it != Selection.LOAD_FAILED }
        val data = onlinePlayers[id] ?: return false
        if (!player.itemOnCursor.type.isAir) {
            player.localized("player.profile.inventory-busy")
            return false
        }
        player.closeInventory()
        synchronizeActiveProfile(player, data)
        if (!saveSafely(data)) {
            player.localized("player.profile.storage-failure")
            return false
        }
        selection[id] = Selection.BROWSING
        clearDetachedState(player)
        return true
    }

    private fun completeProfileSelection(player: BukkitPlayer) {
        val reason = selection.remove(player.uniqueId)
        ItemModule.refreshPlayerView(player)
        if (reason != null) {
            Bukkit.getPluginManager().callEvent(PlayerProfileSelectedEvent(player, reason == Selection.LOGIN))
        }
    }

    fun language(uniqueId: UUID): String? = onlinePlayers[uniqueId]?.language

    fun setLanguage(bukkitPlayer: BukkitPlayer, language: String): Boolean {
        val player = getOrNull(bukkitPlayer) ?: return false
        val previous = player.language
        if (previous == language) return true
        player.setLanguage(language)
        if (saveSafely(player)) return true
        player.setLanguage(previous)
        return false
    }

    fun load(uniqueId: UUID): Player? {
        return runCatching { loadStrict(uniqueId) }
            .onFailure {
                warning(LanguageModule.defaultText("logs.player-load-failed", "player" to uniqueId, "error" to it.message))
            }
            .getOrNull()
    }

    fun save(player: Player) {
        storage.save(player)
        AccountDirectory.record(player)
        pendingSaves.remove(player.uniqueId, player)
    }

    fun online(): Collection<Player> = onlinePlayers.values.toList()

    fun accountIds(): List<UUID> = storage.accountIds()

    /** Reuse the startup / reload validation pass to index offline accounts, including pending writes. */
    internal fun validateAccounts(validate: (PlayerSnapshot) -> Unit) {
        val ids = storage.accountIds().toMutableSet().apply {
            addAll(onlinePlayers.keys)
            addAll(pendingSaves.keys)
        }
        for (id in ids) {
            val account = loadStrict(id) ?: continue
            validate(account.snapshot())
            AccountDirectory.record(account)
        }
        AccountDirectory.retain(ids)
    }

    /** Strict lookup used by data validation; failures must not look like an empty account. */
    fun loadStrict(uniqueId: UUID): Player? = onlinePlayers[uniqueId] ?: pendingSaves[uniqueId] ?: storage.load(uniqueId)

    fun grantBadge(uniqueId: UUID, badgeId: String): Boolean {
        val player = load(uniqueId) ?: return false
        if (!player.grantBadge(badgeId)) return false
        if (saveSafely(player)) return true
        player.revokeBadge(badgeId)
        return false
    }

    fun revokeBadge(uniqueId: UUID, badgeId: String): Boolean {
        val player = load(uniqueId) ?: return false
        if (!player.revokeBadge(badgeId)) return false
        if (saveSafely(player)) return true
        player.grantBadge(badgeId)
        return false
    }

    fun switchProfile(bukkitPlayer: BukkitPlayer, requestedId: String): PlayerProfileOperationResult {
        val id = runCatching { Player.normalizeProfileId(requestedId) }
            .getOrElse { return PlayerProfileOperationResult.InvalidId }
        val data = accountData(bukkitPlayer) ?: return PlayerProfileOperationResult.NoActiveProfile
        if (!data.hasProfile(id)) return PlayerProfileOperationResult.Missing
        val detached = requiresProfileSelection(bukkitPlayer)
        if (data.activeProfileId == id && !detached) return PlayerProfileOperationResult.AlreadyActive
        if (!bukkitPlayer.itemOnCursor.type.isAir) return PlayerProfileOperationResult.InventoryBusy
        bukkitPlayer.closeInventory()
        if (!detached) synchronizeActiveProfile(bukkitPlayer, data)
        val before = data.snapshot()
        return persistOrRollback(bukkitPlayer, data, before, apply = {
            check(data.activateProfile(id))
            // A client can quit on the death screen. Reapplying zero health would kill
            // the player again after restoring the post-death inventory.
            if (data.health <= 0.0) data.setHealth(data.maxHealth)
            LevelModule.normalize(data)
            applyActiveProfile(data, bukkitPlayer)
        }) {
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
        synchronizeActiveProfile(bukkitPlayer, data)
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
    ): PlayerProfileOperationResult =
        createProfile(bukkitPlayer, profileNameForClass(bukkitPlayer, playerClass), playerClass)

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
        if (!requiresProfileSelection(bukkitPlayer) && data.activeProfileId == id) {
            return PlayerProfileOperationResult.ActiveDelete
        }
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
        return persistOrRollback(bukkitPlayer, data, before) {
            ItemModule.refreshPlayerView(bukkitPlayer)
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
        return persistOrRollback(bukkitPlayer, data, before) {
            ItemModule.refreshPlayerView(bukkitPlayer)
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

    // UI listeners return crafting and identification inputs before this final snapshot.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    fun onQuit(event: PlayerQuitEvent) {
        val player = event.player
        val id = player.uniqueId
        PlayerProfileMenu.forget(player)
        PlayerProfileInputController.cancel(id)
        val detached = selection.containsKey(id)
        val data = onlinePlayers[id]
        try {
            if (data == null) return
            if (!detached) {
                val remaining = DisconnectInventory.collect(player)
                data.updateName(player.name)
                data.setHealth(player.health)
                data.setInventorySnapshot(PlayerInventorySnapshot.capture(player, remaining))
            }
            if (!saveSafely(data)) {
                pendingSaves[id] = data
                AccountDirectory.record(data)
            }
        } finally {
            onlinePlayers.remove(id)
            selection.remove(id)
            DisconnectInventory.forget(id)
        }
    }

    private fun prepareLogin(player: BukkitPlayer) {
        val id = player.uniqueId
        selection[id] = Selection.LOGIN
        try {
            (pendingSaves[id] ?: storage.load(id))?.let { data ->
                data.updateName(player.name)
                if (data.activeProfileId.isNotBlank()) LevelModule.normalize(data)
                onlinePlayers[id] = data
                AccountDirectory.record(data)
                pendingSaves.remove(id, data)
            }
        } catch (ex: Exception) {
            // An unreadable account must never become a fresh account and overwrite the existing one.
            selection[id] = Selection.LOAD_FAILED
            warning(LanguageModule.defaultText("logs.player-load-failed", "player" to id, "error" to ex.message))
            player.kickPlayer(LanguageModule.defaultText("player.data-unavailable"))
            return
        }
        clearDetachedState(player)
        submit(delay = 1L) {
            if (player.isOnline && selection[id] == Selection.LOGIN) PlayerProfileMenu.openRequired(player)
        }
    }

    private fun createInitialProfile(
        bukkitPlayer: BukkitPlayer,
        id: String,
        name: String,
        playerClass: PlayerClass,
    ): PlayerProfileOperationResult {
        if (selection[bukkitPlayer.uniqueId] != Selection.LOGIN) return PlayerProfileOperationResult.StorageFailure
        val profile = newProfile(id, name, playerClass, PlayerInventorySnapshot.EMPTY, 1L)
        val data = Player(
            uniqueId = bukkitPlayer.uniqueId,
            name = bukkitPlayer.name,
            language = LanguageModule.defaultLanguageId(),
            currency = CurrencyModule.settings.defaultBalance,
            activeProfileId = profile.id,
            profiles = listOf(profile),
        )
        return runCatching {
            save(data)
            onlinePlayers[bukkitPlayer.uniqueId] = data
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
        if (requiresProfileSelection(bukkitPlayer)) return
        data.updateName(bukkitPlayer.name)
        data.setHealth(bukkitPlayer.health)
        data.setInventorySnapshot(PlayerInventorySnapshot.capture(bukkitPlayer))
    }

    private fun persistOrRollback(
        bukkitPlayer: BukkitPlayer,
        data: Player,
        before: PlayerSnapshot,
        apply: (() -> Unit)? = null,
        success: () -> PlayerProfileOperationResult,
    ): PlayerProfileOperationResult {
        try {
            apply?.invoke()
            save(data)
        } catch (ex: Exception) {
            data.restore(before)
            if (apply != null) {
                if (requiresProfileSelection(bukkitPlayer)) clearDetachedState(bukkitPlayer)
                else applyActiveProfile(data, bukkitPlayer)
            }
            warning(
                LanguageModule.defaultText(
                    "logs.player-profile-operation-failed", "player" to data.uniqueId,
                    "error" to (ex.message ?: ex.javaClass.simpleName),
                ),
            )
            return PlayerProfileOperationResult.StorageFailure
        }
        // View refreshes and events happen after commit. They cannot roll back a completed disk write.
        return success()
    }

    private fun restartTasks() {
        trashTask?.cancel()
        val pendingCleanup = java.util.ArrayDeque<UUID>()
        var nextSweepAt = 0L
        // Bound offline cleanup to one account per tick rather than scanning/loading everyone in one tick.
        trashTask = submit(period = 1L) {
            val now = System.currentTimeMillis()
            if (pendingCleanup.isEmpty() && now >= nextSweepAt) {
                pendingCleanup.addAll(AccountDirectory.due(now))
                nextSweepAt = now + settings.trash.cleanupPeriodTicks * 50L
            }
            val account = pendingCleanup.pollFirst() ?: return@submit
            runCatching {
                val data = loadStrict(account) ?: return@runCatching
                synchronized(data) {
                    if (!data.hasExpiredTrash(now)) return@synchronized
                    Bukkit.getPlayer(account)?.let { synchronizeActiveProfile(it, data) }
                    val before = data.snapshot()
                    if (data.expireTrash(now)) {
                        try { save(data) } catch (error: Exception) {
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
                synchronizeActiveProfile(bukkitPlayer, data)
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
    }

    private fun saveSafely(player: Player): Boolean = try {
        save(player)
        true
    } catch (ex: Exception) {
        warning(LanguageModule.defaultText("logs.player-save-failed", "player" to player.uniqueId, "error" to ex.message))
        false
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
