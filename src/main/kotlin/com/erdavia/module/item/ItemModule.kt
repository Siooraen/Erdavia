package com.erdavia.module.item

import com.erdavia.core.module.ErdaviaModule
import com.erdavia.module.item.hud.HudSettings
import com.erdavia.module.item.hud.CraftDisplay
import com.erdavia.module.item.type.ItemCategory
import com.erdavia.module.item.type.ItemTypeRegistry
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

    @Config("item-hud.yml")
    lateinit var hudConfig: Configuration
        private set

    @Config("professions.yml")
    lateinit var professionConfig: Configuration
        private set

    private data class Catalog(
        val craftDisplay: CraftDisplay,
        val hud: HudSettings,
        val settings: ItemSettings,
        val visuals: ItemVisualSettings,
        val definitions: Map<String, ItemDefinition>,
    )

    @Volatile
    private lateinit var catalog: Catalog
    private val scheduledViewRefreshes = ConcurrentHashMap.newKeySet<java.util.UUID>()

    internal val craftDisplay get() = catalog.craftDisplay
    internal val hud: HudSettings get() = catalog.hud
    val visuals: ItemVisualSettings get() = catalog.visuals
    val settings: ItemSettings get() = catalog.settings
    val isActive: Boolean get() = active.get() && settings.enabled

    override fun enable() {
        releaseResourceFolder("items", false)
        loadConfiguration()
        active.set(true)
    }

    override fun reload() {
        IdentifierMenu.closeAll()
        config.reload()
        visualConfig.reload()
        hudConfig.reload()
        professionConfig.reload()
        loadConfiguration()
        Bukkit.getOnlinePlayers().forEach(Player::updateInventory)
    }

    override fun disable() {
        IdentifierMenu.closeAll()
        active.set(false)
    }

    fun definitions(): Collection<ItemDefinition> = catalog.definitions.values

    fun definition(id: String): ItemDefinition? = catalog.definitions[id.lowercase(Locale.ROOT)]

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

    /** Parse in memory first. Publishing the prepared definition cannot fail after disk commit. */
    internal fun prepareDefinition(category: ItemCategory, id: String, text: String): () -> Unit {
        val configuration = Configuration.loadFromString(text)
        require(configuration.getConfigurationSection("items.$id") != null) { "Missing item '$id'." }
        val definition = ItemTypeRegistry.handler(category).load(configuration, id, "items.$id", settings)
        val updated = catalog.copy(definitions = catalog.definitions + (id to definition))
        return { catalog = updated }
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
        catalog = Catalog(
            CraftDisplay(professionConfig, loadedSettings.requirements.skills.keys),
            HudSettings(hudConfig, loadedSettings), loadedSettings, loadedVisuals, loadedDefinitions,
        )
    }

    private fun Int?.orZero(): Int = this ?: 0
}
