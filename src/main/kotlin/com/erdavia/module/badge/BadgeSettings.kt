package com.erdavia.module.badge

import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredInt
import com.erdavia.util.ConfigurationUtil.requiredIntegerList
import com.erdavia.util.ConfigurationUtil.requiredSection
import com.erdavia.util.ConfigurationUtil.requiredString
import com.erdavia.util.ConfigurationUtil.requiredStringList
import org.bukkit.Material
import taboolib.module.configuration.Configuration
import java.util.Locale

data class PageableUiSettings(
    val title: String,
    val rows: Int,
    val slots: List<Int>,
    val previousSlot: Int,
    val nextSlot: Int,
    val closeSlot: Int,
)

data class AdminListUiSettings(
    val page: PageableUiSettings,
    val addSlot: Int,
)

data class EditorUiSettings(
    val title: String,
    val rows: Int,
    val previewSlot: Int,
    val nameSlot: Int,
    val loreSlot: Int,
    val raritySlot: Int,
    val obtainSlot: Int,
    val customModelDataSlot: Int,
    val playersSlot: Int,
    val deleteSlot: Int,
    val backSlot: Int,
)

data class BadgeSettings(
    val enabled: Boolean,
    val defaultName: String,
    val defaultLore: List<String>,
    val defaultRarity: String,
    val defaultObtainMethod: String,
    val defaultCustomModelData: Int?,
    val loreTemplate: List<String>,
    val adminLoreTemplate: List<String>,
    val inputCancelWord: String,
    val inputClearWord: String,
    val loreSeparator: String,
    val adminList: AdminListUiSettings,
    val ownedList: PageableUiSettings,
    val playerList: PageableUiSettings,
    val editor: EditorUiSettings,
    val materials: Map<String, String>,
    val texts: Map<String, String>,
    val rarities: List<BadgeRarity>,
) {

    fun rarity(id: String): BadgeRarity {
        return rarities.firstOrNull { it.id.equals(id, ignoreCase = true) }
            ?: error("Unknown badge rarity '$id'.")
    }

    fun nextRarity(id: String): BadgeRarity {
        val current = rarities.indexOfFirst { it.id.equals(id, ignoreCase = true) }
        require(current >= 0) { "Unknown badge rarity '$id'." }
        return rarities[(current + 1).mod(rarities.size)]
    }

    fun material(key: String): String = materials.getValue(key)

    fun text(key: String): String = texts.getValue(key)

    companion object {

        fun from(config: Configuration): BadgeSettings {
            val rarities = loadRarities(config)
            val adminPageBase = page(config, "ui.admin-list")
            val adminPage = adminPageBase.copy(
                closeSlot = slot(config, "ui.admin-list.close-slot", adminPageBase.rows),
            )
            val editorRows = rows(config, "ui.editor.rows")
            val defaultRarity = config.requiredString("defaults.rarity").uppercase(Locale.ROOT)
            require(rarities.any { it.id == defaultRarity }) { "Unknown default badge rarity '$defaultRarity'." }
            val inputCancelWord = config.requiredString("input.cancel-word")
            val inputClearWord = config.requiredString("input.clear-word")
            val loreSeparator = config.requiredString("input.lore-separator")
            require(inputCancelWord.isNotBlank()) { "badge.yml input.cancel-word must not be blank." }
            require(inputClearWord.isNotBlank()) { "badge.yml input.clear-word must not be blank." }
            require(loreSeparator.isNotEmpty()) { "badge.yml input.lore-separator must not be empty." }

            return BadgeSettings(
                enabled = config.requiredBoolean("enabled"),
                defaultName = config.requiredString("defaults.name"),
                defaultLore = config.requiredStringList("defaults.lore"),
                defaultRarity = defaultRarity,
                defaultObtainMethod = config.requiredString("defaults.obtain-method"),
                defaultCustomModelData = BadgeModule.normalizeCustomModelData(
                    config.requiredInt("defaults.custom-model-data"),
                ),
                loreTemplate = config.requiredStringList("display.lore"),
                adminLoreTemplate = config.requiredStringList("display.admin-lore"),
                inputCancelWord = inputCancelWord,
                inputClearWord = inputClearWord,
                loreSeparator = loreSeparator,
                adminList = AdminListUiSettings(
                    page = adminPage,
                    addSlot = slot(config, "ui.admin-list.add-slot", adminPage.rows),
                ),
                ownedList = page(config, "ui.owned-list"),
                playerList = page(config, "ui.player-list"),
                editor = EditorUiSettings(
                    title = config.requiredString("ui.editor.title"),
                    rows = editorRows,
                    previewSlot = slot(config, "ui.editor.preview-slot", editorRows),
                    nameSlot = slot(config, "ui.editor.name-slot", editorRows),
                    loreSlot = slot(config, "ui.editor.lore-slot", editorRows),
                    raritySlot = slot(config, "ui.editor.rarity-slot", editorRows),
                    obtainSlot = slot(config, "ui.editor.obtain-slot", editorRows),
                    customModelDataSlot = slot(config, "ui.editor.custom-model-data-slot", editorRows),
                    playersSlot = slot(config, "ui.editor.players-slot", editorRows),
                    deleteSlot = slot(config, "ui.editor.delete-slot", editorRows),
                    backSlot = slot(config, "ui.editor.back-slot", editorRows),
                ),
                materials = loadMaterials(config),
                texts = loadTexts(config),
                rarities = rarities,
            )
        }

        private fun page(config: Configuration, path: String): PageableUiSettings {
            val rows = rows(config, "$path.rows")
            val slots = config.requiredIntegerList("$path.slots")
            require(slots.isNotEmpty()) { "$path.slots must not be empty." }
            require(slots.all { it in 0 until rows * 9 }) { "$path.slots contains an out-of-range slot." }
            require(slots.distinct().size == slots.size) { "$path.slots must not contain duplicates." }
            return PageableUiSettings(
                title = config.requiredString("$path.title"),
                rows = rows,
                slots = slots,
                previousSlot = slot(config, "$path.previous-slot", rows),
                nextSlot = slot(config, "$path.next-slot", rows),
                closeSlot = slot(config, "$path.close-slot", rows),
            )
        }

        private fun slot(config: Configuration, path: String, rows: Int): Int {
            val slot = config.requiredInt(path)
            require(slot in 0 until rows * 9) { "$path must be inside the configured inventory." }
            return slot
        }

        private fun rows(config: Configuration, path: String): Int {
            val rows = config.requiredInt(path)
            require(rows in 1..6) { "$path must be between 1 and 6." }
            return rows
        }

        private fun sectionMap(config: Configuration, path: String): Map<String, String> {
            val section = config.requiredSection(path)
            return section.getKeys(false).associateWith { key ->
                requireNotNull(section.getString(key)) { "Configuration '${config.name}' path '$path.$key' must be a string." }
            }
        }

        private fun loadMaterials(config: Configuration): Map<String, String> {
            val materials = sectionMap(config, "ui.materials")
            val required = setOf(
                "add", "previous", "next", "close", "name", "lore", "rarity", "obtain",
                "custom-model-data", "players", "delete", "back", "confirm", "cancel", "player",
            )
            require(materials.keys.containsAll(required)) {
                "badge.yml ui.materials is missing keys ${required - materials.keys}."
            }
            return materials.mapValues { (key, value) ->
                val material = value.uppercase(Locale.ROOT)
                require(Material.matchMaterial(material) != null) { "Unknown badge UI material '$value' for '$key'." }
                material
            }
        }

        private fun loadTexts(config: Configuration): Map<String, String> {
            val texts = sectionMap(config, "ui.texts")
            val required = setOf(
                "add", "previous", "next", "close", "edit-name", "edit-lore", "edit-rarity",
                "edit-obtain", "edit-custom-model-data", "manage-players", "delete", "back",
                "confirm-delete", "cancel-delete",
            )
            require(texts.keys.containsAll(required)) {
                "badge.yml ui.texts is missing keys ${required - texts.keys}."
            }
            return texts
        }

        private fun loadRarities(config: Configuration): List<BadgeRarity> {
            val section = config.requiredSection("rarities")
            val loaded = section.getKeys(false).map { key ->
                val id = key.uppercase(Locale.ROOT)
                BadgeRarity(
                    id = id,
                    displayName = config.requiredString("rarities.$key.display-name"),
                    color = config.requiredString("rarities.$key.color"),
                )
            }
            require(loaded.isNotEmpty()) { "badge.yml path 'rarities' must not be empty." }
            return loaded
        }
    }
}
