package com.erdavia.module.item

import com.erdavia.module.item.type.ItemTypeRegistry
import com.erdavia.module.language.LanguageModule
import com.erdavia.util.ConfigurationFileLoader
import taboolib.common.platform.function.warning
import java.io.File

object ItemDefinitionRepository {

    fun load(root: File, settings: ItemSettings): Map<String, ItemDefinition> {
        val canonicalRoot = root.canonicalFile.apply {
            require(isDirectory || mkdirs()) { "Unable to create the item definition directory." }
        }
        val definitions = linkedMapOf<String, ItemDefinition>()
        ItemTypeRegistry.handlers().forEach { handler ->
            val directory = File(canonicalRoot, handler.category.directoryName).canonicalFile.apply {
                require(isDirectory || mkdirs()) { "Unable to create the item category directory." }
            }
            directory.walkTopDown()
                .filter(File::isFile)
                .filter { it.extension.equals("yml", true) || it.extension.equals("yaml", true) }
                .sortedBy { relativePath(directory, it) }
                .forEach { file ->
                    val config = runCatching { ConfigurationFileLoader.load(file) }.getOrElse { error ->
                        warning(
                            LanguageModule.defaultText(
                                "logs.item-file-read-failed",
                                "category" to handler.category.id,
                                "file" to relativePath(canonicalRoot, file),
                                "error" to (error.message ?: error.javaClass.simpleName),
                            ),
                        )
                        return@forEach
                    }
                    val section = config.getConfigurationSection("items")
                    if (section == null) {
                        warning(
                            LanguageModule.defaultText(
                                "logs.item-file-section-missing",
                                "category" to handler.category.id,
                                "file" to relativePath(canonicalRoot, file),
                            ),
                        )
                        return@forEach
                    }
                    section.getKeys(false).forEach { rawId ->
                        runCatching {
                            handler.load(config, rawId, "items.$rawId", settings).also { definition ->
                                val previous = definitions.putIfAbsent(definition.id, definition)
                                require(previous == null) {
                                    "duplicate item id '${definition.id}' " +
                                        "(already loaded as ${previous?.category?.id})"
                                }
                            }
                        }.onFailure { error ->
                            warning(
                                LanguageModule.defaultText(
                                    "logs.item-definition-load-failed",
                                    "category" to handler.category.id,
                                    "item" to rawId,
                                    "file" to relativePath(canonicalRoot, file),
                                    "error" to (error.message ?: error.javaClass.simpleName),
                                ),
                            )
                        }
                    }
                }
        }
        return definitions.toMap()
    }

    private fun relativePath(root: File, target: File): String {
        return target.canonicalFile.relativeTo(root.canonicalFile).invariantSeparatorsPath
    }
}
