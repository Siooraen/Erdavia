package com.erdavia.module.item

import com.erdavia.util.ConfigurationUtil.optionalPositiveInt
import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredDouble
import com.erdavia.util.ConfigurationUtil.requiredMapList
import com.erdavia.util.ConfigurationUtil.requiredIntegerList
import com.erdavia.util.ConfigurationUtil.requiredSection
import com.erdavia.util.ConfigurationUtil.requiredString
import com.erdavia.util.ConfigurationUtil.requiredStringList
import com.erdavia.module.item.type.EquipmentKind
import com.erdavia.module.item.type.EquipmentCategory
import com.erdavia.module.player.PlayerClass
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.Registry
import taboolib.module.configuration.Configuration
import java.util.Locale
import kotlin.math.roundToLong

data class ItemDisplaySettings(
    val baseStatsLore: List<String>,
    val baseStatLine: String,
    val statsLore: List<String>,
    val statLine: String,
    val materialPropertyLine: String,
    val valueColors: ItemValueColorSettings,
    val identifiedTemplates: Map<String, IdentifiedItemTemplate>,
    val unidentifiedTemplates: Map<String, UnidentifiedItemTemplate>,
    val materialTemplates: Map<String, IdentifiedItemTemplate>,
)

data class ItemDescriptionSettings(
    val enabled: Boolean,
    val defaultLines: List<String>,
)

data class ItemValueColorSettings(
    val positive: String,
    val negative: String,
)

data class ItemRequirementDisplaySettings(
    val lore: List<String>,
    val satisfiedIcon: String,
    val unsatisfiedIcon: String,
    val classSeparator: String,
    val levelLine: String,
    val classLine: String,
    val skillLine: String,
)

data class ItemRequirementSettings(
    val classes: Map<String, RequirementDefinition>,
    val skills: Map<String, RequirementDefinition>,
    val display: ItemRequirementDisplaySettings,
)

data class ItemAdminBrowserSettings(
    val enabled: Boolean,
    val loreSeparator: String,
    val defaultMaterial: String,
    val defaultRarity: String,
    val defaultEquipmentType: EquipmentKind,
    val defaultBaseStat: String,
    val defaultStat: String,
    val defaultIdentifiedTemplate: String,
    val defaultUnidentifiedTemplate: String,
    val defaultMaterialTemplate: String,
)

data class IdentifierSettings(
    val enabled: Boolean,
    val commandEnabled: Boolean,
    val npcEnabled: Boolean,
    val npcName: String,
    val ui: IdentifierUiSettings,
    val animation: IdentifierAnimationSettings,
    val messages: IdentifierMessageSettings,
)

data class IdentifierUiSettings(
    val title: String,
    val inputSlots: List<Int>,
    val startButton: IdentifierButtonSettings,
    val runningButton: IdentifierButtonSettings,
)

data class IdentifierButtonSettings(
    val material: String,
    val name: String,
    val lore: List<String>,
    val customModelData: Int?,
)

data class IdentifierSoundSettings(
    val name: String,
    val volume: Float,
    val pitch: Float,
)

data class IdentifierAnimationSettings(
    val durationTicks: Long,
    val interval: IdentifierAnimationIntervalSettings,
    val itemName: String,
    val itemLore: List<String>,
    val frames: List<IdentifierAnimationFrame>,
    val sound: IdentifierSoundSettings,
    val completionSound: IdentifierSoundSettings,
)

data class IdentifierAnimationIntervalSettings(
    val segments: List<IdentifierAnimationIntervalSegment>,
) {

    val durationTicks: Long = segments.sumOf(IdentifierAnimationIntervalSegment::durationTicks)

    fun ticksAt(elapsedTicks: Long): Long {
        var segmentStart = 0L
        segments.forEach { segment ->
            val segmentEnd = segmentStart + segment.durationTicks
            if (elapsedTicks < segmentEnd) {
                val progress = (elapsedTicks - segmentStart).toDouble() / segment.durationTicks.toDouble()
                return segment.ticksAt(progress).coerceAtMost(segmentEnd - elapsedTicks)
            }
            segmentStart = segmentEnd
        }
        return segments.last().endTicks
    }
}

data class IdentifierAnimationIntervalSegment(
    val durationTicks: Long,
    val startTicks: Long,
    val endTicks: Long,
    val easing: IdentifierAnimationEasing,
) {

    fun ticksAt(progress: Double): Long {
        val clamped = progress.coerceIn(0.0, 1.0)
        val factor = when (easing) {
            IdentifierAnimationEasing.LINEAR -> clamped
            IdentifierAnimationEasing.EASE_IN -> clamped * clamped
            IdentifierAnimationEasing.EASE_OUT -> 1.0 - (1.0 - clamped) * (1.0 - clamped)
            IdentifierAnimationEasing.EASE_IN_OUT -> if (clamped < 0.5) {
                2.0 * clamped * clamped
            } else {
                1.0 - (-2.0 * clamped + 2.0).let { it * it } / 2.0
            }
        }
        return (startTicks + (endTicks - startTicks) * factor).roundToLong().coerceAtLeast(1L)
    }
}

enum class IdentifierAnimationEasing {
    LINEAR,
    EASE_IN,
    EASE_OUT,
    EASE_IN_OUT;

    companion object {

        fun parse(value: String?): IdentifierAnimationEasing {
            return entries.firstOrNull { it.name == value?.uppercase(Locale.ROOT) }
                ?: error("Unknown identifier animation easing '$value'.")
        }
    }
}

data class IdentifierAnimationFrame(
    val material: String,
    val customModelData: Int?,
)

data class IdentifierMessageSettings(
    val invalidItem: IdentifierMessage,
    val full: IdentifierMessage,
    val empty: IdentifierMessage,
    val running: IdentifierMessage,
    val completed: IdentifierMessage,
)

data class IdentifierMessage(val enabled: Boolean, val text: String)

data class ItemSettings(
    val enabled: Boolean,
    val identifier: IdentifierSettings,
    val adminBrowser: ItemAdminBrowserSettings,
    val description: ItemDescriptionSettings,
    val attackSpeeds: Map<String, String>,
    val display: ItemDisplaySettings,
    val rarities: Map<String, ItemRarity>,
    val baseStats: Map<String, BaseStatDefinition>,
    val stats: Map<String, StatDefinition>,
    val requirements: ItemRequirementSettings,
) {

    companion object {

        fun from(config: Configuration): ItemSettings {
            val rarities = loadRarities(config)
            val baseStats = loadBaseStats(config)
            val stats = loadStats(config)
            val requirements = loadRequirements(config)
            val display = loadDisplay(config)
            val description = ItemDescriptionSettings(
                enabled = config.requiredBoolean("description.enabled"),
                defaultLines = config.requiredStringList("description.default"),
            )
            val attackSpeeds = config.requiredSection("attack-speeds").getKeys(false).associate { rawId ->
                rawId.uppercase(Locale.ROOT) to config.requiredString("attack-speeds.$rawId")
            }.also { require(it.isNotEmpty()) { "item.yml path 'attack-speeds' must not be empty." } }
            val inputSlots = config.requiredIntegerList("identifier.ui.input-slots")
            require(inputSlots.isNotEmpty()) { "identifier.ui.input-slots must not be empty." }
            require(inputSlots.all { it in 0..7 }) {
                "identifier.ui.input-slots must only contain slots 0 through 7."
            }
            require(inputSlots.distinct().size == inputSlots.size) {
                "identifier.ui.input-slots must not contain duplicates."
            }
            return ItemSettings(
                enabled = config.requiredBoolean("enabled"),
                identifier = IdentifierSettings(
                    enabled = config.requiredBoolean("identifier.enabled"),
                    commandEnabled = config.requiredBoolean("identifier.command-enabled"),
                    npcEnabled = config.requiredBoolean("identifier.npc.enabled"),
                    npcName = config.requiredString("identifier.npc.name"),
                    ui = IdentifierUiSettings(
                        title = config.requiredString("identifier.ui.title"),
                        inputSlots = inputSlots,
                        startButton = loadIdentifierButton(config, "identifier.ui.start-button"),
                        runningButton = loadIdentifierButton(config, "identifier.ui.running-button"),
                    ),
                    animation = loadIdentifierAnimation(config),
                    messages = IdentifierMessageSettings(
                        invalidItem = loadIdentifierMessage(config, "identifier.messages.invalid-item"),
                        full = loadIdentifierMessage(config, "identifier.messages.full"),
                        empty = loadIdentifierMessage(config, "identifier.messages.empty"),
                        running = loadIdentifierMessage(config, "identifier.messages.running"),
                        completed = loadIdentifierMessage(config, "identifier.messages.completed"),
                    ),
                ),
                adminBrowser = loadAdminBrowser(config, rarities, baseStats, stats, display),
                description = description,
                attackSpeeds = attackSpeeds,
                display = display,
                rarities = rarities,
                baseStats = baseStats,
                stats = stats,
                requirements = requirements,
            )
        }

        private fun loadIdentifierMessage(config: Configuration, path: String): IdentifierMessage {
            return IdentifierMessage(
                enabled = config.requiredBoolean("$path.enabled"),
                text = config.requiredString("$path.text"),
            )
        }

        private fun loadAdminBrowser(
            config: Configuration,
            rarities: Map<String, ItemRarity>,
            baseStats: Map<String, BaseStatDefinition>,
            stats: Map<String, StatDefinition>,
            display: ItemDisplaySettings,
        ): ItemAdminBrowserSettings {
            val material = config.requiredString("admin-browser.defaults.material").uppercase(Locale.ROOT)
            require(Material.matchMaterial(material) != null) {
                "Unknown admin-browser.defaults.material '$material'."
            }
            val rarity = config.requiredString("admin-browser.defaults.rarity").uppercase(Locale.ROOT)
            require(rarity in rarities) { "Unknown admin-browser.defaults.rarity '$rarity'." }
            val equipmentTypeId = config.requiredString("admin-browser.defaults.equipment-type").uppercase(Locale.ROOT)
            val equipmentType = EquipmentKind.entries.firstOrNull { it.id == equipmentTypeId }
                ?: error("Unknown admin-browser.defaults.equipment-type '$equipmentTypeId'.")
            val stat = config.requiredString("admin-browser.defaults.stat").lowercase(Locale.ROOT)
            require(stat in stats) { "Unknown admin-browser.defaults.stat '$stat'." }
            val baseStat = config.requiredString("admin-browser.defaults.base-stat").lowercase(Locale.ROOT)
            require(baseStat in baseStats) { "Unknown admin-browser.defaults.base-stat '$baseStat'." }
            val identifiedTemplate = config.requiredString("admin-browser.defaults.identified-template")
                .lowercase(Locale.ROOT)
            require(identifiedTemplate in display.identifiedTemplates) {
                "Unknown admin-browser.defaults.identified-template '$identifiedTemplate'."
            }
            val unidentifiedTemplate = config.requiredString("admin-browser.defaults.unidentified-template")
                .lowercase(Locale.ROOT)
            require(unidentifiedTemplate in display.unidentifiedTemplates) {
                "Unknown admin-browser.defaults.unidentified-template '$unidentifiedTemplate'."
            }
            val materialTemplate = config.requiredString("admin-browser.defaults.material-template").lowercase(Locale.ROOT)
            require(materialTemplate in display.materialTemplates) {
                "Unknown admin-browser.defaults.material-template '$materialTemplate'."
            }
            val separator = config.requiredString("admin-browser.input.lore-separator")
            require(separator.isNotEmpty()) { "admin-browser.input.lore-separator must not be empty." }
            return ItemAdminBrowserSettings(
                enabled = config.requiredBoolean("admin-browser.enabled"),
                loreSeparator = separator,
                defaultMaterial = material,
                defaultRarity = rarity,
                defaultEquipmentType = equipmentType,
                defaultBaseStat = baseStat,
                defaultStat = stat,
                defaultIdentifiedTemplate = identifiedTemplate,
                defaultUnidentifiedTemplate = unidentifiedTemplate,
                defaultMaterialTemplate = materialTemplate,
            )
        }

        private fun loadIdentifierButton(
            config: Configuration,
            path: String,
        ): IdentifierButtonSettings {
            val material = config.requiredString("$path.material").uppercase(Locale.ROOT)
            require(Material.matchMaterial(material) != null) {
                "Unknown identifier button material '$material' at '$path'."
            }
            return IdentifierButtonSettings(
                material = material,
                name = config.requiredString("$path.name"),
                lore = config.requiredStringList("$path.lore"),
                customModelData = config.optionalPositiveInt("$path.custom-model-data"),
            )
        }

        private fun loadIdentifierSound(
            config: Configuration,
            path: String,
        ): IdentifierSoundSettings {
            val name = config.requiredString("$path.name")
            val volume = config.requiredDouble("$path.volume")
            val pitch = config.requiredDouble("$path.pitch")
            val key = NamespacedKey.fromString(name)
            require(key != null && Registry.SOUNDS[key] != null) {
                "$path.name must be a valid Minecraft sound key, but was '$name'."
            }
            require(volume.isFinite() && volume >= 0.0) { "$path.volume must be a finite non-negative number." }
            require(pitch.isFinite() && pitch in 0.5..2.0) { "$path.pitch must be between 0.5 and 2.0." }
            return IdentifierSoundSettings(
                name = name,
                volume = volume.toFloat(),
                pitch = pitch.toFloat(),
            )
        }

        private fun loadIdentifierAnimation(config: Configuration): IdentifierAnimationSettings {
            val interval = loadAnimationInterval(config)
            val frames = config.requiredMapList("identifier.animation.frames").map { frame ->
                val materialName = frame["material"]?.toString()?.takeIf(String::isNotBlank)
                    ?: error("Every identifier.animation.frames entry requires material.")
                val material = Material.matchMaterial(materialName)
                    ?: error("Unknown identifier animation material '$materialName'.")
                IdentifierAnimationFrame(
                    material = material.name,
                    customModelData = optionalPositiveInt(frame, "custom-model-data", "identifier.animation.frames"),
                )
            }.also { values ->
                require(values.distinctBy(IdentifierAnimationFrame::material).size == values.size) {
                    "identifier.animation.frames must not contain duplicate materials."
                }
                require(values.isEmpty() || values.size >= 2) {
                    "identifier.animation.frames must be empty or contain at least two different materials."
                }
            }
            return IdentifierAnimationSettings(
                durationTicks = interval.durationTicks,
                interval = interval,
                itemName = config.requiredString("identifier.animation.item-name"),
                itemLore = config.requiredStringList("identifier.animation.item-lore"),
                frames = frames,
                sound = loadIdentifierSound(config, "identifier.animation.sound"),
                completionSound = loadIdentifierSound(config, "identifier.animation.completion-sound"),
            )
        }

        private fun loadAnimationInterval(config: Configuration): IdentifierAnimationIntervalSettings {
            val segments = config.requiredMapList("identifier.animation.interval.segments").map { segment ->
                val duration = requiredPositiveLong(segment, "duration-ticks", "identifier.animation.interval.segments")
                val startTicks = requiredPositiveLong(segment, "start-ticks", "identifier.animation.interval.segments")
                val endTicks = requiredPositiveLong(segment, "end-ticks", "identifier.animation.interval.segments")
                IdentifierAnimationIntervalSegment(
                    durationTicks = duration,
                    startTicks = startTicks,
                    endTicks = endTicks,
                    easing = IdentifierAnimationEasing.parse(
                        segment["easing"]?.toString()
                            ?: error("Every identifier animation interval segment requires easing."),
                    ),
                )
            }
            require(segments.isNotEmpty()) { "identifier.animation.interval.segments must not be empty." }
            return IdentifierAnimationIntervalSettings(segments)
        }

        private fun loadDisplay(config: Configuration): ItemDisplaySettings {
            return ItemDisplaySettings(
                baseStatsLore = config.requiredStringList("display.base-stats"),
                baseStatLine = config.requiredString("display.base-stat-line"),
                statsLore = config.requiredStringList("display.stats"),
                statLine = config.requiredString("display.stat-line"),
                materialPropertyLine = config.requiredString("display.material-property-line"),
                valueColors = ItemValueColorSettings(
                    positive = config.requiredString("display.value-colors.positive"),
                    negative = config.requiredString("display.value-colors.negative"),
                ),
                identifiedTemplates = loadIdentifiedTemplates(config),
                unidentifiedTemplates = loadUnidentifiedTemplates(config),
                materialTemplates = loadMaterialTemplates(config),
            )
        }

        private fun loadIdentifiedTemplates(config: Configuration): Map<String, IdentifiedItemTemplate> {
            val templates = config.requiredSection("templates.identified").getKeys(false)
                .associate { rawId ->
                    val id = rawId.lowercase(Locale.ROOT)
                    val path = "templates.identified.$rawId"
                    id to IdentifiedItemTemplate(
                        id = id,
                        name = config.requiredString("$path.name"),
                        pages = loadPages(config, path),
                    )
                }
            require("default" in templates) { "item.yml must define templates.identified.default." }
            return templates
        }

        private fun loadUnidentifiedTemplates(config: Configuration): Map<String, UnidentifiedItemTemplate> {
            val templates = config.requiredSection("templates.unidentified").getKeys(false)
                .associate { rawId ->
                    val id = rawId.lowercase(Locale.ROOT)
                    val path = "templates.unidentified.$rawId"
                    id to UnidentifiedItemTemplate(
                        id = id,
                        name = config.requiredString("$path.name"),
                        material = loadUnidentifiedMaterial(config, "$path.material"),
                        customModelData = config.optionalPositiveInt("$path.custom-model-data"),
                        pages = loadPages(config, path),
                    )
                }
            require("default" in templates) { "item.yml must define templates.unidentified.default." }
            return templates
        }

        private fun loadMaterialTemplates(config: Configuration): Map<String, IdentifiedItemTemplate> {
            val section = config.requiredSection("templates.material")
            val templates = section.getKeys(false).associate { rawId ->
                val id = rawId.lowercase(Locale.ROOT)
                val path = "templates.material.$rawId"
                id to IdentifiedItemTemplate(
                    id = id,
                    name = config.requiredString("$path.name"),
                    pages = loadPages(config, path),
                )
            }
            require("default" in templates) { "item.yml must define templates.material.default." }
            return templates
        }

        private fun loadPages(config: Configuration, path: String): List<ItemLorePageTemplate> {
            val pages = config.requiredMapList("$path.pages").mapIndexed { index, page ->
                val lines = page["lore"]
                require(lines is List<*> && lines.all { it is String }) {
                    "Configuration '$path.pages[$index].lore' must be a list of strings."
                }
                ItemLorePageTemplate(lines.filterIsInstance<String>())
            }
            require(pages.isNotEmpty()) { "Configuration '$path.pages' must not be empty." }
            return pages
        }

        private fun loadRarities(config: Configuration): Map<String, ItemRarity> {
            val section = config.requiredSection("rarities")
            val configured = section.getKeys(false).associate { rawId ->
                val id = rawId.normalizedId()
                id to ItemRarity(
                    id = id,
                    displayName = config.requiredString("rarities.$rawId.display-name"),
                    color = config.requiredString("rarities.$rawId.color"),
                )
            }
            require(configured.isNotEmpty()) { "item.yml path 'rarities' must not be empty." }
            require("CRAFTED" in configured) { "item.yml must explicitly define rarity CRAFTED." }
            return configured
        }

        private fun loadStats(config: Configuration): Map<String, StatDefinition> {
            val section = config.requiredSection("stats")
            return section.getKeys(false).associate { rawId ->
                val id = rawId.lowercase(Locale.ROOT)
                val path = "stats.$rawId"
                val percentage = config.requiredBoolean("$path.percentage")
                val valueSuffix = config.requiredString("$path.value-suffix")
                id to StatDefinition(
                    id = id,
                    displayName = config.requiredString("$path.display-name"),
                    color = config.requiredString("$path.color"),
                    valueSuffix = valueSuffix,
                    percentage = percentage,
                    reverseColor = config.requiredBoolean("$path.reverse-color"),
                )
            }.also { require(it.isNotEmpty()) { "item.yml path 'stats' must not be empty." } }
        }

        private fun loadBaseStats(config: Configuration): Map<String, BaseStatDefinition> {
            val section = config.requiredSection("base-stats")
            return section.getKeys(false).associate { rawId ->
                val id = rawId.lowercase(Locale.ROOT)
                val path = "base-stats.$rawId"
                id to BaseStatDefinition(
                    id = id,
                    displayName = config.requiredString("$path.display-name"),
                    color = config.requiredString("$path.color"),
                    valueSuffix = config.requiredString("$path.value-suffix"),
                )
            }.also { require(it.isNotEmpty()) { "item.yml path 'base-stats' must not be empty." } }
        }

        private fun loadRequirements(config: Configuration): ItemRequirementSettings {
            val classes = loadRequirementDefinitions(config, "requirements.classes")
            val supportedClasses = PlayerClass.entries.map(PlayerClass::id).toSet()
            require(classes.keys == supportedClasses) {
                "item.yml requirements.classes must define exactly ${supportedClasses.sorted()}."
            }
            val skills = loadRequirementDefinitions(config, "requirements.skills")
            return ItemRequirementSettings(
                classes = classes,
                skills = skills,
                display = ItemRequirementDisplaySettings(
                    lore = config.requiredStringList("requirements.display.lore"),
                    satisfiedIcon = config.requiredString("requirements.display.satisfied-icon"),
                    unsatisfiedIcon = config.requiredString("requirements.display.unsatisfied-icon"),
                    classSeparator = config.requiredString("requirements.display.class-separator"),
                    levelLine = config.requiredString("requirements.display.level-line"),
                    classLine = config.requiredString("requirements.display.class-line"),
                    skillLine = config.requiredString("requirements.display.skill-line"),
                ),
            )
        }

        private fun loadRequirementDefinitions(
            config: Configuration,
            path: String,
        ): Map<String, RequirementDefinition> {
            return config.requiredSection(path).getKeys(false).associate { rawId ->
                val id = rawId.uppercase(Locale.ROOT)
                require(id.matches(Regex("[A-Z0-9_-]{1,48}"))) { "$path contains invalid ID '$rawId'." }
                id to RequirementDefinition(
                    id = id,
                    displayName = config.requiredString("$path.$rawId.display-name"),
                )
            }.also { require(it.isNotEmpty()) { "item.yml path '$path' must not be empty." } }
        }

        private fun loadUnidentifiedMaterial(config: Configuration, path: String): String? {
            val material = config.requiredString(path).uppercase(Locale.ROOT)
            if (material == "SOURCE") return null
            require(Material.matchMaterial(material) != null) { "Unknown unidentified item material '$material' at '$path'." }
            return material
        }

        private fun optionalPositiveInt(values: Map<*, *>, key: String, path: String): Int? {
            val raw = values[key] ?: return null
            require(raw is Number) { "$path entry '$key' must be an integer." }
            val asLong = raw.toLong()
            require(raw.toDouble() == asLong.toDouble() && asLong in 0..Int.MAX_VALUE.toLong()) {
                "$path entry '$key' must be zero or a positive integer."
            }
            return asLong.toInt().takeIf { it > 0 }
        }

        private fun requiredPositiveLong(values: Map<*, *>, key: String, path: String): Long {
            val raw = values[key]
            require(raw is Number) { "$path entry '$key' must be a positive integer." }
            val result = raw.toLong()
            require(raw.toDouble() == result.toDouble() && result > 0L) {
                "$path entry '$key' must be a positive integer."
            }
            return result
        }

        private fun String.normalizedId(): String = uppercase(Locale.ROOT)
    }
}
