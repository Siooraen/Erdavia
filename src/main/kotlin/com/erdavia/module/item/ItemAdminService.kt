package com.erdavia.module.item

import com.erdavia.module.item.type.ItemCategory
import com.erdavia.module.language.LanguageModule
import org.bukkit.configuration.file.YamlConfiguration
import taboolib.common.platform.function.getDataFolder
import java.io.File
import java.util.Locale

data class ItemFileReference(
    val category: ItemCategory,
    val relativePath: String,
)

data class ItemBrowserEntry(
    val name: String,
    val relativePath: String,
    val directory: Boolean,
)

object ItemAdminService {

    private val fileNamePattern = Regex("[a-z0-9_-]{1,48}(?:\\.ya?ml)?")
    private val itemIdPattern = Regex("[a-z0-9_-]{1,48}")
    private val supportedLanguages = listOf("zh_CN", "en_US")

    fun entries(category: ItemCategory, directoryPath: String): List<ItemBrowserEntry> {
        val root = categoryRoot(category)
        val directory = resolveWithin(root, directoryPath)
        require(directory.isDirectory) { "Item browser directory does not exist: $directoryPath" }
        return directory.listFiles().orEmpty()
            .filter { it.isDirectory || it.extension.equals("yml", true) || it.extension.equals("yaml", true) }
            .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
            .map { file ->
                ItemBrowserEntry(
                    name = file.name,
                    relativePath = relativePath(root, file),
                    directory = file.isDirectory,
                )
            }
    }

    fun parentPath(path: String): String? {
        if (path.isBlank()) return null
        return path.substringBeforeLast('/', "")
    }

    fun createFile(category: ItemCategory, directoryPath: String, requestedName: String): ItemFileReference {
        val normalized = requestedName.trim().lowercase(Locale.ROOT)
        require(fileNamePattern.matches(normalized)) { "Invalid item filename." }
        val fileName = if (normalized.endsWith(".yml") || normalized.endsWith(".yaml")) normalized else "$normalized.yml"
        val directory = resolveWithin(categoryRoot(category), directoryPath)
        require(directory.isDirectory) { "Target item directory does not exist." }
        val file = resolveWithin(directory, fileName)
        require(!file.exists()) { "Item file already exists." }
        val yaml = YamlConfiguration()
        yaml.createSection("items")
        yaml.save(file)
        return reference(category, file)
    }

    fun itemIds(reference: ItemFileReference): List<String> {
        val section = load(reference).getConfigurationSection("items") ?: return emptyList()
        return section.getKeys(false).sorted()
    }

    fun createItem(reference: ItemFileReference, requestedId: String) {
        val id = normalizeItemId(requestedId)
        require(!containsRawItemId(id)) { "Item ID already exists." }
        val yaml = load(reference)
        val itemPath = "items.$id"
        require(!yaml.contains(itemPath)) { "Item ID already exists in this file." }
        val settings = ItemModule.settings.adminBrowser
        val languageBase = languageBase(id)
        yaml.set("$itemPath.name", "@lang:$languageBase.name")
        yaml.set("$itemPath.description", listOf("@lang:$languageBase.description.0"))
        yaml.set("$itemPath.material", settings.defaultMaterial)
        yaml.set("$itemPath.rarity", settings.defaultRarity)
        yaml.set("$itemPath.custom-model-data", 0)
        yaml.set("$itemPath.requirements.level", 0)
        yaml.set("$itemPath.requirements.classes", emptyList<String>())
        yaml.createSection("$itemPath.requirements.skills")
        when (reference.category) {
            ItemCategory.EQUIPMENT -> {
                yaml.set("$itemPath.generate-uuid", true)
                yaml.set("$itemPath.equipment.type", settings.defaultEquipmentType.id)
                yaml.set("$itemPath.equipment.category", settings.defaultEquipmentType.category.id)
                if (settings.defaultEquipmentType.category == com.erdavia.module.item.type.EquipmentCategory.WEAPON) {
                    yaml.set("$itemPath.attack-speed", "NORMAL")
                }
                yaml.set("$itemPath.requires-identification", false)
                yaml.set("$itemPath.base-stats.${settings.defaultBaseStat}", 0)
                yaml.set("$itemPath.stats.${settings.defaultStat}.fixed", true)
                yaml.set("$itemPath.stats.${settings.defaultStat}.value", 0)
            }
            ItemCategory.MATERIAL -> {
                yaml.set("$itemPath.generate-uuid", false)
                yaml.set("$itemPath.display-template", settings.defaultMaterialTemplate)
                yaml.set("$itemPath.properties.${settings.defaultStat}.fixed", true)
                yaml.set("$itemPath.properties.${settings.defaultStat}.value", 0)
            }
        }
        val languages = loadLanguages()
        supportedLanguages.forEach { languageId ->
            val messages = LanguageModule.definition(languageId).messages
            languages.getValue(languageId).set(
                "$languageBase.name",
                messages.getValue("item.admin.defaults.new-name").replace("{id}", id),
            )
            languages.getValue(languageId).set(
                "$languageBase.description.0",
                messages.getValue("item.admin.defaults.new-description").replace("{id}", id),
            )
        }
        saveLanguages(languages)
        val targetFile = file(reference)
        yaml.save(targetFile)
        LanguageModule.reload()
        ItemModule.refreshDefinition(reference.category, targetFile, id)
        ItemModule.refreshViews()
    }

    fun file(reference: ItemFileReference): File {
        val root = categoryRoot(reference.category)
        return resolveWithin(root, reference.relativePath).also {
            require(it.isFile && (it.extension.equals("yml", true) || it.extension.equals("yaml", true))) {
                "Invalid item file '${reference.relativePath}'."
            }
        }
    }

    private fun reference(category: ItemCategory, file: File): ItemFileReference {
        val root = categoryRoot(category)
        return ItemFileReference(category, relativePath(root, file))
    }

    private fun load(reference: ItemFileReference): YamlConfiguration = YamlConfiguration.loadConfiguration(file(reference))

    private fun categoryRoot(category: ItemCategory): File {
        return File(ItemModule.itemsDirectory(), category.directoryName).canonicalFile.apply {
            require(isDirectory || mkdirs()) { "Unable to create the item category directory." }
        }
    }

    private fun resolveWithin(root: File, relativePath: String): File {
        val canonicalRoot = root.canonicalFile
        val target = if (relativePath.isBlank()) canonicalRoot else File(canonicalRoot, relativePath).canonicalFile
        require(target.toPath().startsWith(canonicalRoot.toPath())) { "Path escapes the item category directory." }
        return target
    }

    private fun relativePath(root: File, target: File): String {
        val canonicalRoot = root.canonicalFile
        val canonicalTarget = target.canonicalFile
        require(canonicalTarget.toPath().startsWith(canonicalRoot.toPath())) {
            "Path escapes the item category directory."
        }
        return canonicalTarget.relativeTo(canonicalRoot).invariantSeparatorsPath
    }

    private fun normalizeItemId(value: String): String {
        return value.trim().lowercase(Locale.ROOT).also {
            require(itemIdPattern.matches(it)) { "Invalid item ID." }
        }
    }

    private fun containsRawItemId(id: String): Boolean {
        return ItemCategory.entries.any { category ->
            categoryRoot(category).walkTopDown()
                .filter(File::isFile)
                .filter { it.extension.equals("yml", true) || it.extension.equals("yaml", true) }
                .any { file -> YamlConfiguration.loadConfiguration(file).contains("items.$id") }
        }
    }

    private fun languageBase(itemId: String): String = "item.custom.$itemId"

    private fun languageFile(languageId: String): File {
        require(languageId in supportedLanguages)
        return File(getDataFolder(), "languages/$languageId.yml")
    }

    private fun loadLanguage(languageId: String): YamlConfiguration =
        YamlConfiguration.loadConfiguration(languageFile(languageId))

    private fun loadLanguages(): Map<String, YamlConfiguration> = supportedLanguages.associateWith(::loadLanguage)

    private fun saveLanguages(languages: Map<String, YamlConfiguration>) {
        supportedLanguages.forEach { language -> languages.getValue(language).save(languageFile(language)) }
    }

}
