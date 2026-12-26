package com.erdavia.module.language

import com.erdavia.util.AtomicFiles
import com.erdavia.util.ConfigurationUtil.requiredSection
import com.erdavia.util.ConfigurationUtil.requiredString
import com.erdavia.util.ConfigurationUtil.requiredStringList
import org.bukkit.configuration.file.YamlConfiguration
import taboolib.common.platform.function.warning
import taboolib.module.configuration.Configuration
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Owns resource installation, path validation and strict loading. No writes happen during rendering. */
internal class LanguageFiles(dataFolder: File) {
    private val root = dataFolder.canonicalFile.resolve("languages").canonicalFile
    private val bundled by lazy {
        val yaml = LanguageYaml()
        resource("META-INF/erdavia-languages.index").lineSequence().filter(String::isNotBlank)
            .groupBy { it.substringBefore('/') }
            .mapValues { (_, files) ->
                files.associate { path ->
                    val text = resource("languages/$path")
                    path.substringAfter('/') to Bundle(text, yaml.read(text, path))
                }
            }
    }

    fun load(config: Configuration, initial: Boolean): LanguageCatalog {
        val yaml = LanguageYaml()
        val definitions = config.requiredSection("languages").getKeys(false).associateWith { id ->
            require(id.matches(Regex("[A-Za-z0-9_-]+"))) { "Invalid language ID '$id'." }
            val path = "languages.$id"
            val single = config.contains("$path.file")
            require(single != config.contains("$path.directory")) {
                "$path must declare exactly one of 'directory' or 'file'."
            }
            val location = resolve(config.requiredString(if (single) "$path.file" else "$path.directory"))
            val defaults = bundled[id].orEmpty()
            val sources = if (single) {
                val legacy = if (defaults.isEmpty()) null else combine(defaults.values)
                mapOf(location to legacy)
            } else {
                discover(location, defaults)
            }
            val itemFile = if (single) location else child(location, "item/custom.yml")
            val messages = linkedMapOf<String, String>()
            val owners = mutableMapOf<String, File>()
            for ((file, bundle) in sources) {
                val values = read(yaml, file, bundle, initial)
                values.forEach { (key, text) ->
                    val previous = owners.put(key, file)
                    require(previous == null) { "Duplicate translation '$key' in '$previous' and '$file'." }
                    require(single || !key.startsWith(LanguageDefinition.ITEM_PREFIX) || file == itemFile) {
                        "Move '$key' from '$file' to '$itemFile' before using the item editor."
                    }
                    messages[key] = text
                }
            }
            // Apply only missing keys from this exact locale. Never rewrite an administrator's valid YAML.
            defaults.values.forEach { bundle ->
                bundle.messages.forEach { (key, value) -> messages.putIfAbsent(key, value) }
            }
            LanguageDefinition(
                id, config.requiredString("$path.display-name"),
                config.requiredStringList("$path.aliases").toSet(), messages, itemFile,
            )
        }
        return LanguageCatalog(config.requiredString("default-language"), definitions).also { catalog ->
            bundled.values.first().values.forEach { catalog.requireKeys(it.messages.keys) }
        }
    }

    private fun discover(folder: File, defaults: Map<String, Bundle>): Map<File, Bundle?> {
        val files = linkedMapOf<File, Bundle?>()
        defaults.forEach { (name, bundle) -> files[child(folder, name)] = bundle }
        if (folder.exists()) {
            require(folder.isDirectory && folder.canRead()) { "Unreadable language directory '$folder'." }
            folder.walkTopDown()
                .onEnter { !Files.isSymbolicLink(it.toPath()) }
                .onFail { file, error -> throw IllegalStateException("Cannot list '$file'.", error) }
                .filter { it.isFile && (it.extension.equals("yml", true) || it.extension.equals("yaml", true)) }
                .sortedBy { it.path }
                .forEach { files.putIfAbsent(child(folder, it.relativeTo(folder).path), null) }
        }
        require(files.isNotEmpty()) { "No language files in '$folder'." }
        return files
    }

    private fun read(yaml: LanguageYaml, file: File, bundle: Bundle?, initial: Boolean): Map<String, String> {
        if (!file.exists() && bundle != null) {
            AtomicFiles.writeText(file, bundle.text)
            return bundle.messages
        }
        require(file.isFile && file.canRead()) { "Missing or unreadable language file '$file'." }
        val text = file.readText(Charsets.UTF_8)
        if (bundle != null && text == bundle.text) return bundle.messages
        return try {
            yaml.read(text, file.path)
        } catch (ex: IllegalArgumentException) {
            // During reload keep both the administrator's file and the last working catalog intact.
            if (!initial || bundle == null) throw ex
            val backup = Files.createTempFile(file.parentFile.toPath(), "${file.name}.invalid-", ".bak")
            Files.copy(file.toPath(), backup, StandardCopyOption.REPLACE_EXISTING)
            AtomicFiles.writeText(file, bundle.text)
            warning("Invalid language file '$file'. Backup: $backup. Restored bundled text. ${ex.message}")
            bundle.messages
        }
    }

    private fun resolve(relative: String): File {
        val file = root.parentFile.resolve(relative).canonicalFile
        require(file != root && file.toPath().startsWith(root.toPath())) {
            "Language path '$relative' must stay under '$root'."
        }
        return file
    }

    private fun child(parent: File, relative: String): File =
        parent.resolve(relative).canonicalFile.also {
            require(it.toPath().startsWith(parent.toPath())) { "Path '$relative' leaves '$parent'." }
        }

    private fun combine(sources: Collection<Bundle>): Bundle {
        val merged = sources.flatMap { it.messages.entries }.associate { it.toPair() }
        val yaml = YamlConfiguration()
        merged.forEach { (key, text) -> yaml.set(key, text) }
        return Bundle(yaml.saveToString(), merged)
    }

    private fun resource(path: String): String =
        checkNotNull(javaClass.getResourceAsStream("/$path")) { "Missing bundled resource '$path'." }
            .bufferedReader(Charsets.UTF_8).use { it.readText() }

    private data class Bundle(val text: String, val messages: Map<String, String>)
}
