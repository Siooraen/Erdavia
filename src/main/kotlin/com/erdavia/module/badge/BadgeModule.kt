package com.erdavia.module.badge

import com.erdavia.core.module.ErdaviaModule
import com.erdavia.util.ConfigurationUtil.requiredString
import com.erdavia.util.ConfigurationUtil.requiredStringList
import com.erdavia.util.ConfigurationUtil.requiredSection
import com.erdavia.util.ConfigurationUtil.optionalPositiveInt
import taboolib.module.configuration.Config
import taboolib.module.configuration.Configuration
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

object BadgeModule : ErdaviaModule {

    const val ADMIN_PERMISSION = "erdavia.badge.admin"

    override val id: String = "badge"

    @Config("badge.yml")
    lateinit var config: Configuration
        private set

    private val active = AtomicBoolean(false)
    private val settingsReference = AtomicReference<BadgeSettings>()
    private val definitions = ConcurrentHashMap<String, BadgeDefinition>()
    private val idPattern = Regex("[a-z0-9_-]{1,32}")

    @Volatile
    private var sortedDefinitions: List<BadgeDefinition> = emptyList()

    val isActive: Boolean
        get() = active.get() && settingsReference.get()?.enabled == true

    val settings: BadgeSettings
        get() = checkNotNull(settingsReference.get()) { "Badge module is not initialized." }

    override fun enable() {
        load()
        active.set(true)
    }

    override fun reload() {
        config.reload()
        load()
    }

    @Synchronized
    override fun disable() {
        active.set(false)
        definitions.clear()
        sortedDefinitions = emptyList()
    }

    fun all(): List<BadgeDefinition> = sortedDefinitions.map(::copyOf)

    fun get(id: String): BadgeDefinition? {
        return normalizeId(id)?.let(definitions::get)?.let(::copyOf)
    }

    @Synchronized
    fun create(id: String): BadgeDefinition? {
        val normalized = normalizeId(id) ?: return null
        if (definitions.containsKey(normalized)) return null
        val definition = BadgeDefinition(
            id = normalized,
            name = settings.defaultName,
            lore = settings.defaultLore.toMutableList(),
            rarity = settings.defaultRarity,
            obtainMethod = settings.defaultObtainMethod,
            customModelData = settings.defaultCustomModelData,
        )
        definitions[normalized] = definition
        refreshSnapshot()
        persist(definition)
        return copyOf(definition)
    }

    @Synchronized
    fun update(id: String, operation: (BadgeDefinition) -> Unit): BadgeDefinition? {
        val normalized = normalizeId(id) ?: return null
        val definition = definitions[normalized] ?: return null
        operation(definition)
        definition.rarity = settings.rarity(definition.rarity).id
        refreshSnapshot()
        persist(definition)
        return copyOf(definition)
    }

    @Synchronized
    fun delete(id: String): Boolean {
        val normalized = normalizeId(id) ?: return false
        if (definitions.remove(normalized) == null) return false
        refreshSnapshot()
        config.set("badges.$normalized", null)
        saveConfig()
        return true
    }

    fun normalizeId(value: String): String? {
        val normalized = value.trim().lowercase(Locale.ROOT)
        return normalized.takeIf(idPattern::matches)
    }

    fun normalizeCustomModelData(value: Int): Int? {
        require(value >= 0) { "CustomModelData must be zero or a positive integer." }
        return value.takeIf { it > 0 }
    }

    @Synchronized
    private fun load() {
        settingsReference.set(BadgeSettings.from(config))
        definitions.clear()
        config.requiredSection("badges").getKeys(false).forEach { rawId ->
            val id = normalizeId(rawId) ?: error("Invalid badge id '$rawId' in badge.yml.")
            definitions[id] = BadgeDefinition(
                id = id,
                name = config.requiredString("badges.$rawId.name"),
                lore = config.requiredStringList("badges.$rawId.lore").toMutableList(),
                rarity = settings.rarity(config.requiredString("badges.$rawId.rarity")).id,
                obtainMethod = config.requiredString("badges.$rawId.obtain-method"),
                customModelData = config.optionalPositiveInt("badges.$rawId.custom-model-data"),
            )
        }
        refreshSnapshot()
    }

    private fun refreshSnapshot() {
        sortedDefinitions = definitions.values.map(::copyOf).sortedBy(BadgeDefinition::id)
    }

    private fun persist(definition: BadgeDefinition) {
        val path = "badges.${definition.id}"
        config.set("$path.name", definition.name)
        config.set("$path.lore", definition.lore)
        config.set("$path.rarity", definition.rarity)
        config.set("$path.obtain-method", definition.obtainMethod)
        config.set("$path.custom-model-data", definition.customModelData)
        saveConfig()
    }

    private fun saveConfig() {
        config.saveToFile(config.file)
    }

    private fun copyOf(definition: BadgeDefinition): BadgeDefinition {
        return definition.copy(lore = definition.lore.toMutableList())
    }
}
