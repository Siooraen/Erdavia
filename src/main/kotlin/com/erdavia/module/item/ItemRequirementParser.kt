package com.erdavia.module.item

import com.erdavia.util.ConfigurationUtil.requiredInt
import com.erdavia.util.ConfigurationUtil.requiredSection
import com.erdavia.util.ConfigurationUtil.requiredStringList
import taboolib.module.configuration.Configuration
import java.util.Locale

object ItemRequirementParser {

    fun load(config: Configuration, itemPath: String, settings: ItemSettings): ItemRequirements {
        val path = "$itemPath.requirements"
        config.requiredSection(path)
        val level = config.requiredInt("$path.level")
        require(level >= 0) { "$path.level must be non-negative." }
        val classes = config.requiredStringList("$path.classes").map { value ->
            value.uppercase(Locale.ROOT).also { id ->
                require(id in settings.requirements.classes) { "$path contains unknown class '$value'." }
            }
        }.toSet()
        val skillPoints = config.requiredSection("$path.skills").getKeys(false).associate { rawId ->
            val id = rawId.uppercase(Locale.ROOT)
            require(id in settings.requirements.skills) { "$path contains unknown skill '$rawId'." }
            val value = config.get("$path.skills.$rawId") as? Number
                ?: error("$path.skills.$rawId must be an integer.")
            val points = value.toLong()
            require(value.toDouble() == points.toDouble() && points in 0..Int.MAX_VALUE.toLong()) {
                "$path.skills.$rawId must be a non-negative integer."
            }
            id to points.toInt()
        }.filterValues { it > 0 }
        return ItemRequirements(level, classes, skillPoints)
    }
}
