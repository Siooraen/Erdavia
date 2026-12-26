package com.erdavia.module.item

import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.item.ItemStack as NmsItemStack
import net.minecraft.world.item.component.CustomData
import org.bukkit.craftbukkit.inventory.CraftItemStack
import org.bukkit.inventory.ItemStack
import com.erdavia.module.item.type.EquipmentKind

/**
 * Minecraft 26.1 component adapter for Erdavia item data.
 *
 * The payload is namespaced below minecraft:custom_data/erdavia.  The
 * CompoundTag is only the payload format of that component.
 */
internal object ItemComponentCodec {

    private const val ROOT = "erdavia"
    private const val SCHEMA = "schema"
    private const val ID = "id"
    private const val UUID = "uuid"
    private const val IDENTIFIED = "identified"
    private const val REROLLS = "rerolls"
    private const val ROLLS = "rolls"
    private const val CRAFTED_TYPE = "crafted_type"
    private const val CRAFTED_RANGES = "crafted_ranges"
    private const val CRAFTED_MATERIALS = "crafted_materials"
    private const val CRAFTED_REQUIREMENT_LEVEL = "crafted_requirement_level"
    private const val CRAFTED_REQUIREMENT_CLASSES = "crafted_requirement_classes"
    private const val CRAFTED_REQUIREMENT_SKILLS = "crafted_requirement_skills"

    fun read(item: ItemStack): ManagedItemData? {
        val nms = runCatching { CraftItemStack.asNMSCopy(item) }.getOrNull() ?: return null
        return read(nms)
    }

    /** Outbound packets already carry an NMS stack. Inspect the component before converting it. */
    fun read(nms: NmsItemStack): ManagedItemData? {
        val component = nms.get(DataComponents.CUSTOM_DATA) ?: return null
        val root = component.copyTag().getCompound(ROOT).orElse(null) ?: return null
        val id = root.getString(ID).orElse(null) ?: return null
        val schema = root.getIntOr(SCHEMA, Int.MIN_VALUE)
        if (schema != ItemDataCodec.SCHEMA_VERSION) return null
        val uniqueId = root.getString(UUID).orElse(null)?.let { value ->
            if (value == "none") null else runCatching { java.util.UUID.fromString(value) }.getOrNull()
        }
        val identified = root.getBooleanOr(IDENTIFIED, false)
        val rerolls = if (root.contains(REROLLS)) root.getIntOr(REROLLS, 0).coerceAtLeast(0) else null
        val rolls = ItemDataCodec.decodeRolls(root.getStringOr(ROLLS, ""))
        val crafted = root.getString(CRAFTED_TYPE).orElse(null)?.let { typeId ->
            val equipmentType = EquipmentKind.entries.firstOrNull { it.id == typeId } ?: return@let null
            CraftedItemData(
                equipmentType = equipmentType,
                statRanges = ItemDataCodec.decodeStatRanges(root.getStringOr(CRAFTED_RANGES, "")),
                materialIds = ItemDataCodec.decodeMaterialIds(root.getStringOr(CRAFTED_MATERIALS, "")),
                requirements = ItemRequirements(
                    level = root.getIntOr(CRAFTED_REQUIREMENT_LEVEL, 0).coerceAtLeast(0),
                    classes = ItemDataCodec.decodeRequirementClasses(
                        root.getStringOr(CRAFTED_REQUIREMENT_CLASSES, ""),
                    ),
                    skillPoints = ItemDataCodec.decodeRequirementSkills(
                        root.getStringOr(CRAFTED_REQUIREMENT_SKILLS, ""),
                    ),
                ),
            )
        }
        return ManagedItemData(schema, id, uniqueId, identified, rerolls, rolls, crafted)
    }

    /** Writes the component and returns a Bukkit copy carrying the new component. */
    fun write(item: ItemStack, data: ManagedItemData): ItemStack {
        require(data.schemaVersion == ItemDataCodec.SCHEMA_VERSION) {
            "Managed item schema must be ${ItemDataCodec.SCHEMA_VERSION}."
        }
        val nms = CraftItemStack.asNMSCopy(item)
        val payload = CompoundTag().apply {
            putInt(SCHEMA, data.schemaVersion)
            putString(ID, data.itemId)
            putString(UUID, data.uniqueId?.toString() ?: "none")
            putBoolean(IDENTIFIED, data.identified)
            data.rerolls?.let { putInt(REROLLS, it.coerceAtLeast(0)) }
            putString(ROLLS, ItemDataCodec.encodeRolls(data.rolls))
            data.crafted?.let { crafted ->
                putString(CRAFTED_TYPE, crafted.equipmentType.id)
                putString(CRAFTED_RANGES, ItemDataCodec.encodeStatRanges(crafted.statRanges))
                putString(CRAFTED_MATERIALS, ItemDataCodec.encodeMaterialIds(crafted.materialIds))
                putInt(CRAFTED_REQUIREMENT_LEVEL, crafted.requirements.level)
                putString(
                    CRAFTED_REQUIREMENT_CLASSES,
                    ItemDataCodec.encodeRequirementClasses(crafted.requirements.classes),
                )
                putString(
                    CRAFTED_REQUIREMENT_SKILLS,
                    ItemDataCodec.encodeRequirementSkills(crafted.requirements.skillPoints),
                )
            }
        }
        val tag = (nms.get(DataComponents.CUSTOM_DATA)?.copyTag() ?: CompoundTag()).apply {
            put(ROOT, payload)
        }
        CustomData.set(DataComponents.CUSTOM_DATA, nms, tag)
        return CraftItemStack.asBukkitCopy(nms)
    }

    fun removeManagedData(item: ItemStack): ItemStack {
        val nms = CraftItemStack.asNMSCopy(item)
        val existing = nms.get(DataComponents.CUSTOM_DATA) ?: return item.clone()
        val tag = existing.copyTag()
        tag.remove(ROOT)
        CustomData.set(DataComponents.CUSTOM_DATA, nms, tag)
        return CraftItemStack.asBukkitCopy(nms)
    }
}
