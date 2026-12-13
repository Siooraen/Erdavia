package com.erdavia.module.item

import com.erdavia.module.item.type.EquipmentCategory
import com.erdavia.module.item.type.EquipmentKind
import com.erdavia.module.item.type.ItemCategory
import com.erdavia.module.language.LanguageModule
import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import taboolib.common.platform.function.getDataFolder
import java.io.File
import java.util.Locale

/**
 * Schema-aware administrative editor for one concrete item definition.
 * UI code never mutates YAML directly; every edit passes through this service,
 * which keeps item and language files consistent and rolls disk state back if
 * the edited definition cannot be parsed.
 */
object ItemAdminEditorService {

    fun languages(): List<String> = LanguageModule.languageIds()

    fun snapshot(
        reference: ItemFileReference,
        itemId: String,
        languageId: String,
    ): ItemAdminItemSnapshot {
        require(languageId in languages()) { "Unsupported language '$languageId'." }
        val id = normalizeItemId(itemId)
        val yaml = YamlConfiguration.loadConfiguration(ItemAdminService.file(reference))
        val itemPath = itemPath(id)
        require(yaml.getConfigurationSection(itemPath) != null) { "Item '$id' is missing from the file." }
        val language = LanguageFiles.load(languageId)
        val category = reference.category
        val descriptionPath = "$itemPath.description"
        val rawDescription = descriptionLines(yaml, itemPath)
        val requiresIdentification = category == ItemCategory.EQUIPMENT &&
            yaml.getBoolean("$itemPath.requires-identification")
        val ranges = rangeSnapshots(yaml, itemPath, category)
        val baseStats = if (category == ItemCategory.EQUIPMENT) baseStatSnapshots(yaml, itemPath) else emptyList()
        return ItemAdminItemSnapshot(
            id = id,
            category = category,
            language = languageId,
            name = resolve(yaml.getString("$itemPath.name") ?: "", language),
            description = rawDescription.map { resolve(it, language) },
            descriptionConfigured = yaml.contains(descriptionPath),
            descriptionEnabled = descriptionEnabled(yaml, itemPath),
            material = yaml.getString("$itemPath.material") ?: "",
            rarity = yaml.getString("$itemPath.rarity") ?: "",
            customModelData = positiveInt(yaml, "$itemPath.custom-model-data"),
            generateUuid = yaml.get("$itemPath.generate-uuid")?.let {
                yaml.getBoolean("$itemPath.generate-uuid")
            } ?: category.defaultGenerateUuid,
            materialDisplayTemplate = if (category == ItemCategory.MATERIAL) {
                yaml.getString("$itemPath.display-template")?.lowercase(Locale.ROOT)
            } else {
                null
            },
            equipmentCategory = if (category == ItemCategory.EQUIPMENT) {
                val value = yaml.getString("$itemPath.equipment.category")
                EquipmentCategory.entries.firstOrNull { it.id.equals(value, true) }
                    ?: yaml.getString("$itemPath.equipment.type")
                        ?.let { kind -> EquipmentKind.entries.firstOrNull { it.id.equals(kind, true) }?.category }
            } else {
                null
            },
            equipmentType = if (category == ItemCategory.EQUIPMENT) {
                val value = yaml.getString("$itemPath.equipment.type")
                EquipmentKind.entries.firstOrNull { it.id.equals(value, true) }
            } else {
                null
            },
            attackSpeed = if (category == ItemCategory.EQUIPMENT) {
                val kind = EquipmentKind.entries.firstOrNull {
                    it.id.equals(yaml.getString("$itemPath.equipment.type"), true)
                }
                if (kind?.category == EquipmentCategory.WEAPON) {
                    yaml.getString("$itemPath.attack-speed")
                        ?: yaml.getString("$itemPath.equipment.attack-speed")
                        ?: "NORMAL"
                } else {
                    null
                }
            } else {
                null
            },
            requiresIdentification = requiresIdentification,
            identified = if (requiresIdentification) {
                displaySnapshot(yaml, id, language, ItemAdminDisplayTarget.IDENTIFIED)
            } else {
                null
            },
            unidentified = if (requiresIdentification) {
                displaySnapshot(yaml, id, language, ItemAdminDisplayTarget.UNIDENTIFIED)
            } else {
                null
            },
            baseStats = baseStats,
            requirements = requirementSnapshot(yaml, itemPath),
            ranges = ranges,
        )
    }

    fun updateName(
        reference: ItemFileReference,
        itemId: String,
        languageId: String,
        target: ItemAdminTextTarget,
        value: String,
    ) {
        require(value.isNotBlank()) { "Item name must not be blank." }
        mutate(reference, itemId) {
            requireEditableTextTarget(target)
            val base = localizedBase(itemId, target)
            ensureLocalizedTarget(target)
            languages.getValue(languageId).set("$base.name", value.take(160))
        }
    }

    fun updateDescription(
        reference: ItemFileReference,
        itemId: String,
        languageId: String,
        lines: List<String>,
    ) {
        mutate(reference, itemId) {
            val target = ItemAdminTextTarget.COMMON
            ensureLocalizedTarget(target)
            val base = localizedBase(itemId, target)
            val existing = languages.keys.associateWith { language ->
                descriptionLines(yaml, itemPath).map { resolve(it, languages.getValue(language)) }
            }.toMutableMap()
            existing[languageId] = lines.take(32).map { it.take(240) }
            val lineCount = existing.values.maxOfOrNull(List<String>::size) ?: 0
            languages.forEach { (language, config) ->
                config.set("$base.description", null)
                repeat(lineCount) { index ->
                    config.set("$base.description.$index", existing.getValue(language).getOrElse(index) { "" })
                }
            }
            yaml.set("$itemPath.description", (0 until lineCount).map { "@lang:$base.description.$it" })
        }
    }

    fun setDescriptionEnabled(reference: ItemFileReference, itemId: String, enabled: Boolean) {
        mutate(reference, itemId) {
            val currentLines = descriptionLines(yaml, itemPath)
            if (enabled) {
                if (currentLines.isEmpty()) yaml.set("$itemPath.description", true)
                else yaml.set("$itemPath.description", mapOf("enabled" to true, "lines" to currentLines))
            } else {
                yaml.set("$itemPath.description", mapOf("enabled" to false, "lines" to currentLines))
            }
        }
    }

    fun updateDisplayPage(
        reference: ItemFileReference,
        itemId: String,
        target: ItemAdminDisplayTarget,
        languageId: String,
        pageIndex: Int,
        lines: List<String>,
    ) {
        mutate(reference, itemId) {
            requireEditableTextTarget(target.toTextTarget())
            ensureLocalizedTarget(target.toTextTarget())
            require(pageIndex >= 0) { "Page index must be non-negative." }
            val currentPages = displayPages(yaml, itemPath, target)
            require(pageIndex < currentPages.size) { "Page $pageIndex does not exist." }
            val allPages = languages.keys.associateWith { language ->
                localizedDisplayPages(language, itemId, target, currentPages)
                    .toMutableList()
            }.toMutableMap()
            val normalized = lines.take(32).map { it.take(240) }
            allPages[languageId]!![pageIndex] = normalized
            writeLocalizedPages(yaml, itemPath, itemId, target, allPages, languages)
        }
    }

    fun addDisplayPage(reference: ItemFileReference, itemId: String, target: ItemAdminDisplayTarget) {
        mutate(reference, itemId) {
            requireEditableTextTarget(target.toTextTarget())
            ensureLocalizedTarget(target.toTextTarget())
            val pages = displayPages(yaml, itemPath, target)
            val languagePages = languages.keys.associateWith { language ->
                localizedDisplayPages(language, itemId, target, pages).toMutableList()
            }
            languagePages.values.forEach { it.add(emptyList()) }
            writeLocalizedPages(yaml, itemPath, itemId, target, languagePages, languages)
        }
    }

    fun deleteDisplayPage(reference: ItemFileReference, itemId: String, target: ItemAdminDisplayTarget, pageIndex: Int) {
        mutate(reference, itemId) {
            requireEditableTextTarget(target.toTextTarget())
            ensureLocalizedTarget(target.toTextTarget())
            val pages = displayPages(yaml, itemPath, target)
            require(pages.size > 1) { "At least one display page must remain." }
            require(pageIndex in pages.indices) { "Page $pageIndex does not exist." }
            val languagePages = languages.keys.associateWith { language ->
                localizedDisplayPages(language, itemId, target, pages).filterIndexed { index, _ -> index != pageIndex }
            }
            writeLocalizedPages(yaml, itemPath, itemId, target, languagePages, languages)
        }
    }

    fun setMaterial(reference: ItemFileReference, itemId: String, material: String) {
        val normalized = material.uppercase(Locale.ROOT)
        require(Material.matchMaterial(normalized)?.isItem == true) { "Unknown item material '$normalized'." }
        mutate(reference, itemId) { yaml.set("$itemPath.material", normalized) }
    }

    fun setRarity(reference: ItemFileReference, itemId: String, rarity: String) {
        val normalized = rarity.uppercase(Locale.ROOT)
        require(ItemModule.rarity(normalized) != null) { "Unknown rarity '$normalized'." }
        mutate(reference, itemId) { yaml.set("$itemPath.rarity", normalized) }
    }

    fun setCustomModelData(reference: ItemFileReference, itemId: String, value: Int?) {
        require(value == null || value >= 0) { "CustomModelData must be zero or positive." }
        mutate(reference, itemId) { yaml.set("$itemPath.custom-model-data", value ?: 0) }
    }

    fun setGenerateUuid(reference: ItemFileReference, itemId: String, value: Boolean) {
        mutate(reference, itemId) { yaml.set("$itemPath.generate-uuid", value) }
    }

    fun setEquipmentType(reference: ItemFileReference, itemId: String, kind: EquipmentKind) {
        require(reference.category == ItemCategory.EQUIPMENT) { "Only equipment has an equipment type." }
        mutate(reference, itemId) {
            yaml.set("$itemPath.equipment.type", kind.id)
            yaml.set("$itemPath.equipment.category", kind.category.id)
        }
    }

    fun setAttackSpeed(reference: ItemFileReference, itemId: String, attackSpeed: String) {
        require(reference.category == ItemCategory.EQUIPMENT) { "Only equipment has attack speed." }
        val normalized = attackSpeed.uppercase(Locale.ROOT)
        require(normalized in ItemModule.settings.attackSpeeds) { "Unknown attack speed '$normalized'." }
        mutate(reference, itemId) {
            val kind = EquipmentKind.entries.firstOrNull {
                it.id.equals(yaml.getString("$itemPath.equipment.type"), true)
            }
            require(kind?.category == EquipmentCategory.WEAPON) { "Only weapon equipment has attack speed." }
            yaml.set("$itemPath.attack-speed", normalized)
            yaml.set("$itemPath.equipment.attack-speed", null)
        }
    }

    fun setMaterialDisplayTemplate(reference: ItemFileReference, itemId: String, template: String) {
        require(reference.category == ItemCategory.MATERIAL) { "Only materials have material display templates." }
        val normalized = template.lowercase(Locale.ROOT)
        require(normalized in ItemModule.settings.display.materialTemplates) {
            "Unknown material display template '$normalized'."
        }
        mutate(reference, itemId) { yaml.set("$itemPath.display-template", normalized) }
    }

    fun setRequiresIdentification(reference: ItemFileReference, itemId: String, value: Boolean) {
        require(reference.category == ItemCategory.EQUIPMENT) { "Only equipment supports identification." }
        mutate(reference, itemId) {
            yaml.set("$itemPath.requires-identification", value)
            if (value) {
                initializeTemplate(ItemAdminDisplayTarget.IDENTIFIED)
                initializeTemplate(ItemAdminDisplayTarget.UNIDENTIFIED)
            } else {
                yaml.set("$itemPath.identification", null)
            }
        }
    }

    fun setDisplayOverride(
        reference: ItemFileReference,
        itemId: String,
        target: ItemAdminDisplayTarget,
        override: Boolean,
    ) {
        require(reference.category == ItemCategory.EQUIPMENT) { "Only equipment supports display modes." }
        mutate(reference, itemId) {
            require(yaml.getBoolean("$itemPath.requires-identification")) {
                "Identification must be enabled before editing its display."
            }
            val path = displayPath(itemPath, target)
            yaml.set("$path.override", override)
            if (override) {
                yaml.set("$path.template", null)
                seedOverrideText(target)
                if (target == ItemAdminDisplayTarget.UNIDENTIFIED) {
                    yaml.set("$path.material", "SOURCE")
                    yaml.set("$path.custom-model-data", 0)
                }
            } else {
                yaml.set("$path.name", null)
                yaml.set("$path.pages", null)
                yaml.set("$path.lore", null)
                yaml.set("$path.material", null)
                yaml.set("$path.custom-model-data", null)
                yaml.set("$path.template", defaultTemplate(target))
            }
        }
    }

    fun setDisplayTemplate(
        reference: ItemFileReference,
        itemId: String,
        target: ItemAdminDisplayTarget,
        template: String,
    ) {
        val normalized = template.lowercase(Locale.ROOT)
        val available = when (target) {
            ItemAdminDisplayTarget.IDENTIFIED -> ItemModule.settings.display.identifiedTemplates
            ItemAdminDisplayTarget.UNIDENTIFIED -> ItemModule.settings.display.unidentifiedTemplates
        }
        require(normalized in available) { "Unknown ${target.name.lowercase()} template '$normalized'." }
        mutate(reference, itemId) {
            val path = displayPath(itemPath, target)
            require(!yaml.getBoolean("$path.override")) { "Override mode does not use a template." }
            yaml.set("$path.template", normalized)
        }
    }

    fun setUnidentifiedMaterial(reference: ItemFileReference, itemId: String, material: String) {
        val normalized = material.uppercase(Locale.ROOT)
        require(normalized == "SOURCE" || Material.matchMaterial(normalized)?.isItem == true) {
            "Unknown unidentified material '$normalized'."
        }
        mutate(reference, itemId) {
            val path = displayPath(itemPath, ItemAdminDisplayTarget.UNIDENTIFIED)
            require(yaml.getBoolean("$path.override")) { "Unidentified display must use override mode." }
            yaml.set("$path.material", normalized)
        }
    }

    fun setUnidentifiedCustomModelData(reference: ItemFileReference, itemId: String, value: Int?) {
        require(value == null || value >= 0) { "CustomModelData must be zero or positive." }
        mutate(reference, itemId) {
            val path = displayPath(itemPath, ItemAdminDisplayTarget.UNIDENTIFIED)
            require(yaml.getBoolean("$path.override")) { "Unidentified display must use override mode." }
            yaml.set("$path.custom-model-data", value ?: 0)
        }
    }

    fun addBaseStat(reference: ItemFileReference, itemId: String, statId: String) {
        require(reference.category == ItemCategory.EQUIPMENT) { "Only equipment has base stats." }
        val normalized = statId.lowercase(Locale.ROOT)
        require(ItemModule.baseStat(normalized) != null) { "Unknown equipment base stat '$normalized'." }
        mutate(reference, itemId) {
            val path = "$itemPath.base-stats.$normalized"
            require(!yaml.contains(path)) { "Base stat '$normalized' already exists." }
            yaml.set(path, 0.0)
        }
    }

    fun setBaseStatValue(reference: ItemFileReference, itemId: String, statId: String, value: Double) {
        require(reference.category == ItemCategory.EQUIPMENT) { "Only equipment has base stats." }
        require(value.isFinite()) { "Base stat value must be finite." }
        val normalized = statId.lowercase(Locale.ROOT)
        mutate(reference, itemId) {
            val path = "$itemPath.base-stats.$normalized"
            require(yaml.contains(path)) { "Base stat '$normalized' does not exist." }
            yaml.set(path, value)
        }
    }

    fun deleteBaseStat(reference: ItemFileReference, itemId: String, statId: String) {
        require(reference.category == ItemCategory.EQUIPMENT) { "Only equipment has base stats." }
        mutate(reference, itemId) {
            val sectionPath = "$itemPath.base-stats"
            yaml.set("$sectionPath.${statId.lowercase(Locale.ROOT)}", null)
            if (yaml.getConfigurationSection(sectionPath) == null) yaml.createSection(sectionPath)
        }
    }

    fun setRequirementLevel(reference: ItemFileReference, itemId: String, level: Int) {
        require(level >= 0) { "Requirement level must be non-negative." }
        mutate(reference, itemId) { yaml.set("$itemPath.requirements.level", level) }
    }

    fun toggleRequirementClass(reference: ItemFileReference, itemId: String, classId: String) {
        val normalized = classId.uppercase(Locale.ROOT)
        require(normalized in ItemModule.settings.requirements.classes) {
            "Unknown class requirement '$normalized'."
        }
        mutate(reference, itemId) {
            val path = "$itemPath.requirements.classes"
            val values = yaml.getStringList(path).map { it.uppercase(Locale.ROOT) }.toMutableSet()
            if (!values.add(normalized)) values.remove(normalized)
            yaml.set(path, values.sorted())
        }
    }

    fun setRequirementSkill(reference: ItemFileReference, itemId: String, skillId: String, value: Int) {
        val normalized = skillId.uppercase(Locale.ROOT)
        require(normalized in ItemModule.settings.requirements.skills) { "Unknown skill requirement '$normalized'." }
        require(value >= 0) { "Skill requirement must be non-negative." }
        mutate(reference, itemId) {
            yaml.set(
                "$itemPath.requirements.skills.$normalized",
                value.takeIf { it > 0 },
            )
            if (yaml.getConfigurationSection("$itemPath.requirements.skills") == null) {
                yaml.createSection("$itemPath.requirements.skills")
            }
        }
    }

    fun addRange(
        reference: ItemFileReference,
        itemId: String,
        target: ItemAdminRangeTarget,
        statId: String,
    ) {
        val normalized = statId.lowercase(Locale.ROOT)
        require(ItemModule.stat(normalized) != null) { "Unknown stat '$normalized'." }
        requireRangeTarget(reference.category, target)
        mutate(reference, itemId) {
            val path = "$itemPath.${target.node}.$normalized"
            require(!yaml.contains(path)) { "'$normalized' already exists." }
            yaml.set("$path.fixed", true)
            yaml.set("$path.value", 0.0)
        }
    }

    fun setRangeFixed(
        reference: ItemFileReference,
        itemId: String,
        target: ItemAdminRangeTarget,
        statId: String,
        fixed: Boolean,
    ) {
        requireRangeTarget(reference.category, target)
        mutate(reference, itemId) {
            val path = rangePath(itemPath, target, statId)
            require(yaml.getConfigurationSection(path) != null) { "Range '$statId' does not exist." }
            val currentFixed = yaml.getBoolean("$path.fixed")
            if (currentFixed == fixed) return@mutate
            if (fixed) {
                val value = yaml.getDouble("$path.min")
                yaml.set("$path.fixed", true)
                yaml.set("$path.value", value)
                yaml.set("$path.min", null)
                yaml.set("$path.max", null)
            } else {
                val value = yaml.getDouble("$path.value")
                yaml.set("$path.fixed", false)
                yaml.set("$path.min", value)
                yaml.set("$path.max", value)
                yaml.set("$path.value", null)
            }
        }
    }

    fun setFixedValue(
        reference: ItemFileReference,
        itemId: String,
        target: ItemAdminRangeTarget,
        statId: String,
        value: Double,
    ) {
        requireRangeTarget(reference.category, target)
        require(value.isFinite()) { "Value must be finite." }
        mutate(reference, itemId) {
            val path = rangePath(itemPath, target, statId)
            require(yaml.getBoolean("$path.fixed")) { "Range '$statId' is not fixed." }
            yaml.set("$path.value", value)
        }
    }

    fun setRangeBounds(
        reference: ItemFileReference,
        itemId: String,
        target: ItemAdminRangeTarget,
        statId: String,
        minimum: Double,
        maximum: Double,
    ) {
        requireRangeTarget(reference.category, target)
        require(minimum.isFinite() && maximum.isFinite()) { "Range values must be finite." }
        require(minimum <= maximum) { "Minimum must not exceed maximum." }
        mutate(reference, itemId) {
            val path = rangePath(itemPath, target, statId)
            require(!yaml.getBoolean("$path.fixed")) { "Range '$statId' is fixed." }
            yaml.set("$path.min", minimum)
            yaml.set("$path.max", maximum)
        }
    }

    fun deleteRange(
        reference: ItemFileReference,
        itemId: String,
        target: ItemAdminRangeTarget,
        statId: String,
    ) {
        requireRangeTarget(reference.category, target)
        mutate(reference, itemId) {
            val sectionPath = "$itemPath.${target.node}"
            yaml.set("$sectionPath.${statId.lowercase(Locale.ROOT)}", null)
            if (yaml.getConfigurationSection(sectionPath) == null) yaml.createSection(sectionPath)
        }
    }

    private fun mutate(
        reference: ItemFileReference,
        itemId: String,
        edit: Mutation.() -> Unit,
    ) {
        val id = normalizeItemId(itemId)
        val file = ItemAdminService.file(reference)
        val originalItem = file.readText(Charsets.UTF_8)
        val yaml = YamlConfiguration.loadConfiguration(file)
        val itemPath = itemPath(id)
        require(yaml.getConfigurationSection(itemPath) != null) { "Item '$id' is missing from the file." }
        val languageFiles = LanguageFiles.loadAll()
        val originalLanguageText = languageFiles.keys.associateWith { LanguageFiles.file(it).readText(Charsets.UTF_8) }
        val beforeItem = yaml.saveToString()
        val beforeLanguages = languageFiles.mapValues { it.value.saveToString() }
        val mutation = Mutation(reference.category, id, itemPath, yaml, languageFiles)
        mutation.edit()
        mutation.cleanupUnusedLocalizedNodes()
        val itemDirty = beforeItem != yaml.saveToString()
        val dirtyLanguages = languageFiles.filter { (language, config) ->
            beforeLanguages.getValue(language) != config.saveToString()
        }
        if (!itemDirty && dirtyLanguages.isEmpty()) return
        try {
            if (itemDirty) yaml.save(file)
            dirtyLanguages.forEach { (language, config) -> config.save(LanguageFiles.file(language)) }
            if (dirtyLanguages.isNotEmpty()) LanguageModule.reload()
            if (itemDirty) ItemModule.refreshDefinition(reference.category, file, id)
            ItemModule.refreshViews()
        } catch (error: Throwable) {
            file.writeText(originalItem, Charsets.UTF_8)
            originalLanguageText.forEach { (language, text) ->
                LanguageFiles.file(language).writeText(text, Charsets.UTF_8)
            }
            runCatching { LanguageModule.reload() }
            runCatching { ItemModule.refreshDefinitions() }
            throw error
        }
    }

    private class Mutation(
        val category: ItemCategory,
        val itemId: String,
        val itemPath: String,
        val yaml: YamlConfiguration,
        val languages: Map<String, YamlConfiguration>,
    ) {

        fun requireEditableTextTarget(target: ItemAdminTextTarget) {
            if (target == ItemAdminTextTarget.COMMON) return
            require(category == ItemCategory.EQUIPMENT) { "Materials have no identification displays." }
            require(yaml.getBoolean("$itemPath.requires-identification")) { "Identification is disabled." }
            val displayTarget = target.toDisplayTarget()
            require(yaml.getBoolean("${displayPath(itemPath, displayTarget)}.override")) {
                "Template mode does not own per-item language text."
            }
        }

        fun ensureLocalizedTarget(target: ItemAdminTextTarget) {
            if (target == ItemAdminTextTarget.COMMON) {
                val base = localizedBase(itemId, target)
                val rawName = yaml.getString("$itemPath.name") ?: ""
                val rawDescription = descriptionLines(yaml, itemPath)
                languages.forEach { (_, language) ->
                    if (!language.contains("$base.name")) language.set("$base.name", resolve(rawName, language))
                    if (!language.contains("$base.description")) {
                        rawDescription.forEachIndexed { index, line ->
                            language.set("$base.description.$index", resolve(line, language))
                        }
                    }
                }
                yaml.set("$itemPath.name", "@lang:$base.name")
                yaml.set("$itemPath.description", rawDescription.indices.map { "@lang:$base.description.$it" })
                return
            }
            val displayTarget = target.toDisplayTarget()
            val path = displayPath(itemPath, displayTarget)
            val base = localizedBase(itemId, target)
            val rawName = yaml.getString("$path.name") ?: ""
            val rawPages = displayPages(yaml, itemPath, displayTarget)
            languages.forEach { (_, language) ->
                if (!language.contains("$base.name")) language.set("$base.name", resolve(rawName, language))
                if (!language.contains("$base.pages")) {
                    rawPages.forEachIndexed { page, lines ->
                        lines.forEachIndexed { line, value ->
                            language.set("$base.pages.$page.$line", resolve(value, language))
                        }
                    }
                }
            }
            yaml.set("$path.name", "@lang:$base.name")
            yaml.set("$path.pages", rawPages.mapIndexed { page, lines ->
                mapOf("lore" to lines.indices.map { line -> "@lang:$base.pages.$page.$line" })
            })
        }

        fun initializeTemplate(target: ItemAdminDisplayTarget) {
            val path = displayPath(itemPath, target)
            if (yaml.getConfigurationSection(path) != null) return
            yaml.set("$path.override", false)
            yaml.set("$path.template", defaultTemplate(target))
        }

        fun seedOverrideText(target: ItemAdminDisplayTarget) {
            val textTarget = target.toTextTarget()
            val base = localizedBase(itemId, textTarget)
            val commonName = yaml.getString("$itemPath.name") ?: ""
            val commonLore = descriptionLines(yaml, itemPath)
            languages.forEach { (_, language) ->
                language.set("$base.name", resolve(commonName, language))
                language.set("$base.pages", null)
                commonLore.forEachIndexed { index, line -> language.set("$base.pages.0.$index", resolve(line, language)) }
            }
            val path = displayPath(itemPath, target)
            yaml.set("$path.name", "@lang:$base.name")
            yaml.set("$path.pages", listOf(mapOf("lore" to commonLore.indices.map { "@lang:$base.pages.0.$it" })))
        }

        fun cleanupUnusedLocalizedNodes() {
            if (category != ItemCategory.EQUIPMENT || !yaml.getBoolean("$itemPath.requires-identification")) {
                removeLocalizedTarget(ItemAdminTextTarget.IDENTIFIED)
                removeLocalizedTarget(ItemAdminTextTarget.UNIDENTIFIED)
                return
            }
            ItemAdminDisplayTarget.entries.forEach { target ->
                if (!yaml.getBoolean("${displayPath(itemPath, target)}.override")) {
                    removeLocalizedTarget(target.toTextTarget())
                }
            }
        }

        private fun removeLocalizedTarget(target: ItemAdminTextTarget) {
            val base = localizedBase(itemId, target)
            languages.values.forEach { it.set(base, null) }
        }

        fun defaultTemplate(target: ItemAdminDisplayTarget): String {
            return when (target) {
                ItemAdminDisplayTarget.IDENTIFIED -> ItemModule.settings.adminBrowser.defaultIdentifiedTemplate
                ItemAdminDisplayTarget.UNIDENTIFIED -> ItemModule.settings.adminBrowser.defaultUnidentifiedTemplate
            }
        }
    }

    private fun displaySnapshot(
        yaml: YamlConfiguration,
        itemId: String,
        language: YamlConfiguration,
        target: ItemAdminDisplayTarget,
    ): ItemAdminDisplaySnapshot {
        val path = displayPath(itemPath(itemId), target)
        val override = yaml.getBoolean("$path.override")
        return ItemAdminDisplaySnapshot(
            override = override,
            template = if (override) null else yaml.getString("$path.template"),
            name = if (override) resolve(yaml.getString("$path.name") ?: "", language) else null,
            pages = if (override) displayPages(yaml, itemPath(itemId), target).map { page ->
                page.map { resolve(it, language) }
            } else emptyList(),
            material = if (override && target == ItemAdminDisplayTarget.UNIDENTIFIED) {
                yaml.getString("$path.material")
            } else {
                null
            },
            customModelData = if (override && target == ItemAdminDisplayTarget.UNIDENTIFIED) {
                positiveInt(yaml, "$path.custom-model-data")
            } else {
                null
            },
        )
    }

    private fun rangeSnapshots(
        yaml: YamlConfiguration,
        itemPath: String,
        category: ItemCategory,
    ): List<ItemAdminRangeSnapshot> {
        val node = if (category == ItemCategory.EQUIPMENT) "stats" else "properties"
        return yaml.getConfigurationSection("$itemPath.$node")?.getKeys(false).orEmpty()
            .sorted()
            .map { rawId ->
                val path = "$itemPath.$node.$rawId"
                val fixed = yaml.getBoolean("$path.fixed")
                ItemAdminRangeSnapshot(
                    id = rawId.lowercase(Locale.ROOT),
                    fixed = fixed,
                    value = if (fixed) yaml.getDouble("$path.value") else null,
                    minimum = if (fixed) null else yaml.getDouble("$path.min"),
                    maximum = if (fixed) null else yaml.getDouble("$path.max"),
                )
            }
    }

    private fun baseStatSnapshots(
        yaml: YamlConfiguration,
        itemPath: String,
    ): List<ItemAdminBaseStatSnapshot> {
        return yaml.getConfigurationSection("$itemPath.base-stats")?.getKeys(false).orEmpty()
            .sorted()
            .map { rawId ->
                ItemAdminBaseStatSnapshot(
                    id = rawId.lowercase(Locale.ROOT),
                    value = yaml.getDouble("$itemPath.base-stats.$rawId"),
                )
            }
    }

    private fun requirementSnapshot(
        yaml: YamlConfiguration,
        itemPath: String,
    ): ItemAdminRequirementSnapshot {
        val skillPath = "$itemPath.requirements.skills"
        val skills = yaml.getConfigurationSection(skillPath)?.getKeys(false).orEmpty().associate { id ->
            id.uppercase(Locale.ROOT) to yaml.getInt("$skillPath.$id").coerceAtLeast(0)
        }.filterValues { it > 0 }
        return ItemAdminRequirementSnapshot(
            level = yaml.getInt("$itemPath.requirements.level").coerceAtLeast(0),
            classes = yaml.getStringList("$itemPath.requirements.classes")
                .map { it.uppercase(Locale.ROOT) }
                .toSet(),
            skillPoints = skills,
        )
    }

    private fun requireRangeTarget(category: ItemCategory, target: ItemAdminRangeTarget) {
        require(
            category == ItemCategory.EQUIPMENT && target == ItemAdminRangeTarget.STATS ||
                category == ItemCategory.MATERIAL && target == ItemAdminRangeTarget.PROPERTIES,
        ) { "Range target '${target.node}' is invalid for ${category.id}." }
    }

    private fun rangePath(itemPath: String, target: ItemAdminRangeTarget, statId: String): String {
        return "$itemPath.${target.node}.${statId.lowercase(Locale.ROOT)}"
    }

    private fun itemPath(itemId: String): String = "items.$itemId"

    private fun descriptionLines(yaml: YamlConfiguration, itemPath: String): List<String> {
        return yaml.getStringList("$itemPath.description").ifEmpty {
            yaml.getStringList("$itemPath.description.lines")
        }
    }

    private fun descriptionEnabled(yaml: YamlConfiguration, itemPath: String): Boolean {
        val path = "$itemPath.description"
        if (!yaml.contains(path)) return ItemModule.settings.description.enabled
        val raw = yaml.get(path)
        return when (raw) {
            is Boolean -> raw
            else -> yaml.getBoolean("$path.enabled", true)
        }
    }

    private fun displayPages(
        yaml: YamlConfiguration,
        itemPath: String,
        target: ItemAdminDisplayTarget,
    ): List<List<String>> {
        val path = displayPath(itemPath, target)
        val configured = yaml.getMapList("$path.pages")
        return configured.map { page ->
            @Suppress("UNCHECKED_CAST")
            (page["lore"] as? List<*>)?.filterIsInstance<String>().orEmpty()
        }
    }

    private fun writeLocalizedPages(
        yaml: YamlConfiguration,
        itemPath: String,
        itemId: String,
        target: ItemAdminDisplayTarget,
        pagesByLanguage: Map<String, List<List<String>>>,
        languageFiles: Map<String, YamlConfiguration>,
    ) {
        val base = localizedBase(itemId, target.toTextTarget())
        val pageCount = pagesByLanguage.values.maxOfOrNull(List<List<String>>::size) ?: 1
        val normalized = pagesByLanguage.mapValues { (_, pages) ->
            (0 until pageCount).map { pageIndex ->
                val page = pages.getOrElse(pageIndex) { emptyList() }
                val lineCount = pagesByLanguage.values.maxOfOrNull { it.getOrNull(pageIndex)?.size ?: 0 } ?: page.size
                (0 until lineCount).map { line -> page.getOrElse(line) { "" } }
            }
        }
        languageFiles.forEach { (language, config) ->
            config.set(base, null)
            normalized.getValue(language).forEachIndexed { page, lines ->
                lines.forEachIndexed { line, value -> config.set("$base.pages.$page.$line", value) }
            }
        }
        yaml.set(
            "${displayPath(itemPath, target)}.pages",
            (0 until pageCount).map { page ->
                mapOf("lore" to (normalized.values.first().getOrElse(page) { emptyList() }).indices.map { line ->
                    "@lang:$base.pages.$page.$line"
                })
            },
        )
    }

    private fun localizedDisplayPages(
        language: String,
        itemId: String,
        target: ItemAdminDisplayTarget,
        fallback: List<List<String>>,
    ): List<List<String>> {
        val config = LanguageFiles.load(language)
        val base = localizedBase(itemId, target.toTextTarget())
        val section = config.getConfigurationSection("$base.pages")
        if (section == null) return fallback.map { page -> page.map { resolve(it, config) } }
        return fallback.indices.map { pageIndex ->
            val page = config.getConfigurationSection("$base.pages.$pageIndex")
            page?.getKeys(false)?.sortedBy { it.toIntOrNull() ?: Int.MAX_VALUE }
                ?.map { line -> page.getString(line).orEmpty() }
                ?: fallback[pageIndex].map { resolve(it, config) }
        }
    }

    private fun displayPath(itemPath: String, target: ItemAdminDisplayTarget): String {
        return "$itemPath.identification.${target.name.lowercase(Locale.ROOT)}"
    }

    private fun localizedBase(itemId: String, target: ItemAdminTextTarget): String {
        val common = "item.custom.$itemId"
        return when (target) {
            ItemAdminTextTarget.COMMON -> common
            ItemAdminTextTarget.IDENTIFIED -> "$common.identification.identified"
            ItemAdminTextTarget.UNIDENTIFIED -> "$common.identification.unidentified"
        }
    }

    private fun ItemAdminTextTarget.toDisplayTarget(): ItemAdminDisplayTarget {
        return when (this) {
            ItemAdminTextTarget.IDENTIFIED -> ItemAdminDisplayTarget.IDENTIFIED
            ItemAdminTextTarget.UNIDENTIFIED -> ItemAdminDisplayTarget.UNIDENTIFIED
            ItemAdminTextTarget.COMMON -> error("Common text has no identification display target.")
        }
    }

    private fun ItemAdminDisplayTarget.toTextTarget(): ItemAdminTextTarget {
        return when (this) {
            ItemAdminDisplayTarget.IDENTIFIED -> ItemAdminTextTarget.IDENTIFIED
            ItemAdminDisplayTarget.UNIDENTIFIED -> ItemAdminTextTarget.UNIDENTIFIED
        }
    }

    private fun defaultTemplate(target: ItemAdminDisplayTarget): String {
        return when (target) {
            ItemAdminDisplayTarget.IDENTIFIED -> ItemModule.settings.adminBrowser.defaultIdentifiedTemplate
            ItemAdminDisplayTarget.UNIDENTIFIED -> ItemModule.settings.adminBrowser.defaultUnidentifiedTemplate
        }
    }

    private fun normalizeItemId(value: String): String = value.trim().lowercase(Locale.ROOT)

    private fun positiveInt(yaml: YamlConfiguration, path: String): Int? {
        if (!yaml.contains(path)) return null
        return yaml.getInt(path).takeIf { it > 0 }
    }

    private fun resolve(value: String, language: YamlConfiguration): String {
        if (!value.startsWith("@lang:")) return value
        val key = value.removePrefix("@lang:")
        return language.getString(key) ?: error("Language '${language.name}' is missing '$key'.")
    }

    private object LanguageFiles {

        fun file(languageId: String): File = File(getDataFolder(), "languages/$languageId.yml").canonicalFile

        fun load(languageId: String): YamlConfiguration = YamlConfiguration.loadConfiguration(file(languageId))

        fun loadAll(): Map<String, YamlConfiguration> = languages().associateWith(::load)
    }
}
