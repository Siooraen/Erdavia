package com.erdavia.module.item

import com.erdavia.core.module.ErdaviaModule
import com.erdavia.module.item.type.ItemCategory
import com.erdavia.module.item.type.ItemTypeRegistry
import com.erdavia.util.ConfigurationFileLoader
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import taboolib.common.platform.function.getDataFolder
import taboolib.common.platform.function.releaseResourceFolder
import taboolib.common.platform.function.submit
import taboolib.module.configuration.Config
import taboolib.module.configuration.Configuration
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

object ItemModule : ErdaviaModule {

    const val ADMIN_PERMISSION = "erdavia.item.admin"

    override val id: String = "item"

    @Config("item.yml")
    lateinit var config: Configuration
        private set

    private val active = AtomicBoolean(false)
    @Config("item-visuals.yml")
    lateinit var visualConfig: Configuration
        private set

    private val visualsReference = AtomicReference<ItemVisualSettings>()
    val visuals: ItemVisualSettings
        get() = checkNotNull(visualsReference.get()) { "Item visuals are not initialized." }
    private val settingsReference = AtomicReference<ItemSettings>()
    private val definitionsReference = AtomicReference<Map<String, ItemDefinition>>(emptyMap())
    private val scheduledViewRefreshes = ConcurrentHashMap.newKeySet<java.util.UUID>()

    val settings: ItemSettings
        get() = checkNotNull(settingsReference.get()) { "Item module is not initialized." }

    val isActive: Boolean
        get() = active.get() && settingsReference.get()?.enabled == true

    override fun enable() {
        releaseResourceFolder("items", false)
        loadConfiguration()
        active.set(true)
    }

    override fun reload() {
        IdentifierMenu.closeAll()
        config.reload()
        visualConfig.reload()
        loadConfiguration()
        Bukkit.getOnlinePlayers().forEach(Player::updateInventory)
    }

    override fun disable() {
        IdentifierMenu.closeAll()
        active.set(false)
    }

    fun definitions(): Collection<ItemDefinition> = definitionsReference.get().values

    fun definition(id: String): ItemDefinition? = definitionsReference.get()[id.lowercase(Locale.ROOT)]

    fun rarity(id: String): ItemRarity? = settings.rarities[id.uppercase(Locale.ROOT)]

    fun baseStat(id: String): BaseStatDefinition? = settings.baseStats[id.lowercase(Locale.ROOT)]

    fun stat(id: String): StatDefinition? = settings.stats[id.lowercase(Locale.ROOT)]

    fun generatesUuid(definition: ItemDefinition): Boolean = definition.generateUuid

    fun create(itemId: String, forceIdentified: Boolean = false, random: Random = Random.Default): ItemStack? {
        val definition = definition(itemId) ?: return null
        val identified = when (definition) {
            is EquipmentItemDefinition -> forceIdentified || !definition.requiresIdentification
            is MaterialItemDefinition -> true
        }
        val rolls = when (definition) {
            is EquipmentItemDefinition -> if (identified) ItemRoller.roll(definition.stats, random) else emptyMap()
            is MaterialItemDefinition -> emptyMap()
        }
        val rerolls = when (definition) {
            is EquipmentItemDefinition -> if (definition.requiresIdentification) {
                if (identified) 1 else 0
            } else {
                null
            }
            is MaterialItemDefinition -> null
        }
        return BukkitItemCodec.create(
            definition,
            ItemDataCodec.create(
                definition.id,
                identified,
                generatesUuid(definition),
                rerolls = rerolls,
                rolls = rolls,
            ),
        )
    }

    fun identify(item: ItemStack, random: Random = Random.Default): IdentificationResult {
        val data = BukkitItemCodec.read(item) ?: return IdentificationResult.NotManaged
        val definition = definition(data.itemId) ?: return IdentificationResult.MissingDefinition
        if (definition !is EquipmentItemDefinition) return IdentificationResult.NotEquipment
        if (!definition.requiresIdentification) return IdentificationResult.NotRequired
        val identified = data.copy(
            schemaVersion = ItemDataCodec.SCHEMA_VERSION,
            identified = true,
            rerolls = data.rerolls.orZero().let { if (it == Int.MAX_VALUE) Int.MAX_VALUE else it + 1 },
            rolls = ItemRoller.roll(definition.stats, random),
        )
        BukkitItemCodec.write(item, identified)
        return IdentificationResult.Success(identified)
    }

    fun rolledStats(definition: EquipmentItemDefinition, data: ManagedItemData): List<RolledStat> {
        return rolledStats(definition.stats, data)
    }

    fun rolledStats(ranges: Collection<StatRange>, data: ManagedItemData): List<RolledStat> {
        val statDefinitions = settings.stats
        return ranges.mapNotNull { range ->
            val stat = statDefinitions[range.statId] ?: return@mapNotNull null
            val roll = data.rolls[range.statId] ?: return@mapNotNull null
            RolledStat(stat, range, roll, ItemRoller.value(stat, range, roll))
        }
    }

    fun data(item: ItemStack?): ManagedItemData? = BukkitItemCodec.read(item)

    /**
     * Returns one canonical, absolute root for every item file operation.
     * TabooLib may expose the plugin data folder as a relative path, while
     * File.canonicalFile/listFiles() return absolute files. Mixing both forms
     * makes File.relativeTo fail on Windows because their roots differ.
     */
    fun itemsDirectory(): File = File(getDataFolder(), "items").canonicalFile

    /** Reloads only concrete item files after an in-game administrative edit. */
    fun refreshDefinitions() {
        definitionsReference.set(ItemDefinitionRepository.load(itemsDirectory(), settings))
        refreshViews()
    }

    /** Re-parses one edited item instead of recursively scanning every item file. */
    fun refreshDefinition(category: ItemCategory, file: File, itemId: String) {
        val normalizedId = itemId.lowercase(Locale.ROOT)
        val configuration = ConfigurationFileLoader.load(file)
        require(configuration.getConfigurationSection("items.$normalizedId") != null) {
            "Item '$normalizedId' is missing from '${file.name}'."
        }
        val definition = ItemTypeRegistry.handler(category).load(
            configuration,
            normalizedId,
            "items.$normalizedId",
            settings,
        )
        definitionsReference.updateAndGet { current ->
            LinkedHashMap(current).apply { put(normalizedId, definition) }.toMap()
        }
    }

    fun refreshViews() {
        Bukkit.getOnlinePlayers().forEach(Player::updateInventory)
    }

    /** Re-sends the viewer-dependent item projection after player state changes. */
    fun refreshPlayerView(player: Player) {
        if (isActive && player.isOnline) player.updateInventory()
    }

    /**
     * Inventory events run before Bukkit has applied the final slot contents. Delaying one
     * tick ensures the packet projector sees the post-click item and can render its current
     * requirement status instead of exposing the storage lore.
     */
    fun schedulePlayerViewRefresh(player: Player) {
        if (!isActive || !player.isOnline) return
        if (!scheduledViewRefreshes.add(player.uniqueId)) return
        submit(delay = 1L) {
            try {
                refreshPlayerView(player)
            } finally {
                scheduledViewRefreshes.remove(player.uniqueId)
            }
        }
    }

    private fun loadConfiguration() {
        val loadedVisuals = ItemVisualSettings.from(visualConfig)
        val loadedSettings = ItemSettings.from(config)
        val loadedDefinitions = ItemDefinitionRepository.load(itemsDirectory(), loadedSettings)
        visualsReference.set(loadedVisuals)
        settingsReference.set(loadedSettings)
        definitionsReference.set(loadedDefinitions)
    }

    private fun Int?.orZero(): Int = this ?: 0
}
