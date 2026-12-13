package com.erdavia.module.item

import java.util.UUID

object ItemDataCodec {

    const val SCHEMA_VERSION = 1
    const val CRAFTED_ITEM_ID = "crafted_equipment"
    private val statIdPattern = Regex("[a-z0-9_-]{1,48}")
    private val itemIdPattern = Regex("[a-z0-9_-]{1,48}")
    private val profileIdPattern = Regex("[A-Z0-9_-]{1,48}")

    fun encodeRolls(rolls: Map<String, Int>): String {
        return rolls.toSortedMap().entries.joinToString(";") { (id, roll) ->
            "$id=${roll.coerceIn(ItemRoller.MIN_ROLL, ItemRoller.MAX_ROLL)}"
        }
    }

    fun decodeRolls(serialized: String?): Map<String, Int> {
        if (serialized.isNullOrBlank()) return emptyMap()
        return serialized.split(';').mapNotNull { entry ->
            val separator = entry.indexOf('=')
            if (separator <= 0) return@mapNotNull null
            val id = entry.substring(0, separator)
            if (!statIdPattern.matches(id)) return@mapNotNull null
            val roll = entry.substring(separator + 1).toIntOrNull() ?: return@mapNotNull null
            id to roll.coerceIn(ItemRoller.MIN_ROLL, ItemRoller.MAX_ROLL)
        }.toMap()
    }

    fun encodeStatRanges(ranges: Collection<StatRange>): String {
        return ranges.joinToString(";") { range ->
            listOf(
                range.statId,
                if (range.fixed) "1" else "0",
                range.minimum.toString(),
                range.maximum.toString(),
            ).joinToString(",")
        }
    }

    fun decodeStatRanges(serialized: String?): List<StatRange> {
        if (serialized.isNullOrBlank()) return emptyList()
        val seen = hashSetOf<String>()
        return serialized.split(';').mapNotNull { entry ->
            val fields = entry.split(',', limit = 4)
            if (fields.size != 4) return@mapNotNull null
            val id = fields[0]
            if (!statIdPattern.matches(id) || !seen.add(id)) return@mapNotNull null
            val fixed = when (fields[1]) {
                "1" -> true
                "0" -> false
                else -> return@mapNotNull null
            }
            val first = fields[2].toDoubleOrNull()?.takeIf(Double::isFinite) ?: return@mapNotNull null
            val second = fields[3].toDoubleOrNull()?.takeIf(Double::isFinite) ?: return@mapNotNull null
            StatRange(id, minOf(first, second), maxOf(first, second), fixed)
        }
    }

    fun encodeMaterialIds(materialIds: Collection<String>): String {
        return materialIds.filter(itemIdPattern::matches).joinToString(";")
    }

    fun decodeMaterialIds(serialized: String?): List<String> {
        if (serialized.isNullOrBlank()) return emptyList()
        return serialized.split(';').filter(itemIdPattern::matches)
    }

    fun encodeRequirementClasses(values: Collection<String>): String =
        values.filter(profileIdPattern::matches).sorted().joinToString(";")

    fun decodeRequirementClasses(serialized: String?): Set<String> =
        serialized.orEmpty().split(';').filter(profileIdPattern::matches).toSet()

    fun encodeRequirementSkills(values: Map<String, Int>): String =
        values.filterKeys(profileIdPattern::matches).toSortedMap().entries.joinToString(";") { (id, value) ->
            "$id=${value.coerceAtLeast(0)}"
        }

    fun decodeRequirementSkills(serialized: String?): Map<String, Int> {
        if (serialized.isNullOrBlank()) return emptyMap()
        return serialized.split(';').mapNotNull { entry ->
            val separator = entry.indexOf('=')
            if (separator <= 0) return@mapNotNull null
            val id = entry.substring(0, separator)
            if (!profileIdPattern.matches(id)) return@mapNotNull null
            val value = entry.substring(separator + 1).toIntOrNull()?.coerceAtLeast(0) ?: return@mapNotNull null
            id to value
        }.toMap()
    }

    fun create(
        itemId: String,
        identified: Boolean,
        generateUuid: Boolean,
        rerolls: Int? = null,
        rolls: Map<String, Int> = emptyMap(),
    ): ManagedItemData {
        val uniqueId = if (generateUuid) UUID.randomUUID() else null
        return ManagedItemData(SCHEMA_VERSION, itemId, uniqueId, identified, rerolls?.coerceAtLeast(0), rolls)
    }

    fun createCrafted(
        crafted: CraftedItemData,
        rolls: Map<String, Int>,
    ): ManagedItemData {
        return ManagedItemData(
            schemaVersion = SCHEMA_VERSION,
            itemId = CRAFTED_ITEM_ID,
            uniqueId = UUID.randomUUID(),
            identified = true,
            rerolls = null,
            rolls = rolls,
            crafted = crafted,
        )
    }

    fun storageLore(data: ManagedItemData): List<String> {
        val hidden = "\u00a70"
        return buildList {
            add("${hidden}ERDAVIA_ITEM")
            add("${hidden}schema:${data.schemaVersion}")
            add("${hidden}id:${data.itemId}")
            add("${hidden}uuid:${data.uniqueId ?: "none"}")
            add("${hidden}identified:${if (data.identified) 1 else 0}")
            data.rerolls?.let { add("${hidden}rerolls:$it") }
            add("${hidden}rolls:${encodeRolls(data.rolls)}")
            data.crafted?.let { crafted ->
                add("${hidden}crafted:1")
                add("${hidden}equipment-type:${crafted.equipmentType.id}")
                add("${hidden}ranges:${encodeStatRanges(crafted.statRanges)}")
                add("${hidden}materials:${encodeMaterialIds(crafted.materialIds)}")
                add("${hidden}requirement-level:${crafted.requirements.level}")
                add("${hidden}requirement-classes:${encodeRequirementClasses(crafted.requirements.classes)}")
                add("${hidden}requirement-skills:${encodeRequirementSkills(crafted.requirements.skillPoints)}")
            }
        }
    }
}
