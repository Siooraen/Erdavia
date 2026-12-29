package com.erdavia.module.item

import com.erdavia.module.item.type.EquipmentKind
import com.erdavia.module.item.type.ItemCategory
import com.erdavia.module.language.LanguageModule
import com.erdavia.util.CommandUtil.localized
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.inventory.ItemStack
import taboolib.common.platform.event.SubscribeEvent
import taboolib.module.ui.openMenu
import taboolib.module.ui.type.Chest
import taboolib.module.ui.type.PageableChest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Chest UI projection of every field supported by concrete item YAML files. */
object ItemAdminEditorMenus {

    private val selectedLanguages = ConcurrentHashMap<UUID, String>()
    private val editableMaterials: List<String> by lazy {
        Material.values().asSequence()
            .filter { it.isItem && !it.isAir }
            .map(Material::name)
            .sorted()
            .toList()
    }

    fun open(player: Player, reference: ItemFileReference, itemId: String) {
        val language = editorLanguage(player)
        val snapshot = loadSnapshot(player, reference, itemId, language) ?: return
        player.openMenu<Chest>(
            text(
                player,
                "item.admin.ui.editor-title",
                "item" to snapshot.id,
                "language" to LanguageModule.definition(language).displayName,
            ),
        ) {
            rows(6)
            handLocked(true)
            onClick { it.isCancelled = true }

            set(4, preview(player, snapshot.id))
            set(9, icon(
                Material.KNOWLEDGE_BOOK,
                text(player, "item.admin.ui.language", "language" to LanguageModule.definition(language).displayName),
                listOf(text(player, "item.admin.ui.language-switch")),
            )) {
                selectedLanguages[player.uniqueId] = nextLanguage(language)
                open(player, reference, itemId)
            }
            set(10, textButton(player, Material.NAME_TAG, "item.admin.ui.common-name", snapshot.name)) {
                requestName(player, reference, itemId, ItemAdminTextTarget.COMMON, language) {
                    open(it, reference, itemId)
                }
            }
            set(11, textButton(
                player,
                Material.WRITABLE_BOOK,
                "item.admin.ui.common-description",
                snapshot.description.joinToString(" | "),
            )) {
                requestDescription(player, reference, itemId, language) {
                    open(it, reference, itemId)
                }
            }
            set(12, valueButton(
                Material.matchMaterial(snapshot.material) ?: Material.BARRIER,
                player,
                "item.admin.ui.material-field",
                snapshot.material,
            )) {
                openMaterialSelection(player, snapshot.material, false, { open(it, reference, itemId) }) { material ->
                    applyChange(player, { open(it, reference, itemId) }) {
                        ItemAdminEditorService.setMaterial(reference, itemId, material)
                    }
                }
            }
            set(13, valueButton(Material.NETHER_STAR, player, "item.admin.ui.rarity-field", snapshot.rarity)) {
                openStringSelection(
                    player = player,
                    title = text(player, "item.admin.ui.select-rarity"),
                    values = ItemModule.settings.rarities.keys.sorted(),
                    current = snapshot.rarity,
                    material = { Material.NETHER_STAR },
                    back = { open(it, reference, itemId) },
                ) { rarity ->
                    applyChange(player, { open(it, reference, itemId) }) {
                        ItemAdminEditorService.setRarity(reference, itemId, rarity)
                    }
                }
            }
            set(14, valueButton(
                Material.ITEM_FRAME,
                player,
                "item.admin.ui.custom-model-data",
                snapshot.customModelData?.toString() ?: text(player, "item.admin.ui.none"),
            )) {
                requestInt(
                    player,
                    text(player, "item.admin.prompts.custom-model-data"),
                    { open(it, reference, itemId) },
                ) { current, value ->
                    ItemAdminEditorService.setCustomModelData(reference, itemId, value.takeIf { it > 0 })
                    updated(current)
                    open(current, reference, itemId)
                }
            }
            set(15, booleanButton(player, "item.admin.ui.generate-uuid", snapshot.generateUuid)) {
                applyChange(player, { open(it, reference, itemId) }) {
                    ItemAdminEditorService.setGenerateUuid(reference, itemId, !snapshot.generateUuid)
                }
            }
            set(16, booleanButton(player, "item.admin.ui.description-enabled", snapshot.descriptionEnabled)) {
                applyChange(player, { open(it, reference, itemId) }) {
                    ItemAdminEditorService.setDescriptionEnabled(reference, itemId, !snapshot.descriptionEnabled)
                }
            }

            when (snapshot.category) {
                ItemCategory.EQUIPMENT -> equipmentButtons(player, reference, snapshot)
                ItemCategory.MATERIAL -> materialButtons(player, reference, snapshot)
            }

            set(45, icon(Material.ARROW, text(player, "common.buttons.back"))) {
                ItemAdminMenus.openFile(player, reference)
            }
            set(49, icon(Material.CHEST, text(player, "item.admin.ui.give-preview"))) {
                val item = ItemModule.create(itemId, forceIdentified = true)
                    ?: return@set player.localized("item.admin.messages.invalid-item")
                player.inventory.addItem(item).values.forEach { player.world.dropItemNaturally(player.location, it) }
                player.localized("item.admin.messages.given", "item" to itemId)
            }
        }
    }

    private fun Chest.equipmentButtons(
        player: Player,
        reference: ItemFileReference,
        snapshot: ItemAdminItemSnapshot,
    ) {
        val itemId = snapshot.id
        set(19, valueButton(
            Material.IRON_CHESTPLATE,
            player,
            "item.admin.ui.equipment-type",
            snapshot.equipmentType?.id ?: text(player, "item.admin.ui.none"),
        )) {
            openStringSelection(
                player,
                text(player, "item.admin.ui.select-equipment-type"),
                EquipmentKind.entries.map(EquipmentKind::id),
                snapshot.equipmentType?.id,
                { equipmentKindMaterial(it) },
                { open(it, reference, itemId) },
            ) { selected ->
                applyChange(player, { open(it, reference, itemId) }) {
                    ItemAdminEditorService.setEquipmentType(
                        reference,
                        itemId,
                        EquipmentKind.entries.first { it.id == selected },
                    )
                }
            }
        }
        if (snapshot.attackSpeed != null) {
            set(26, valueButton(
                Material.CLOCK,
                player,
                "item.admin.ui.attack-speed",
                snapshot.attackSpeed,
            )) {
                openStringSelection(
                    player,
                    text(player, "item.admin.ui.select-attack-speed"),
                    ItemModule.settings.attackSpeeds.keys.sorted(),
                    snapshot.attackSpeed,
                    { Material.CLOCK },
                    { open(it, reference, itemId) },
                ) { selected ->
                    applyChange(player, { open(it, reference, itemId) }) {
                        ItemAdminEditorService.setAttackSpeed(reference, itemId, selected)
                    }
                }
            }
        }
        set(20, booleanButton(player, "item.admin.ui.requires-identification", snapshot.requiresIdentification)) {
            applyChange(player, { open(it, reference, itemId) }) {
                ItemAdminEditorService.setRequiresIdentification(
                    reference,
                    itemId,
                    !snapshot.requiresIdentification,
                )
            }
        }
        set(21, icon(
            Material.ENCHANTED_BOOK,
            text(player, "item.admin.ui.identified-display"),
            listOf(displaySummary(player, snapshot.identified)),
        )) {
            if (snapshot.requiresIdentification) {
                openDisplay(player, reference, itemId, ItemAdminDisplayTarget.IDENTIFIED)
            }
        }
        set(22, icon(
            Material.PAPER,
            text(player, "item.admin.ui.unidentified-display"),
            listOf(displaySummary(player, snapshot.unidentified)),
        )) {
            if (snapshot.requiresIdentification) {
                openDisplay(player, reference, itemId, ItemAdminDisplayTarget.UNIDENTIFIED)
            }
        }
        set(23, icon(
            Material.REDSTONE,
            text(player, "item.admin.ui.stats"),
            listOf(text(player, "item.admin.ui.entry-count", "count" to snapshot.ranges.size)),
        )) {
            openRanges(player, reference, itemId, ItemAdminRangeTarget.STATS)
        }
        set(24, icon(
            Material.IRON_INGOT,
            text(player, "item.admin.ui.base-stats"),
            listOf(text(player, "item.admin.ui.entry-count", "count" to snapshot.baseStats.size)),
        )) {
            openBaseStats(player, reference, itemId)
        }
        set(25, icon(
            Material.EMERALD,
            text(player, "item.admin.ui.requirements"),
            requirementSummary(player, snapshot.requirements),
        )) {
            openRequirements(player, reference, itemId)
        }
    }

    private fun Chest.materialButtons(
        player: Player,
        reference: ItemFileReference,
        snapshot: ItemAdminItemSnapshot,
    ) {
        set(21, icon(
            Material.GLOWSTONE_DUST,
            text(player, "item.admin.ui.properties"),
            listOf(text(player, "item.admin.ui.entry-count", "count" to snapshot.ranges.size)),
        )) {
            openRanges(player, reference, snapshot.id, ItemAdminRangeTarget.PROPERTIES)
        }
        set(23, valueButton(
            Material.BOOK,
            player,
            "item.admin.ui.template",
            snapshot.materialDisplayTemplate.orEmpty(),
        )) {
            openStringSelection(
                player,
                text(player, "item.admin.ui.select-template"),
                ItemModule.settings.display.materialTemplates.keys.sorted(),
                snapshot.materialDisplayTemplate,
                { Material.BOOK },
                { open(it, reference, snapshot.id) },
            ) { selected ->
                applyChange(player, { open(it, reference, snapshot.id) }) {
                    ItemAdminEditorService.setMaterialDisplayTemplate(reference, snapshot.id, selected)
                }
            }
        }
        set(22, icon(
            Material.EMERALD,
            text(player, "item.admin.ui.requirements"),
            requirementSummary(player, snapshot.requirements),
        )) {
            openRequirements(player, reference, snapshot.id)
        }
    }

    private fun openRequirements(player: Player, reference: ItemFileReference, itemId: String) {
        val snapshot = loadSnapshot(player, reference, itemId, editorLanguage(player)) ?: return
        val requirements = snapshot.requirements
        player.openMenu<Chest>(text(player, "item.admin.ui.requirements-title")) {
            rows(3)
            handLocked(true)
            onClick { it.isCancelled = true }
            set(10, valueButton(
                Material.EXPERIENCE_BOTTLE,
                player,
                "item.admin.ui.requirement-level",
                requirements.level.toString(),
            )) {
                requestInt(
                    player,
                    text(player, "item.admin.prompts.requirement-level"),
                    { openRequirements(it, reference, itemId) },
                ) { current, value ->
                    ItemAdminEditorService.setRequirementLevel(reference, itemId, value)
                    updated(current)
                    openRequirements(current, reference, itemId)
                }
            }
            set(13, valueButton(
                Material.PLAYER_HEAD,
                player,
                "item.admin.ui.requirement-classes",
                requirements.classes.sorted().joinToString().ifEmpty { text(player, "common.none") },
            )) {
                openRequirementClasses(player, reference, itemId)
            }
            set(16, valueButton(
                Material.NETHER_STAR,
                player,
                "item.admin.ui.requirement-skills",
                requirements.skillPoints.entries.sortedBy(Map.Entry<String, Int>::key)
                    .joinToString { "${it.key}=${it.value}" }
                    .ifEmpty { text(player, "common.none") },
            )) {
                openRequirementSkills(player, reference, itemId)
            }
            set(22, icon(Material.ARROW, text(player, "common.buttons.back"))) {
                open(player, reference, itemId)
            }
        }
    }

    private fun openRequirementClasses(player: Player, reference: ItemFileReference, itemId: String) {
        val snapshot = loadSnapshot(player, reference, itemId, editorLanguage(player)) ?: return
        val values = ItemModule.settings.requirements.classes.keys.sorted()
        player.openMenu<PageableChest<String>>(text(player, "item.admin.ui.requirement-classes-title")) {
            rows(6)
            handLocked(true)
            menuLocked(true)
            slots((0..44).toList())
            elements { values }
            onGenerate { _, id, _, _ ->
                icon(
                    if (id in snapshot.requirements.classes) Material.LIME_DYE else Material.GRAY_DYE,
                    text(player, "item.admin.ui.select-value", "value" to id),
                    listOf(
                        text(
                            player,
                            if (id in snapshot.requirements.classes) "item.admin.ui.selected" else "item.admin.ui.not-selected",
                        ),
                    ),
                )
            }
            onClick { event, id ->
                event.isCancelled = true
                applyChange(player, { openRequirementClasses(it, reference, itemId) }) {
                    ItemAdminEditorService.toggleRequirementClass(reference, itemId, id)
                }
            }
            setPreviousPage(45) { _, has -> if (has) icon(Material.ARROW, text(player, "common.buttons.previous")) else ItemStack(Material.AIR) }
            setNextPage(53) { _, has -> if (has) icon(Material.ARROW, text(player, "common.buttons.next")) else ItemStack(Material.AIR) }
            set(49, icon(Material.ARROW, text(player, "common.buttons.back"))) {
                openRequirements(player, reference, itemId)
            }
        }
    }

    private fun openRequirementSkills(player: Player, reference: ItemFileReference, itemId: String) {
        val snapshot = loadSnapshot(player, reference, itemId, editorLanguage(player)) ?: return
        val values = ItemModule.settings.requirements.skills.keys.sorted()
        player.openMenu<PageableChest<String>>(text(player, "item.admin.ui.requirement-skills-title")) {
            rows(6)
            handLocked(true)
            menuLocked(true)
            slots((0..44).toList())
            elements { values }
            onGenerate { _, id, _, _ ->
                icon(
                    Material.NETHER_STAR,
                    text(player, "item.admin.ui.select-value", "value" to id),
                    listOf(
                        text(
                            player,
                            "item.admin.ui.current-value",
                            "value" to (snapshot.requirements.skillPoints[id] ?: 0),
                        ),
                        text(player, "item.admin.ui.skill-click-help"),
                    ),
                )
            }
            onClick { event, id ->
                event.isCancelled = true
                if (event.clickEventOrNull()?.isRightClick == true) {
                    applyChange(player, { openRequirementSkills(it, reference, itemId) }) {
                        ItemAdminEditorService.setRequirementSkill(reference, itemId, id, 0)
                    }
                } else {
                    requestInt(
                        player,
                        text(player, "item.admin.prompts.requirement-skill", "skill" to id),
                        { openRequirementSkills(it, reference, itemId) },
                    ) { current, value ->
                        ItemAdminEditorService.setRequirementSkill(reference, itemId, id, value)
                        updated(current)
                        openRequirementSkills(current, reference, itemId)
                    }
                }
            }
            setPreviousPage(45) { _, has -> if (has) icon(Material.ARROW, text(player, "common.buttons.previous")) else ItemStack(Material.AIR) }
            setNextPage(53) { _, has -> if (has) icon(Material.ARROW, text(player, "common.buttons.next")) else ItemStack(Material.AIR) }
            set(49, icon(Material.ARROW, text(player, "common.buttons.back"))) {
                openRequirements(player, reference, itemId)
            }
        }
    }

    private fun openDisplay(
        player: Player,
        reference: ItemFileReference,
        itemId: String,
        target: ItemAdminDisplayTarget,
    ) {
        val language = editorLanguage(player)
        val snapshot = loadSnapshot(player, reference, itemId, language) ?: return
        val display = when (target) {
            ItemAdminDisplayTarget.IDENTIFIED -> snapshot.identified
            ItemAdminDisplayTarget.UNIDENTIFIED -> snapshot.unidentified
        } ?: return open(player, reference, itemId)
        val targetName = text(player, "item.admin.ui.${target.name.lowercase(Locale.ROOT)}-display")
        player.openMenu<Chest>(text(player, "item.admin.ui.display-title", "display" to targetName)) {
            rows(4)
            handLocked(true)
            onClick { it.isCancelled = true }
            set(4, booleanButton(player, "item.admin.ui.override-mode", display.override)) {
                applyChange(player, { openDisplay(it, reference, itemId, target) }) {
                    ItemAdminEditorService.setDisplayOverride(reference, itemId, target, !display.override)
                }
            }
            if (display.override) {
                val textTarget = when (target) {
                    ItemAdminDisplayTarget.IDENTIFIED -> ItemAdminTextTarget.IDENTIFIED
                    ItemAdminDisplayTarget.UNIDENTIFIED -> ItemAdminTextTarget.UNIDENTIFIED
                }
                set(10, textButton(player, Material.NAME_TAG, "item.admin.ui.display-name", display.name.orEmpty())) {
                    requestName(player, reference, itemId, textTarget, language) {
                        openDisplay(it, reference, itemId, target)
                    }
                }
                set(11, icon(
                    Material.WRITABLE_BOOK,
                    text(player, "item.admin.ui.display-pages"),
                    listOf(text(player, "item.admin.ui.page-count", "count" to display.pages.size)),
                )) {
                    openDisplayPages(player, reference, itemId, target)
                }
                if (target == ItemAdminDisplayTarget.UNIDENTIFIED) {
                    set(13, valueButton(
                        Material.matchMaterial(display.material.orEmpty()) ?: Material.PAPER,
                        player,
                        "item.admin.ui.display-material",
                        display.material ?: "SOURCE",
                    )) {
                        openMaterialSelection(
                            player,
                            display.material,
                            true,
                            { openDisplay(it, reference, itemId, target) },
                        ) { material ->
                            applyChange(player, { openDisplay(it, reference, itemId, target) }) {
                                ItemAdminEditorService.setUnidentifiedMaterial(reference, itemId, material)
                            }
                        }
                    }
                    set(14, valueButton(
                        Material.ITEM_FRAME,
                        player,
                        "item.admin.ui.custom-model-data",
                        display.customModelData?.toString() ?: text(player, "item.admin.ui.none"),
                    )) {
                        requestInt(
                            player,
                            text(player, "item.admin.prompts.custom-model-data"),
                            { openDisplay(it, reference, itemId, target) },
                        ) { current, value ->
                            ItemAdminEditorService.setUnidentifiedCustomModelData(
                                reference,
                                itemId,
                                value.takeIf { it > 0 },
                            )
                            updated(current)
                            openDisplay(current, reference, itemId, target)
                        }
                    }
                }
            } else {
                set(13, valueButton(
                    Material.BOOK,
                    player,
                    "item.admin.ui.template",
                    display.template.orEmpty(),
                )) {
                    val values = when (target) {
                        ItemAdminDisplayTarget.IDENTIFIED -> ItemModule.settings.display.identifiedTemplates.keys
                        ItemAdminDisplayTarget.UNIDENTIFIED -> ItemModule.settings.display.unidentifiedTemplates.keys
                    }.sorted()
                    openStringSelection(
                        player,
                        text(player, "item.admin.ui.select-template"),
                        values,
                        display.template,
                        { Material.BOOK },
                        { openDisplay(it, reference, itemId, target) },
                    ) { template ->
                        applyChange(player, { openDisplay(it, reference, itemId, target) }) {
                            ItemAdminEditorService.setDisplayTemplate(reference, itemId, target, template)
                        }
                    }
                }
            }
            set(31, icon(Material.ARROW, text(player, "common.buttons.back"))) {
                open(player, reference, itemId)
            }
        }
    }

    private fun openDisplayPages(
        player: Player,
        reference: ItemFileReference,
        itemId: String,
        target: ItemAdminDisplayTarget,
    ) {
        val snapshot = loadSnapshot(player, reference, itemId, editorLanguage(player)) ?: return
        val display = when (target) {
            ItemAdminDisplayTarget.IDENTIFIED -> snapshot.identified
            ItemAdminDisplayTarget.UNIDENTIFIED -> snapshot.unidentified
        } ?: return open(player, reference, itemId)
        player.openMenu<PageableChest<Int>>(text(player, "item.admin.ui.pages-title")) {
            rows(6)
            handLocked(true)
            menuLocked(true)
            slots((0..44).toList())
            elements { display.pages.indices.toList() }
            onGenerate { _, index, _, _ ->
                icon(
                    Material.WRITABLE_BOOK,
                    text(player, "item.admin.ui.page-entry", "page" to (index + 1)),
                    display.pages[index].take(5),
                )
            }
            onClick { event, index ->
                event.isCancelled = true
                openDisplayPage(player, reference, itemId, target, index)
            }
            setPreviousPage(45) { _, has -> if (has) icon(Material.ARROW, text(player, "common.buttons.previous")) else ItemStack(Material.AIR) }
            setNextPage(53) { _, has -> if (has) icon(Material.ARROW, text(player, "common.buttons.next")) else ItemStack(Material.AIR) }
            set(47, icon(Material.LIME_DYE, text(player, "item.admin.ui.add-page"))) {
                applyChange(player, { openDisplayPages(it, reference, itemId, target) }) {
                    ItemAdminEditorService.addDisplayPage(reference, itemId, target)
                }
            }
            set(49, icon(Material.ARROW, text(player, "common.buttons.back"))) {
                openDisplay(player, reference, itemId, target)
            }
        }
    }

    private fun openDisplayPage(
        player: Player,
        reference: ItemFileReference,
        itemId: String,
        target: ItemAdminDisplayTarget,
        pageIndex: Int,
    ) {
        val snapshot = loadSnapshot(player, reference, itemId, editorLanguage(player)) ?: return
        val display = when (target) {
            ItemAdminDisplayTarget.IDENTIFIED -> snapshot.identified
            ItemAdminDisplayTarget.UNIDENTIFIED -> snapshot.unidentified
        } ?: return open(player, reference, itemId)
        val page = display.pages.getOrNull(pageIndex) ?: return openDisplayPages(player, reference, itemId, target)
        player.openMenu<Chest>(text(player, "item.admin.ui.page-title", "page" to (pageIndex + 1))) {
            rows(3)
            handLocked(true)
            onClick { it.isCancelled = true }
            set(13, textButton(
                player,
                Material.WRITABLE_BOOK,
                "item.admin.ui.page-content",
                page.joinToString(" | "),
            )) {
                requestPageLines(player, reference, itemId, target, pageIndex) {
                    openDisplayPage(it, reference, itemId, target, pageIndex)
                }
            }
            if (display.pages.size > 1) {
                set(16, icon(Material.LAVA_BUCKET, text(player, "item.admin.ui.delete-page"))) {
                    applyChange(player, { openDisplayPages(it, reference, itemId, target) }) {
                        ItemAdminEditorService.deleteDisplayPage(reference, itemId, target, pageIndex)
                    }
                }
            }
            set(22, icon(Material.ARROW, text(player, "common.buttons.back"))) {
                openDisplayPages(player, reference, itemId, target)
            }
        }
    }

    private fun openRanges(
        player: Player,
        reference: ItemFileReference,
        itemId: String,
        target: ItemAdminRangeTarget,
    ) {
        val snapshot = loadSnapshot(player, reference, itemId, editorLanguage(player)) ?: return
        val title = text(player, if (target == ItemAdminRangeTarget.STATS) "item.admin.ui.stats-title" else "item.admin.ui.properties-title")
        player.openMenu<PageableChest<ItemAdminRangeSnapshot>>(title) {
            rows(6)
            handLocked(true)
            menuLocked(true)
            slots((0..44).toList())
            elements { snapshot.ranges }
            onGenerate { _, range, _, _ ->
                icon(
                    if (target == ItemAdminRangeTarget.STATS) Material.REDSTONE else Material.GLOWSTONE_DUST,
                    text(player, "item.admin.ui.range-entry", "stat" to range.id),
                    rangeLore(player, range),
                )
            }
            onClick { event, range ->
                event.isCancelled = true
                openRange(player, reference, itemId, target, range.id)
            }
            setPreviousPage(45) { _, has -> if (has) icon(Material.ARROW, text(player, "common.buttons.previous")) else ItemStack(Material.AIR) }
            setNextPage(53) { _, has -> if (has) icon(Material.ARROW, text(player, "common.buttons.next")) else ItemStack(Material.AIR) }
            set(47, icon(Material.LIME_DYE, text(player, "item.admin.ui.add-range"))) {
                val existing = snapshot.ranges.map(ItemAdminRangeSnapshot::id).toSet()
                val available = ItemModule.settings.stats.keys.filterNot(existing::contains).sorted()
                if (available.isEmpty()) return@set player.localized("item.admin.messages.no-available-stats")
                openStringSelection(
                    player,
                    text(player, "item.admin.ui.select-stat"),
                    available,
                    null,
                    { Material.REDSTONE },
                    { openRanges(it, reference, itemId, target) },
                ) { stat ->
                    applyChange(player, { openRanges(it, reference, itemId, target) }) {
                        ItemAdminEditorService.addRange(reference, itemId, target, stat)
                    }
                }
            }
            set(49, icon(Material.ARROW, text(player, "common.buttons.back"))) {
                open(player, reference, itemId)
            }
        }
    }

    private fun openBaseStats(
        player: Player,
        reference: ItemFileReference,
        itemId: String,
    ) {
        val snapshot = loadSnapshot(player, reference, itemId, editorLanguage(player)) ?: return
        player.openMenu<PageableChest<ItemAdminBaseStatSnapshot>>(text(player, "item.admin.ui.base-stats-title")) {
            rows(6)
            handLocked(true)
            menuLocked(true)
            slots((0..44).toList())
            elements { snapshot.baseStats }
            onGenerate { _, stat, _, _ ->
                icon(
                    Material.IRON_INGOT,
                    text(player, "item.admin.ui.base-stat-entry", "stat" to stat.id),
                    listOf(text(player, "item.admin.ui.range-value", "value" to baseStatValue(stat))),
                )
            }
            onClick { event, stat ->
                event.isCancelled = true
                openBaseStat(player, reference, itemId, stat.id)
            }
            setPreviousPage(45) { _, has -> if (has) icon(Material.ARROW, text(player, "common.buttons.previous")) else ItemStack(Material.AIR) }
            setNextPage(53) { _, has -> if (has) icon(Material.ARROW, text(player, "common.buttons.next")) else ItemStack(Material.AIR) }
            set(47, icon(Material.LIME_DYE, text(player, "item.admin.ui.add-base-stat"))) {
                val existing = snapshot.baseStats.map(ItemAdminBaseStatSnapshot::id).toSet()
                val available = ItemModule.settings.baseStats.keys.filterNot(existing::contains).sorted()
                if (available.isEmpty()) return@set player.localized("item.admin.messages.no-available-base-stats")
                openStringSelection(
                    player,
                    text(player, "item.admin.ui.select-base-stat"),
                    available,
                    null,
                    { Material.IRON_INGOT },
                    { openBaseStats(it, reference, itemId) },
                ) { stat ->
                    applyChange(player, { openBaseStats(it, reference, itemId) }) {
                        ItemAdminEditorService.addBaseStat(reference, itemId, stat)
                    }
                }
            }
            set(49, icon(Material.ARROW, text(player, "common.buttons.back"))) {
                open(player, reference, itemId)
            }
        }
    }

    private fun openBaseStat(
        player: Player,
        reference: ItemFileReference,
        itemId: String,
        statId: String,
    ) {
        val snapshot = loadSnapshot(player, reference, itemId, editorLanguage(player)) ?: return
        val stat = snapshot.baseStats.firstOrNull { it.id == statId }
            ?: return openBaseStats(player, reference, itemId)
        player.openMenu<Chest>(text(player, "item.admin.ui.base-stat-title", "stat" to statId)) {
            rows(3)
            handLocked(true)
            onClick { it.isCancelled = true }
            set(13, valueButton(
                Material.IRON_INGOT,
                player,
                "item.admin.ui.fixed-value",
                baseStatValue(stat),
            )) {
                requestDouble(
                    player,
                    text(player, "item.admin.prompts.number"),
                    { openBaseStat(it, reference, itemId, statId) },
                ) { current, value ->
                    ItemAdminEditorService.setBaseStatValue(reference, itemId, statId, value)
                    updated(current)
                    openBaseStat(current, reference, itemId, statId)
                }
            }
            set(10, icon(Material.REPEATER, text(player, "item.hud.damage-range"))) {
                requestRange(
                    player,
                    text(player, "item.admin.prompts.range", "separator" to ItemModule.settings.adminBrowser.loreSeparator),
                    { openBaseStat(it, reference, itemId, statId) },
                ) { current, min, max ->
                    ItemAdminEditorService.setBaseStatValue(reference, itemId, statId, min, max)
                    updated(current)
                    openBaseStat(current, reference, itemId, statId)
                }
            }
            set(16, icon(Material.LAVA_BUCKET, text(player, "item.admin.ui.delete-base-stat"))) {
                applyChange(player, { openBaseStats(it, reference, itemId) }) {
                    ItemAdminEditorService.deleteBaseStat(reference, itemId, statId)
                }
            }
            set(22, icon(Material.ARROW, text(player, "common.buttons.back"))) {
                openBaseStats(player, reference, itemId)
            }
        }
    }

    private fun openRange(
        player: Player,
        reference: ItemFileReference,
        itemId: String,
        target: ItemAdminRangeTarget,
        statId: String,
    ) {
        val snapshot = loadSnapshot(player, reference, itemId, editorLanguage(player)) ?: return
        val range = snapshot.ranges.firstOrNull { it.id == statId } ?: return openRanges(player, reference, itemId, target)
        player.openMenu<Chest>(text(player, "item.admin.ui.range-title", "stat" to statId)) {
            rows(3)
            handLocked(true)
            onClick { it.isCancelled = true }
            set(10, booleanButton(player, "item.admin.ui.fixed", range.fixed)) {
                applyChange(player, { openRange(it, reference, itemId, target, statId) }) {
                    ItemAdminEditorService.setRangeFixed(reference, itemId, target, statId, !range.fixed)
                }
            }
            if (range.fixed) {
                set(13, valueButton(
                    Material.PAPER,
                    player,
                    "item.admin.ui.fixed-value",
                    format(range.value),
                )) {
                    requestDouble(
                        player,
                        text(player, "item.admin.prompts.number"),
                        { openRange(it, reference, itemId, target, statId) },
                    ) { current, value ->
                        ItemAdminEditorService.setFixedValue(reference, itemId, target, statId, value)
                        updated(current)
                        openRange(current, reference, itemId, target, statId)
                    }
                }
            } else {
                set(13, valueButton(
                    Material.COMPARATOR,
                    player,
                    "item.admin.ui.range-bounds",
                    "${format(range.minimum)} - ${format(range.maximum)}",
                )) {
                    requestRange(
                        player,
                        text(
                            player,
                            "item.admin.prompts.range",
                            "separator" to ItemModule.settings.adminBrowser.loreSeparator,
                        ),
                        { openRange(it, reference, itemId, target, statId) },
                    ) { current, minimum, maximum ->
                        ItemAdminEditorService.setRangeBounds(reference, itemId, target, statId, minimum, maximum)
                        updated(current)
                        openRange(current, reference, itemId, target, statId)
                    }
                }
            }
            set(16, icon(Material.LAVA_BUCKET, text(player, "item.admin.ui.delete-range"))) {
                applyChange(player, { openRanges(it, reference, itemId, target) }) {
                    ItemAdminEditorService.deleteRange(reference, itemId, target, statId)
                }
            }
            set(22, icon(Material.ARROW, text(player, "common.buttons.back"))) {
                openRanges(player, reference, itemId, target)
            }
        }
    }

    private fun openMaterialSelection(
        player: Player,
        current: String?,
        includeSource: Boolean,
        back: (Player) -> Unit,
        select: (String) -> Unit,
    ) {
        val values = if (includeSource) listOf("SOURCE") + editableMaterials else editableMaterials
        openStringSelection(
            player,
            text(player, "item.admin.ui.select-material"),
            values,
            current,
            { value -> if (value == "SOURCE") Material.PAPER else Material.matchMaterial(value) ?: Material.BARRIER },
            back,
            select,
        )
    }

    private fun openStringSelection(
        player: Player,
        title: String,
        values: List<String>,
        current: String?,
        material: (String) -> Material,
        back: (Player) -> Unit,
        select: (String) -> Unit,
    ) {
        player.openMenu<PageableChest<String>>(title) {
            rows(6)
            handLocked(true)
            menuLocked(true)
            slots((0..44).toList())
            elements { values }
            onGenerate { _, value, _, _ ->
                val selected = value.equals(current, true)
                icon(
                    material(value),
                    text(player, "item.admin.ui.select-value", "value" to value),
                    if (selected) listOf(text(player, "item.admin.ui.selected")) else emptyList(),
                )
            }
            onClick { event, value -> event.isCancelled = true; select(value) }
            setPreviousPage(45) { _, has -> if (has) icon(Material.ARROW, text(player, "common.buttons.previous")) else ItemStack(Material.AIR) }
            setNextPage(53) { _, has -> if (has) icon(Material.ARROW, text(player, "common.buttons.next")) else ItemStack(Material.AIR) }
            set(49, icon(Material.ARROW, text(player, "common.buttons.back"))) { back(player) }
        }
    }

    private fun requestName(
        player: Player,
        reference: ItemFileReference,
        itemId: String,
        target: ItemAdminTextTarget,
        language: String,
        reopen: (Player) -> Unit,
    ) {
        ItemAdminInputController.request(
            player,
            text(player, "item.admin.prompts.name", "language" to language),
            reopen,
        ) { current, message ->
            ItemAdminEditorService.updateName(reference, itemId, language, target, message)
            updated(current)
            reopen(current)
        }
    }

    private fun requestDescription(
        player: Player,
        reference: ItemFileReference,
        itemId: String,
        language: String,
        reopen: (Player) -> Unit,
    ) {
        ItemAdminInputController.request(
            player,
            text(
                player,
                "item.admin.prompts.description",
                "language" to language,
                "separator" to ItemModule.settings.adminBrowser.loreSeparator,
            ),
            reopen,
        ) { current, message ->
            val lines = message.split(ItemModule.settings.adminBrowser.loreSeparator).map(String::trim)
            ItemAdminEditorService.updateDescription(reference, itemId, language, lines)
            updated(current)
            reopen(current)
        }
    }

    private fun requestPageLines(
        player: Player,
        reference: ItemFileReference,
        itemId: String,
        target: ItemAdminDisplayTarget,
        pageIndex: Int,
        reopen: (Player) -> Unit,
    ) {
        val language = editorLanguage(player)
        ItemAdminInputController.request(
            player,
            text(
                player,
                "item.admin.prompts.page",
                "language" to language,
                "page" to (pageIndex + 1),
                "separator" to ItemModule.settings.adminBrowser.loreSeparator,
            ),
            reopen,
        ) { current, message ->
            val lines = message.split(ItemModule.settings.adminBrowser.loreSeparator).map(String::trim)
            ItemAdminEditorService.updateDisplayPage(reference, itemId, target, language, pageIndex, lines)
            updated(current)
            reopen(current)
        }
    }

    private fun requestInt(
        player: Player,
        prompt: String,
        reopen: (Player) -> Unit,
        submit: (Player, Int) -> Unit,
    ) {
        ItemAdminInputController.request(player, prompt, reopen) { current, message ->
            val value = requireNotNull(message.toIntOrNull()) { "Input must be an integer." }
            require(value >= 0) { "Input must be zero or positive." }
            submit(current, value)
        }
    }

    private fun requestDouble(
        player: Player,
        prompt: String,
        reopen: (Player) -> Unit,
        submit: (Player, Double) -> Unit,
    ) {
        ItemAdminInputController.request(player, prompt, reopen) { current, message ->
            val value = requireNotNull(message.toDoubleOrNull()) { "Input must be a number." }
            require(value.isFinite()) { "Input must be finite." }
            submit(current, value)
        }
    }

    private fun requestRange(
        player: Player,
        prompt: String,
        reopen: (Player) -> Unit,
        submit: (Player, Double, Double) -> Unit,
    ) {
        ItemAdminInputController.request(player, prompt, reopen) { current, message ->
            val parts = message.split(ItemModule.settings.adminBrowser.loreSeparator).map(String::trim)
            require(parts.size == 2) { "A range requires exactly two numbers." }
            val minimum = requireNotNull(parts[0].toDoubleOrNull()) { "Minimum must be a number." }
            val maximum = requireNotNull(parts[1].toDoubleOrNull()) { "Maximum must be a number." }
            require(minimum <= maximum) { "Minimum must not exceed maximum." }
            submit(current, minimum, maximum)
        }
    }

    private fun applyChange(player: Player, reopen: (Player) -> Unit, change: () -> Unit) {
        runCatching(change)
            .onSuccess {
                updated(player)
                reopen(player)
            }
            .onFailure {
                ItemAdminUi.reportFailure(player, it)
                reopen(player)
            }
    }

    private fun loadSnapshot(
        player: Player,
        reference: ItemFileReference,
        itemId: String,
        language: String,
    ): ItemAdminItemSnapshot? {
        return runCatching { ItemAdminEditorService.snapshot(reference, itemId, language) }.getOrElse {
            ItemAdminUi.reportFailure(player, it)
            ItemAdminMenus.openFile(player, reference)
            null
        }
    }

    private fun editorLanguage(player: Player): String {
        val languages = ItemAdminEditorService.languages()
        require(languages.isNotEmpty()) { "No configured languages are available." }
        return selectedLanguages.compute(player.uniqueId) { _, selected ->
            selected?.takeIf(languages::contains)
                ?: LanguageModule.selected(player).takeIf(languages::contains)
                ?: languages.first()
        } ?: languages.first()
    }

    private fun nextLanguage(current: String): String {
        val languages = ItemAdminEditorService.languages()
        val index = languages.indexOf(current).takeIf { it >= 0 } ?: 0
        return languages[(index + 1) % languages.size]
    }

    private fun preview(player: Player, itemId: String): ItemStack {
        return ItemModule.create(itemId, forceIdentified = true)
            ?: icon(Material.BARRIER, text(player, "item.admin.ui.invalid-preview"))
    }

    private fun textButton(player: Player, material: Material, key: String, value: String): ItemStack {
        return icon(
            material,
            text(player, key),
            listOf(text(player, "item.admin.ui.current-value", "value" to value.take(180))),
        )
    }

    private fun valueButton(material: Material, player: Player, key: String, value: String): ItemStack {
        return icon(
            material,
            text(player, key),
            listOf(text(player, "item.admin.ui.current-value", "value" to value)),
        )
    }

    private fun booleanButton(player: Player, key: String, value: Boolean): ItemStack {
        return valueButton(
            if (value) Material.LIME_DYE else Material.GRAY_DYE,
            player,
            key,
            text(player, if (value) "item.admin.ui.enabled" else "item.admin.ui.disabled"),
        )
    }

    private fun displaySummary(player: Player, display: ItemAdminDisplaySnapshot?): String {
        if (display == null) return text(player, "item.admin.ui.disabled")
        return if (display.override) {
            text(player, "item.admin.ui.mode-override")
        } else {
            text(player, "item.admin.ui.mode-template", "template" to display.template.orEmpty())
        }
    }

    private fun rangeLore(player: Player, range: ItemAdminRangeSnapshot): List<String> {
        return if (range.fixed) {
            listOf(
                text(player, "item.admin.ui.range-mode-fixed"),
                text(player, "item.admin.ui.range-value", "value" to format(range.value)),
            )
        } else {
            listOf(
                text(player, "item.admin.ui.range-mode-ranged"),
                text(player, "item.admin.ui.range-min", "value" to format(range.minimum)),
                text(player, "item.admin.ui.range-max", "value" to format(range.maximum)),
            )
        }
    }

    private fun requirementSummary(player: Player, value: ItemAdminRequirementSnapshot): List<String> {
        return listOf(
            text(player, "item.admin.ui.requirement-level-summary", "value" to value.level),
            text(
                player,
                "item.admin.ui.requirement-classes-summary",
                "value" to value.classes.sorted().joinToString().ifEmpty { text(player, "common.none") },
            ),
            text(
                player,
                "item.admin.ui.requirement-skills-summary",
                "value" to value.skillPoints.entries.sortedBy(Map.Entry<String, Int>::key)
                    .joinToString { "${it.key}=${it.value}" }
                    .ifEmpty { text(player, "common.none") },
            ),
        )
    }

    private fun equipmentKindMaterial(value: String): Material {
        return when (value) {
            "BOW" -> Material.BOW
            "SPEAR" -> Material.TRIDENT
            "SWORD" -> Material.IRON_SWORD
            "WAND" -> Material.STICK
            "DAGGER" -> Material.IRON_SWORD
            "TOTEM" -> Material.TOTEM_OF_UNDYING
            "CROSSBOW" -> Material.CROSSBOW
            "HELMET" -> Material.IRON_HELMET
            "CHESTPLATE" -> Material.IRON_CHESTPLATE
            "LEGGINGS" -> Material.IRON_LEGGINGS
            "BOOTS" -> Material.IRON_BOOTS
            "NECKLACE", "BRACELET", "RING" -> Material.GOLD_NUGGET
            else -> Material.PAPER
        }
    }

    private fun baseStatValue(stat: ItemAdminBaseStatSnapshot): String =
        if (stat.value == stat.maximum) format(stat.value) else "${format(stat.value)} - ${format(stat.maximum)}"

    private fun format(value: Double?): String {
        if (value == null) return "-"
        return if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
    }

    private fun updated(player: Player) {
        player.localized("item.admin.messages.property-updated")
    }

    private fun icon(material: Material, name: String, lore: List<String> = emptyList()): ItemStack {
        return ItemAdminUi.icon(material, name, lore)
    }

    private fun text(player: Player, key: String, vararg replacements: Pair<String, Any?>): String {
        return ItemAdminUi.text(player, key, *replacements)
    }

    @SubscribeEvent
    fun onQuit(event: PlayerQuitEvent) {
        selectedLanguages.remove(event.player.uniqueId)
    }
}
