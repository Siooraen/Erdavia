package com.erdavia.module.language

import com.erdavia.core.module.ErdaviaModule
import com.erdavia.module.player.PlayerModule
import com.erdavia.util.CommandUtil.color
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import taboolib.common.platform.function.getDataFolder
import taboolib.module.configuration.Config
import taboolib.module.configuration.Configuration
import java.util.UUID

object LanguageModule : ErdaviaModule {
    override val id = "language"

    @Config("language.yml")
    lateinit var config: Configuration
        private set

    private val files by lazy { LanguageFiles(getDataFolder()) }

    @Volatile
    private lateinit var catalog: LanguageCatalog

    override fun enable() {
        catalog = files.load(config, initial = true)
    }

    override fun reload() {
        config.reload()
        catalog = files.load(config, initial = false)
    }

    override fun disable() = Unit

    fun languageIds(): List<String> = catalog.ids

    fun suggestions(): List<String> = catalog.suggestions

    fun selected(player: Player): String = selected(player.uniqueId)

    fun selected(playerId: UUID): String = forPlayer(playerId).id

    fun defaultLanguageId(): String = catalog.defaultId

    fun requireKeys(keys: Collection<String>) = catalog.requireKeys(keys)

    fun canonicalId(input: String): String? = catalog.canonicalId(input)

    fun definition(player: Player): LanguageDefinition = forPlayer(player.uniqueId)

    fun definition(id: String): LanguageDefinition =
        catalog.languages[id] ?: error("Unknown language '$id'.")

    fun select(player: Player, language: LanguageDefinition): Boolean {
        if (!PlayerModule.setLanguage(player, language.id)) return false
        player.updateInventory()
        return true
    }

    fun text(sender: CommandSender?, key: String, vararg replacements: Pair<String, Any?>): String =
        render((sender as? Player)?.uniqueId, key, replacements)

    fun text(playerId: UUID?, key: String, vararg replacements: Pair<String, Any?>): String =
        render(playerId, key, replacements)

    fun defaultText(key: String, vararg replacements: Pair<String, Any?>): String =
        render(null, key, replacements)

    fun resolve(sender: CommandSender?, configuredText: String): String =
        resolve((sender as? Player)?.uniqueId, configuredText)

    fun resolve(playerId: UUID?, configuredText: String): String =
        if (configuredText.startsWith(PREFIX)) text(playerId, configuredText.removePrefix(PREFIX)) else configuredText

    fun resolveDefault(configuredText: String): String = resolve(playerId = null, configuredText = configuredText)

    /** Validate all edited locales together. Publish only after the caller has committed the item definition. */
    internal fun prepareItemMessages(changes: Map<String, Map<String, String>>): () -> Unit {
        if (changes.isEmpty()) return {}
        val updated = catalog.withItemMessages(changes)
        return { catalog = updated }
    }

    private fun forPlayer(playerId: UUID?): LanguageDefinition =
        catalog.selected(playerId?.let(PlayerModule::language))

    private fun render(playerId: UUID?, key: String, values: Array<out Pair<String, Any?>>): String {
        val message = forPlayer(playerId).format(key, values)
        return if ('&' in message) color(message) else message
    }

    private const val PREFIX = "@lang:"
}
