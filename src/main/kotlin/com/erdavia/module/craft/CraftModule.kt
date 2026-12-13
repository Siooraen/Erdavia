package com.erdavia.module.craft

import com.erdavia.core.module.ErdaviaModule
import com.erdavia.module.item.BukkitItemCodec
import com.erdavia.module.item.CraftedItemData
import com.erdavia.module.item.EquipmentItemDefinition
import com.erdavia.module.item.ItemDataCodec
import com.erdavia.module.item.ItemModule
import com.erdavia.module.item.ItemRoller
import com.erdavia.module.item.ManagedItemData
import com.erdavia.module.item.MaterialItemDefinition
import com.erdavia.module.item.type.EquipmentKind
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import taboolib.module.configuration.Config
import taboolib.module.configuration.Configuration
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

object CraftModule : ErdaviaModule {

    override val id: String = "craft"

    @Config("craft.yml")
    lateinit var config: Configuration
        private set

    private val active = AtomicBoolean(false)
    private val settingsReference = AtomicReference<CraftSettings>()

    val settings: CraftSettings
        get() = checkNotNull(settingsReference.get()) { "Craft module is not initialized." }

    val isActive: Boolean
        get() = active.get() && settingsReference.get()?.enabled == true && ItemModule.isActive

    override fun enable() {
        loadConfiguration()
        active.set(true)
    }

    override fun reload() {
        CraftMenu.closeAll()
        config.reload()
        loadConfiguration()
        Bukkit.getOnlinePlayers().forEach(Player::updateInventory)
    }

    override fun disable() {
        CraftMenu.closeAll()
        active.set(false)
    }

    fun create(
        type: EquipmentKind,
        materials: Collection<MaterialItemDefinition>,
        random: Random = Random.Default,
    ): ItemStack? {
        if (!isActive || materials.isEmpty() || materials.size > 8) return null
        val ranges = CraftingCalculator.combine(materials)
        val requirements = CraftingCalculator.combineRequirements(materials) ?: return null
        val crafted = CraftedItemData(
            equipmentType = type,
            statRanges = ranges,
            materialIds = materials.map(MaterialItemDefinition::id),
            requirements = requirements,
        )
        val data = ItemDataCodec.createCrafted(crafted, ItemRoller.roll(ranges, random))
        val definition = definition(data) ?: return null
        return BukkitItemCodec.createRaw(definition.material, definition.customModelData, data)
    }

    /** Reconstructs the display definition from data persisted on a crafted item. */
    fun definition(data: ManagedItemData): EquipmentItemDefinition? {
        val crafted = data.crafted ?: return null
        val loaded = settingsReference.get() ?: return null
        val template = loaded.display.template(crafted.equipmentType)
        return EquipmentItemDefinition(
            id = ItemDataCodec.CRAFTED_ITEM_ID,
            name = loaded.display.baseName,
            description = ItemModule.settings.description.defaultLines,
            material = template.material,
            rarity = CRAFTED_RARITY,
            customModelData = template.customModelData,
            generateUuid = true,
            requirements = crafted.requirements,
            equipmentCategory = crafted.equipmentType.category,
            equipmentType = crafted.equipmentType,
            attackSpeed = template.attackSpeed,
            requiresIdentification = false,
            identifiedDisplay = template.identified(),
            unidentifiedDisplay = null,
            baseStats = emptyList(),
            stats = crafted.statRanges,
        )
    }

    fun combinedRequirements(materials: Collection<MaterialItemDefinition>) =
        CraftingCalculator.combineRequirements(materials)

    private fun loadConfiguration() {
        settingsReference.set(CraftSettings.from(config))
    }

    private const val CRAFTED_RARITY = "CRAFTED"
}
