package com.erdavia.module.player

import java.util.Locale
import java.util.UUID
import com.erdavia.module.vault.VaultSnapshot
import com.erdavia.module.vault.VaultKind

/**
 * Account aggregate. Currency, language, badges and market ownership belong to
 * the account UUID; gameplay state belongs to the active profile.
 */
class Player(
    val uniqueId: UUID,
    name: String,
    badges: Collection<String> = emptySet(),
    language: String,
    currency: Long,
    activeProfileId: String,
    profiles: Collection<PlayerProfileSnapshot>,
    sharedVault: VaultSnapshot = VaultSnapshot(),
    trash: Collection<RecycledProfileSnapshot> = emptyList(),
) {

    private data class ProfileState(
        val id: String,
        val creationOrder: Long,
        var displayName: String,
        var playerClass: PlayerClass,
        var level: Int,
        var experience: Long,
        var maxHealth: Double,
        var health: Double,
        var maxMana: Double,
        var mana: Double,
        var maxStamina: Double,
        var stamina: Double,
        val skills: LinkedHashMap<String, Int>,
        var inventory: PlayerInventorySnapshot,
        var vault: VaultSnapshot,
    ) {
        fun summary() = PlayerProfileSummary(id, creationOrder, displayName, playerClass, level)

        fun snapshot(): PlayerProfileSnapshot = PlayerProfileSnapshot(
            id = id,
            creationOrder = creationOrder,
            displayName = displayName,
            playerClass = playerClass,
            level = level,
            experience = experience,
            health = health,
            maxHealth = maxHealth,
            mana = mana,
            maxMana = maxMana,
            stamina = stamina,
            maxStamina = maxStamina,
            skillPoints = skills.toMap(),
            inventory = inventory,
            vault = vault,
        )

        companion object {
            fun from(snapshot: PlayerProfileSnapshot): ProfileState = ProfileState(
                id = normalizeProfileId(snapshot.id),
                creationOrder = snapshot.creationOrder.also { require(it > 0L) },
                displayName = normalizeProfileName(snapshot.displayName),
                playerClass = snapshot.playerClass,
                level = snapshot.level,
                experience = snapshot.experience.coerceAtLeast(0L),
                maxHealth = healthMaximum(snapshot.maxHealth),
                health = bounded(snapshot.health, healthMaximum(snapshot.maxHealth)),
                maxMana = positive(snapshot.maxMana),
                mana = bounded(snapshot.mana, positive(snapshot.maxMana)),
                maxStamina = positive(snapshot.maxStamina),
                stamina = bounded(snapshot.stamina, positive(snapshot.maxStamina)),
                skills = snapshot.skillPoints.entries.associateTo(linkedMapOf()) { (id, value) ->
                    normalizeSkillId(id) to value.coerceAtLeast(0)
                },
                inventory = snapshot.inventory,
                vault = snapshot.vault,
            )
        }
    }

    var name: String = name
        private set

    var language: String = normalizeLanguage(language)
        private set

    var currency: Long = currency.coerceAtLeast(0L)
        private set

    private val ownedBadges = badges.mapNotNull(::normalizeBadgeId).toMutableSet()
    private val profileStates = linkedMapOf<String, ProfileState>()
    private var activeId: String
    private var accountVault = sharedVault
    private val recycledProfiles = linkedMapOf<String, RecycledProfileSnapshot>()

    init {
        profiles.forEach { snapshot ->
            val state = ProfileState.from(snapshot)
            require(profileStates.put(state.id, state) == null) { "Duplicate player profile '${state.id}'." }
        }
        activeId = activeProfileId.takeIf(String::isNotBlank)?.let(::normalizeProfileId).orEmpty()
        require(activeId.isEmpty() || activeId in profileStates) {
            "Active player profile '$activeProfileId' does not exist."
        }
        trash.forEach {
            require(it.profile.id !in profileStates && it.profile.id !in recycledProfiles) { "Duplicate recycled profile." }
            normalizeProfileId(it.profile.id)
            recycledProfiles[it.profile.id] = it
        }
        val orders = profileStates.values.map { it.creationOrder } + recycledProfiles.values.map { it.profile.creationOrder }
        require(orders.distinct().size == orders.size) { "Profile creation order must be unique across active and recycled profiles." }
    }

    val activeProfileId: String
        get() = synchronized(this) { activeId }

    val activeProfileName: String
        get() = synchronized(this) { active().displayName }

    val playerClass: PlayerClass
        get() = synchronized(this) { active().playerClass }

    val maxHealth: Double
        get() = synchronized(this) { active().maxHealth }

    val health: Double
        get() = synchronized(this) { active().health }

    val maxMana: Double
        get() = synchronized(this) { active().maxMana }

    val mana: Double
        get() = synchronized(this) { active().mana }

    val maxStamina: Double
        get() = synchronized(this) { active().maxStamina }

    val stamina: Double
        get() = synchronized(this) { active().stamina }

    val level: Int
        get() = synchronized(this) { active().level }

    val experience: Long
        get() = synchronized(this) { active().experience }

    val badges: Set<String>
        get() = synchronized(this) { ownedBadges.toSet() }

    val skillPoints: Map<String, Int>
        get() = synchronized(this) { active().skills.toMap() }

    @Synchronized
    fun updateName(value: String) {
        if (value.isNotBlank()) name = value
    }

    @Synchronized
    fun setLanguage(value: String) {
        language = normalizeLanguage(value)
    }

    @Synchronized
    fun setLevelProgress(level: Int, experience: Long) {
        active().level = level
        active().experience = experience.coerceAtLeast(0L)
    }

    @Synchronized
    fun setPlayerClass(value: PlayerClass) {
        active().playerClass = value
    }

    @Synchronized
    fun skillPoints(id: String): Int = active().skills[normalizeSkillId(id)] ?: 0

    @Synchronized
    fun setSkillPoints(id: String, value: Int) {
        active().skills[normalizeSkillId(id)] = value.coerceAtLeast(0)
    }

    @Synchronized
    fun inventorySnapshot(): PlayerInventorySnapshot = active().inventory

    @Synchronized
    fun setInventorySnapshot(value: PlayerInventorySnapshot) {
        active().inventory = value
    }

    @Synchronized
    fun profileIds(): List<String> = profileStates.keys.toList()

    @Synchronized
    fun profileCount(): Int = profileStates.size

    @Synchronized
    fun profiles(): List<PlayerProfileSummary> =
        profileStates.values.sortedBy(ProfileState::creationOrder).map(ProfileState::summary)

    @Synchronized
    internal fun currentProfile(): PlayerProfileSummary? = profileStates[activeId]?.summary()

    @Synchronized
    internal fun directoryEntry() = AccountDirectory.Entry(
        name, currentProfile(), recycledProfiles.values.minOfOrNull(RecycledProfileSnapshot::expiresAt),
    )

    @Synchronized
    fun hasProfile(id: String): Boolean = runCatching { normalizeProfileId(id) in profileStates }.getOrDefault(false)

    @Synchronized
    fun createProfile(snapshot: PlayerProfileSnapshot): Boolean {
        val state = ProfileState.from(snapshot)
        if (state.id in profileStates || state.id in recycledProfiles) return false
        if (profileStates.values.any { it.creationOrder == state.creationOrder } || recycledProfiles.values.any { it.profile.creationOrder == state.creationOrder }) return false
        profileStates[state.id] = state
        return true
    }

    @Synchronized
    fun nextCreationOrder(): Long = sequenceOf(
        profileStates.values.asSequence().map { it.creationOrder },
        recycledProfiles.values.asSequence().map { it.profile.creationOrder },
    ).flatten().maxOrNull()?.let { Math.addExact(it, 1L) } ?: 1L

    @Synchronized
    fun activateProfile(id: String): Boolean {
        val normalized = normalizeProfileId(id)
        if (normalized !in profileStates) return false
        activeId = normalized
        return true
    }

    @Synchronized
    fun renameProfile(id: String, displayName: String): Boolean {
        val state = profileStates[normalizeProfileId(id)] ?: return false
        state.displayName = normalizeProfileName(displayName)
        return true
    }

    @Synchronized
    fun recycleProfile(id: String, expiresAt: Long): Boolean {
        val normalized = normalizeProfileId(id)
        val state = profileStates.remove(normalized) ?: return false
        if (normalized == activeId) {
            activeId = profileStates.values.minByOrNull(ProfileState::creationOrder)?.id.orEmpty()
        }
        recycledProfiles[normalized] = RecycledProfileSnapshot(state.snapshot(), expiresAt)
        return true
    }

    @Synchronized
    fun trash(): List<RecycledProfileSnapshot> = recycledProfiles.values.toList()

    @Synchronized
    fun restoreProfile(id: String): Boolean {
        val entry = recycledProfiles.remove(normalizeProfileId(id)) ?: return false
        check(entry.profile.id !in profileStates)
        profileStates[entry.profile.id] = ProfileState.from(entry.profile)
        return true
    }

    @Synchronized
    fun hasExpiredTrash(now: Long): Boolean = recycledProfiles.values.any { it.expiresAt <= now }

    @Synchronized
    fun expireTrash(now: Long): Boolean = recycledProfiles.entries.removeIf { it.value.expiresAt <= now }

    @Synchronized
    fun vault(kind: VaultKind): VaultSnapshot = if (kind == VaultKind.SHARED) accountVault else active().vault

    @Synchronized
    fun setVault(kind: VaultKind, value: VaultSnapshot) {
        if (kind == VaultKind.SHARED) accountVault = value else active().vault = value
    }

    /** Restore the existing object so async saves cannot retain a stale replaced aggregate. */
    @Synchronized
    fun restore(snapshot: PlayerSnapshot) {
        require(snapshot.uniqueId == uniqueId)
        name = snapshot.name
        language = snapshot.language
        currency = snapshot.currency
        ownedBadges.clear()
        ownedBadges.addAll(snapshot.badges)
        profileStates.clear()
        snapshot.profiles.forEach { profileStates[it.id] = ProfileState.from(it) }
        activeId = snapshot.activeProfileId
        accountVault = snapshot.sharedVault
        recycledProfiles.clear()
        snapshot.trash.forEach { recycledProfiles[it.profile.id] = it }
    }

    @Synchronized
    fun setCurrency(value: Long) {
        currency = value.coerceAtLeast(0L)
    }

    @Synchronized
    fun depositCurrency(amount: Long, maximum: Long): Boolean {
        require(amount >= 0L) { "Currency deposit must be non-negative." }
        require(maximum >= 0L) { "Currency maximum must be non-negative." }
        if (amount > maximum - currency) return false
        currency += amount
        return true
    }

    @Synchronized
    fun withdrawCurrency(amount: Long): Boolean {
        require(amount >= 0L) { "Currency withdrawal must be non-negative." }
        if (currency < amount) return false
        currency -= amount
        return true
    }

    @Synchronized
    fun setHealth(value: Double) {
        active().health = bounded(value, active().maxHealth)
    }

    @Synchronized
    fun setMaxHealth(value: Double) {
        val profile = active()
        profile.maxHealth = healthMaximum(value)
        profile.health = profile.health.coerceAtMost(profile.maxHealth)
    }

    @Synchronized
    fun setMana(value: Double) {
        active().mana = bounded(value, active().maxMana)
    }

    @Synchronized
    fun setMaxMana(value: Double) {
        val profile = active()
        profile.maxMana = positive(value)
        profile.mana = profile.mana.coerceAtMost(profile.maxMana)
    }

    @Synchronized
    fun addMana(amount: Double): Double {
        val profile = active()
        profile.mana = bounded(profile.mana + finiteOrZero(amount), profile.maxMana)
        return profile.mana
    }

    @Synchronized
    fun consumeMana(amount: Double): Boolean {
        val profile = active()
        val cost = finiteOrZero(amount).coerceAtLeast(0.0)
        if (profile.mana < cost) return false
        profile.mana -= cost
        return true
    }

    @Synchronized
    fun setStamina(value: Double) {
        active().stamina = bounded(value, active().maxStamina)
    }

    @Synchronized
    fun setMaxStamina(value: Double) {
        val profile = active()
        profile.maxStamina = positive(value)
        profile.stamina = profile.stamina.coerceAtMost(profile.maxStamina)
    }

    @Synchronized
    fun addStamina(amount: Double): Double {
        val profile = active()
        profile.stamina = bounded(profile.stamina + finiteOrZero(amount), profile.maxStamina)
        return profile.stamina
    }

    @Synchronized
    fun consumeStamina(amount: Double): Boolean {
        val profile = active()
        val cost = finiteOrZero(amount).coerceAtLeast(0.0)
        if (profile.stamina < cost) {
            profile.stamina = 0.0
            return false
        }
        profile.stamina -= cost
        return true
    }

    @Synchronized
    fun hasBadge(id: String): Boolean = normalizeBadgeId(id)?.let(ownedBadges::contains) == true

    @Synchronized
    fun grantBadge(id: String): Boolean = normalizeBadgeId(id)?.let(ownedBadges::add) == true

    @Synchronized
    fun revokeBadge(id: String): Boolean = normalizeBadgeId(id)?.let(ownedBadges::remove) == true

    @Synchronized
    fun snapshot(): PlayerSnapshot = PlayerSnapshot(
        uniqueId = uniqueId,
        name = name,
        badges = ownedBadges.toSet(),
        language = language,
        currency = currency,
        activeProfileId = activeId,
        profiles = profileStates.values.sortedBy { it.creationOrder }.map(ProfileState::snapshot),
        sharedVault = accountVault,
        trash = recycledProfiles.values.toList(),
    )

    private fun active(): ProfileState = profileStates[activeId]
        ?: error("Player $uniqueId has no active profile.")

    companion object {
        fun from(snapshot: PlayerSnapshot): Player = Player(
            uniqueId = snapshot.uniqueId,
            name = snapshot.name,
            badges = snapshot.badges,
            language = snapshot.language,
            currency = snapshot.currency,
            activeProfileId = snapshot.activeProfileId,
            profiles = snapshot.profiles,
            sharedVault = snapshot.sharedVault,
            trash = snapshot.trash,
        )

        fun normalizeProfileId(value: String): String {
            val canonical = UUID.fromString(value).toString()
            require(value == canonical) { "Player profile ID must be a canonical UUID." }
            return canonical
        }

        fun normalizeProfileName(value: String): String {
            return value.trim().also { require(it.isNotEmpty()) { "Player profile name must not be blank." } }
        }

        private fun positive(value: Double): Double = finiteOrZero(value).coerceAtLeast(0.0)

        private fun healthMaximum(value: Double): Double = finiteOrZero(value).coerceAtLeast(1.0)

        private fun bounded(value: Double, maximum: Double): Double = finiteOrZero(value).coerceIn(0.0, maximum)

        private fun finiteOrZero(value: Double): Double = if (value.isFinite()) value else 0.0

        private fun normalizeBadgeId(value: String): String? = value.trim().lowercase().takeIf(String::isNotEmpty)

        private fun normalizeLanguage(value: String): String {
            return value.trim().also { require(it.isNotEmpty()) { "Player language must not be blank." } }
        }

        private fun normalizeSkillId(value: String): String {
            return value.trim().uppercase(Locale.ROOT).also {
                require(it.matches(Regex("[A-Z0-9_-]{1,48}"))) { "Invalid player skill ID '$value'." }
            }
        }
    }
}

data class PlayerProfileSummary(
    val id: String,
    val creationOrder: Long,
    val displayName: String,
    val playerClass: PlayerClass,
    val level: Int,
)

data class PlayerProfileSnapshot(
    val id: String,
    val creationOrder: Long,
    val displayName: String,
    val playerClass: PlayerClass,
    val level: Int,
    val experience: Long,
    val health: Double,
    val maxHealth: Double,
    val mana: Double,
    val maxMana: Double,
    val stamina: Double,
    val maxStamina: Double,
    val skillPoints: Map<String, Int>,
    val inventory: PlayerInventorySnapshot,
    val vault: VaultSnapshot = VaultSnapshot(),
)

data class RecycledProfileSnapshot(val profile: PlayerProfileSnapshot, val expiresAt: Long) {
    init { require(expiresAt > 0L) }
}

data class PlayerSnapshot(
    val uniqueId: UUID,
    val name: String,
    val badges: Set<String>,
    val language: String,
    val currency: Long,
    val activeProfileId: String,
    val profiles: List<PlayerProfileSnapshot>,
    val sharedVault: VaultSnapshot = VaultSnapshot(),
    val trash: List<RecycledProfileSnapshot> = emptyList(),
)
