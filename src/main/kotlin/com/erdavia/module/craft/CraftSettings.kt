package com.erdavia.module.craft

import com.erdavia.module.item.IdentifiedItemTemplate
import com.erdavia.module.item.ItemLorePageTemplate
import com.erdavia.module.item.type.EquipmentKind
import com.erdavia.util.ConfigurationUtil.optionalPositiveInt
import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredInt
import com.erdavia.util.ConfigurationUtil.requiredIntegerList
import com.erdavia.util.ConfigurationUtil.requiredMapList
import com.erdavia.util.ConfigurationUtil.requiredSection
import com.erdavia.util.ConfigurationUtil.requiredString
import com.erdavia.util.ConfigurationUtil.requiredStringList
import org.bukkit.Material
import taboolib.module.configuration.Configuration
import java.util.Locale

data class CraftButtonSettings(
    val material: String,
    val customModelData: Int?,
    val name: String,
    val lore: List<String>,
)

data class CraftUiSettings(
    val title: String,
    val rows: Int,
    val inputSlots: List<Int>,
    val typeSlot: Int,
    val craftSlot: Int,
    val closeSlot: Int,
    val typeButton: CraftButtonSettings,
    val craftButton: CraftButtonSettings,
    val closeButton: CraftButtonSettings,
)

data class CraftedDisplayTemplate(
    val id: String,
    val material: String,
    val customModelData: Int?,
    val name: String,
    val pages: List<ItemLorePageTemplate>,
    val attackSpeed: String?,
) {
    fun identified(): IdentifiedItemTemplate = IdentifiedItemTemplate(id, name, pages)
}

data class CraftDisplaySettings(
    val baseName: String,
    val defaultTemplate: String,
    val templates: Map<String, CraftedDisplayTemplate>,
    val typeTemplates: Map<EquipmentKind, String>,
) {
    fun template(type: EquipmentKind): CraftedDisplayTemplate {
        return templates.getValue(typeTemplates.getValue(type))
    }
}

data class CraftMessageSettings(
    val invalidMaterial: String,
    val full: String,
    val empty: String,
    val incompatibleRequirements: String,
    val success: String,
)

data class CraftSettings(
    val enabled: Boolean,
    val ui: CraftUiSettings,
    val display: CraftDisplaySettings,
    val messages: CraftMessageSettings,
) {
    companion object {

        fun from(config: Configuration): CraftSettings {
            val rows = config.requiredInt("ui.rows")
            require(rows in 1..6) { "craft.yml ui.rows must be between 1 and 6." }
            val inventorySize = rows * 9
            val inputSlots = config.requiredIntegerList("ui.input-slots")
            require(inputSlots.all { it in 0 until inventorySize }) {
                "craft.ui.input-slots contains a slot outside the configured inventory."
            }
            require(inputSlots.distinct().size == inputSlots.size) {
                "craft.ui.input-slots must not contain duplicates."
            }
            require(inputSlots.size == 8) { "craft.ui.input-slots must contain exactly eight unique slots." }
            val typeSlot = config.requiredInt("ui.type-slot")
            val craftSlot = config.requiredInt("ui.craft-slot")
            val closeSlot = config.requiredInt("ui.close-slot")
            val reserved = listOf(typeSlot, craftSlot, closeSlot)
            require(reserved.all { it in 0 until inventorySize } && reserved.distinct().size == reserved.size) {
                "craft UI action slots must be unique and inside the configured inventory."
            }
            require(reserved.none(inputSlots::contains)) { "craft UI action slots cannot overlap input slots." }
            return CraftSettings(
                enabled = config.requiredBoolean("enabled"),
                ui = CraftUiSettings(
                    title = config.requiredString("ui.title"),
                    rows = rows,
                    inputSlots = inputSlots,
                    typeSlot = typeSlot,
                    craftSlot = craftSlot,
                    closeSlot = closeSlot,
                    typeButton = button(config, "ui.type-button"),
                    craftButton = button(config, "ui.craft-button"),
                    closeButton = button(config, "ui.close-button"),
                ),
                display = display(config),
                messages = CraftMessageSettings(
                    invalidMaterial = config.requiredString("messages.invalid-material"),
                    full = config.requiredString("messages.full"),
                    empty = config.requiredString("messages.empty"),
                    incompatibleRequirements = config.requiredString("messages.incompatible-requirements"),
                    success = config.requiredString("messages.success"),
                ),
            )
        }

        private fun display(config: Configuration): CraftDisplaySettings {
            val templates = config.requiredSection("display.templates").getKeys(false)
                .associate { rawId ->
                    val id = rawId.lowercase(Locale.ROOT)
                    val path = "display.templates.$rawId"
                    val material = config.requiredString("$path.material").uppercase(Locale.ROOT)
                    require(Material.matchMaterial(material) != null) {
                        "Unknown crafted display material '$material' in template '$id'."
                    }
                    id to CraftedDisplayTemplate(
                        id = id,
                        material = material,
                        customModelData = config.optionalPositiveInt("$path.custom-model-data"),
                        name = config.requiredString("$path.name"),
                        pages = config.requiredMapList("$path.pages").mapIndexed { index, page ->
                            val lines = page["lore"]
                            require(lines is List<*> && lines.all { it is String }) {
                                "craft.yml $path.pages[$index].lore must be a list of strings."
                            }
                            ItemLorePageTemplate(lines.filterIsInstance<String>())
                        },
                        attackSpeed = config.getString("$path.attack-speed")?.uppercase(Locale.ROOT),
                    )
                }
            require(templates.isNotEmpty()) { "craft.yml path 'display.templates' must not be empty." }
            val defaultTemplate = config.requiredString("display.default-template").lowercase(Locale.ROOT)
            require(defaultTemplate in templates) { "Unknown crafted default template '$defaultTemplate'." }
            val typeTemplates = EquipmentKind.entries.associateWith { type ->
                val requested = config.requiredString("display.type-templates.${type.id}").lowercase(Locale.ROOT)
                require(requested in templates) { "Unknown crafted template '$requested' for ${type.id}." }
                requested
            }
            return CraftDisplaySettings(
                baseName = config.requiredString("display.base-name"),
                defaultTemplate = defaultTemplate,
                templates = templates.toMap(),
                typeTemplates = typeTemplates,
            )
        }

        private fun button(
            config: Configuration,
            path: String,
        ): CraftButtonSettings {
            val material = config.requiredString("$path.material").uppercase(Locale.ROOT)
            require(Material.matchMaterial(material) != null) { "Unknown craft button material '$material' at '$path'." }
            return CraftButtonSettings(
                material = material,
                customModelData = config.optionalPositiveInt("$path.custom-model-data"),
                name = config.requiredString("$path.name"),
                lore = config.requiredStringList("$path.lore"),
            )
        }
    }
}
