package com.erdavia.module.language

import com.erdavia.core.module.ErdaviaModule
import com.erdavia.module.player.PlayerModule
import com.erdavia.util.CommandUtil.color
import com.erdavia.util.ConfigurationUtil.requiredSection
import com.erdavia.util.ConfigurationUtil.requiredString
import com.erdavia.util.ConfigurationUtil.requiredStringList
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import taboolib.common.platform.function.getDataFolder
import taboolib.common.platform.function.releaseResourceFolder
import taboolib.common.platform.function.warning
import taboolib.module.configuration.Config
import taboolib.module.configuration.Configuration
import taboolib.library.configuration.ConfigurationSection
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

data class LanguageDefinition(
    val id: String,
    val displayName: String,
    val aliases: Set<String>,
    val messages: Map<String, String>,
)

object LanguageModule : ErdaviaModule {

    override val id: String = "language"

    @Config("language.yml")
    lateinit var config: Configuration
        private set

    private val languageSources = AtomicReference<Map<String, Configuration>>(emptyMap())

    private val settings = AtomicReference<Map<String, LanguageDefinition>>(emptyMap())
    private lateinit var defaultLanguage: String

    override fun enable() {
        loadLanguageSources()
        loadSettings()
    }

    override fun reload() {
        config.reload()
        loadLanguageSources()
        loadSettings()
    }

    override fun disable() = Unit

    fun languageIds(): List<String> = settings.get().keys.toList()

    fun suggestions(): List<String> = settings.get().values.flatMap { listOf(it.id) + it.aliases }.distinct()

    fun selected(player: Player): String = selected(player.uniqueId)

    fun selected(playerId: UUID): String {
        val stored = PlayerModule.language(playerId)
        return stored?.takeIf(settings.get()::containsKey) ?: defaultLanguage
    }

    fun defaultLanguageId(): String = defaultLanguage

    fun requireKeys(keys: Collection<String>) {
        settings.get().values.forEach { language ->
            val missing = keys.filterNot(language.messages::containsKey)
            require(missing.isEmpty()) { "Language '${language.id}' is missing required keys: $missing" }
        }
    }

    fun canonicalId(input: String): String? {
        val normalized = normalize(input)
        return settings.get().values
            .firstOrNull { normalized == normalize(it.id) || normalized in it.aliases }
            ?.id
    }

    fun definition(player: Player): LanguageDefinition = definition(selected(player))

    fun definition(id: String): LanguageDefinition {
        return settings.get()[id] ?: error("Unknown language '$id'.")
    }

    fun select(player: Player, input: String): LanguageDefinition? {
        val language = canonicalId(input)?.let(::definition) ?: return null
        PlayerModule.setLanguage(player, language.id)
        player.updateInventory()
        return language
    }

    fun text(sender: CommandSender?, key: String, vararg replacements: Pair<String, Any?>): String {
        val language = if (sender is Player) definition(sender) else definition(defaultLanguage)
        return render(language, key, replacements)
    }

    fun text(playerId: UUID?, key: String, vararg replacements: Pair<String, Any?>): String {
        val language = definition(playerId?.let(::selected) ?: defaultLanguage)
        return render(language, key, replacements)
    }

    fun defaultText(key: String, vararg replacements: Pair<String, Any?>): String {
        return render(definition(defaultLanguage), key, replacements)
    }

    fun resolve(sender: CommandSender?, configuredText: String): String {
        if (!configuredText.startsWith(LANGUAGE_PREFIX)) return configuredText
        return text(sender, configuredText.removePrefix(LANGUAGE_PREFIX))
    }

    fun resolve(playerId: UUID?, configuredText: String): String {
        if (!configuredText.startsWith(LANGUAGE_PREFIX)) return configuredText
        return text(playerId, configuredText.removePrefix(LANGUAGE_PREFIX))
    }

    fun resolveDefault(configuredText: String): String {
        if (!configuredText.startsWith(LANGUAGE_PREFIX)) return configuredText
        return defaultText(configuredText.removePrefix(LANGUAGE_PREFIX))
    }

    private fun render(
        language: LanguageDefinition,
        key: String,
        replacements: Array<out Pair<String, Any?>>,
    ): String {
        val template = language.messages[key]
            ?: error("Language '${language.id}' is missing required text key '$key'.")
        return color(replacements.fold(template) { result, (name, value) ->
            result.replace("{$name}", value?.toString().orEmpty())
        })
    }

    private fun loadSettings() {
        val configured = config.requiredSection("languages").getKeys(false).associate { rawId ->
            val id = rawId.trim()
            val path = "languages.$rawId"
            val sourcePath = config.requiredString("$path.file")
            val source = languageSources.get()[sourcePath]
                ?: error("Language '$id' references an unsupported language file '$sourcePath'.")
            val aliases = config.requiredStringList("$path.aliases").map(::normalize).toSet()
            id to LanguageDefinition(
                id = id,
                displayName = config.requiredString("$path.display-name"),
                aliases = aliases,
                messages = flatten(source),
            )
        }
        require(configured.keys == setOf("zh_CN", "en_US")) {
            "language.yml must declare exactly zh_CN and en_US."
        }
        val referenceKeys = configured.getValue("zh_CN").messages.keys
        configured.values.forEach { language ->
            require(language.messages.keys == referenceKeys) {
                "Language '${language.id}' keys differ from zh_CN. Missing=" +
                    "${referenceKeys - language.messages.keys}, extra=${language.messages.keys - referenceKeys}"
            }
        }
        val requestedDefault = config.requiredString("default-language")
        require(requestedDefault in configured) { "Unknown default-language '$requestedDefault'." }
        defaultLanguage = requestedDefault
        settings.set(configured)
    }

    private fun loadLanguageSources() {
        releaseResourceFolder(LANGUAGE_DIRECTORY, false)
        val directory = File(getDataFolder(), LANGUAGE_DIRECTORY)
        require(directory.isDirectory) {
            "Language path '${directory.absolutePath}' must be a directory."
        }
        languageSources.set(
            LANGUAGE_FILES.associateWith { fileName -> loadLanguageFile(directory, fileName) }
                .mapKeys { (fileName, _) -> "$LANGUAGE_DIRECTORY/$fileName" },
        )
    }

    private fun loadLanguageFile(directory: File, fileName: String): Configuration {
        val file = File(directory, fileName)
        require(file.isFile) {
            "Language file '${file.absolutePath}' is missing or is not a regular file."
        }
        require(file.canRead()) { "Language file '${file.absolutePath}' is not readable." }
        // Parse the text directly instead of Configuration.loadFromFile. TabooLib's file
        // loader creates a second-based .bak file before throwing; a quick restart can then
        // collide with that backup and hide the actual YAML error behind "destination exists".
        val parsed = runCatching {
            Configuration.loadFromString(file.readText(Charsets.UTF_8))
        }.getOrElse { initialError ->
            val backup = uniqueBackupFile(directory, fileName)
            runCatching {
                Files.move(
                    file.toPath(),
                    backup.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }.getOrElse { recoveryError ->
                error(
                    "Unable to load language file '${file.absolutePath}': ${initialError.message}; " +
                        "automatic repair also failed: ${recoveryError.message}",
                )
            }
            warning(
                "Language file '${file.absolutePath}' was invalid and has been backed up to " +
                    "'${backup.absolutePath}'. The bundled default file was restored.",
            )
            val resourcePath = "$LANGUAGE_DIRECTORY/$fileName"
            val resource = LanguageModule::class.java.classLoader.getResourceAsStream(resourcePath)
                ?: error("Bundled language resource '$resourcePath' is missing.")
            resource.use { input ->
                val bytes = input.readBytes()
                val temporary = File(directory, ".$fileName.repair.tmp")
                runCatching {
                    temporary.writeBytes(bytes)
                    Files.move(
                        temporary.toPath(),
                        file.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                }.getOrElse { writeError ->
                    temporary.delete()
                    error("Unable to restore bundled language file '${file.absolutePath}': ${writeError.message}")
                }
                runCatching { Configuration.loadFromString(bytes.toString(Charsets.UTF_8)) }
                    .getOrElse { repairedError ->
                        error("Unable to load bundled language resource '$resourcePath': ${repairedError.message}")
                    }
            }
        }
        return synchronizeBundledKeys(parsed, directory, file, fileName)
    }

    /**
     * Existing servers keep their language files between plugin upgrades. Add only new
     * bundled leaf keys and preserve every administrator-edited value already present.
     * This is configuration synchronization, not a runtime fallback: rendering remains
     * strict and still throws when a key is absent from both the user file and bundle.
     */
    private fun synchronizeBundledKeys(
        current: Configuration,
        directory: File,
        file: File,
        fileName: String,
    ): Configuration {
        val resourcePath = "$LANGUAGE_DIRECTORY/$fileName"
        val resource = LanguageModule::class.java.classLoader.getResourceAsStream(resourcePath) ?: return current
        val bundled = resource.use { Configuration.loadFromString(it.readBytes().toString(Charsets.UTF_8)) }
        val currentKeys = flatten(current).keys
        val missing = flatten(bundled).filterKeys { it !in currentKeys }
        if (missing.isEmpty()) return current
        missing.forEach { (path, value) -> current.set(path, value) }
        val temporary = File(directory, ".${fileName}.sync.tmp")
        runCatching {
            current.saveToFile(temporary)
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }.getOrElse { error ->
            temporary.delete()
            error("Unable to synchronize language file '${file.absolutePath}': ${error.message}")
        }
        warning("Added ${missing.size} missing bundled language key(s) to '${file.name}'.")
        return current
    }

    private fun uniqueBackupFile(directory: File, fileName: String): File {
        val prefix = "$fileName.invalid-${System.currentTimeMillis()}"
        var candidate = File(directory, "$prefix.bak")
        var index = 1
        while (candidate.exists()) {
            candidate = File(directory, "$prefix-$index.bak")
            index++
        }
        return candidate
    }

    private fun flatten(source: Configuration): Map<String, String> {
        return (source as ConfigurationSection).getKeys(true).mapNotNull { path ->
            if (source.getConfigurationSection(path) != null) return@mapNotNull null
            path to (source.getString(path)
                ?: error("Language '${source.name}' path '$path' must be a string."))
        }.toMap().also { require(it.isNotEmpty()) { "Language '${source.name}' contains no text keys." } }
    }

    private fun normalize(value: String): String = value.trim().lowercase(Locale.ROOT)

    private const val LANGUAGE_PREFIX = "@lang:"
    private const val LANGUAGE_DIRECTORY = "languages"
    private const val CHINESE_FILE = "zh_CN.yml"
    private const val ENGLISH_FILE = "en_US.yml"
    private val LANGUAGE_FILES = listOf(CHINESE_FILE, ENGLISH_FILE)
}
