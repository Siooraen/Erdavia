package com.erdavia.module.item

import com.erdavia.module.language.LanguageDefinition
import com.erdavia.module.language.LanguageModule
import com.erdavia.module.language.LanguageYaml
import com.erdavia.util.AtomicFiles
import com.erdavia.util.YamlFiles
import java.io.File
import java.nio.file.Files

/** One editor operation, shared by creation and modification. All validation precedes disk writes. */
internal class ItemEdit(private val reference: ItemFileReference, private val id: String) {
    private val item = EditableYaml(ItemAdminService.file(reference), required = true)
    val yaml = item.yaml
    val languages = LanguageModule.languageIds().associateWith(::ItemMessages)

    fun commit() {
        val itemChange = item.change()
        val languageChanges = languages.mapNotNull { (locale, messages) ->
            messages.change()?.let { locale to it }
        }.toMap()
        if (itemChange == null && languageChanges.isEmpty()) return

        val publishItem = itemChange?.let { ItemModule.prepareDefinition(reference.category, id, it.text) }
        val publishLanguages = LanguageModule.prepareItemMessages(languageChanges.mapValues { (_, change) ->
            LanguageYaml().read(change.text, change.file.path).filterKeys { it.startsWith(LanguageDefinition.ITEM_PREFIX) }
        })

        val written = mutableListOf<FileChange>()
        try {
            for (change in languageChanges.values + listOfNotNull(itemChange)) {
                change.write()
                written += change
            }
        } catch (failure: Exception) {
            for (change in written.asReversed()) {
                runCatching { change.undo() }.onFailure(failure::addSuppressed)
            }
            throw failure
        }

        publishLanguages()
        publishItem?.invoke()
        ItemModule.refreshViews()
    }
}

/** A read-only editor view uses the catalog. Only a real text change opens the locale's writable file. */
internal class ItemMessages(id: String) {
    private val definition = LanguageModule.definition(id)
    private val document = lazy { EditableYaml(definition.itemFile, required = false) }

    fun resolve(value: String): String {
        if (!value.startsWith("@lang:")) return value
        val key = value.removePrefix("@lang:")
        val resolved = if (document.isInitialized() && key.startsWith(LanguageDefinition.ITEM_PREFIX)) {
            document.value.yaml.getString(key)
        } else definition.messages[key]
        return resolved ?: error("Language '${definition.id}' is missing '$key'.")
    }

    fun contains(key: String): Boolean {
        if (document.isInitialized()) return document.value.yaml.contains(key)
        return definition.containsItemPath(key)
    }

    fun set(key: String, value: String?) {
        require(key.startsWith(LanguageDefinition.ITEM_PREFIX)) { "Editor cannot change '$key'." }
        if (value == null && !contains(key)) return
        document.value.yaml.set(key, value)
    }

    fun change(): FileChange? = if (document.isInitialized()) document.value.change() else null
}

private class EditableYaml(private val file: File, required: Boolean) {
    private val original = if (required || file.exists()) file.readText(Charsets.UTF_8) else null
    val yaml = YamlFiles.parse(file, original.orEmpty())
    private val before = yaml.saveToString()

    fun change(): FileChange? {
        val text = yaml.saveToString()
        return if (text == before) null else FileChange(file, original, text)
    }
}

internal class FileChange(val file: File, private val original: String?, val text: String) {
    fun write() {
        val current = if (file.exists()) file.readText(Charsets.UTF_8) else null
        check(current == original) { "File '$file' changed during this edit." }
        AtomicFiles.writeText(file, text)
    }

    fun undo() {
        if (original == null) Files.deleteIfExists(file.toPath()) else AtomicFiles.writeText(file, original)
    }
}
