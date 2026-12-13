package com.erdavia.module.item

import com.erdavia.module.language.LanguageModule
import com.erdavia.module.player.Player
import com.erdavia.module.player.PlayerModule
import org.bukkit.ChatColor
import java.util.UUID

object ItemRequirementRenderer {

    fun render(requirements: ItemRequirements, viewerId: UUID?): List<String> {
        if (requirements.isEmpty) return emptyList()
        val settings = ItemModule.settings.requirements
        val player = viewerId?.let { PlayerModule[it] }
        val levelLine = requirements.level.takeIf { it > 0 }?.let { required ->
            line(
                settings.display.levelLine,
                satisfied = player?.level?.let { it >= required } == true,
                viewerId = viewerId,
                "required-level" to required,
                "current-level" to (player?.level ?: 0),
            )
        }
        val classLine = requirements.classes.takeIf(Set<String>::isNotEmpty)?.let { required ->
            val separator = LanguageModule.resolve(viewerId, settings.display.classSeparator)
            val classNameColor = classNameColor(settings.display.classLine, viewerId)
            // The separator is intentionally gray in the default configuration. A
            // legacy implementation inserted it between already-resolved names, so
            // its color leaked into every class after the first one (for example the
            // second name in "Shaman/Mage" became gray). Reset the name color after
            // every separator so all class names use the color selected by the
            // class-line template, while still allowing a localized class name to
            // contain its own explicit color codes.
            val names = required.map { id ->
                settings.classes[id]?.displayName?.let { LanguageModule.resolve(viewerId, it) } ?: id
            }.joinToString(separator + classNameColor)
            val current = player?.playerClass?.id
            line(
                settings.display.classLine,
                satisfied = current in required,
                viewerId = viewerId,
                "classes" to names,
                "class-ids" to required.sorted().joinToString(","),
                "current-class" to className(settings, current, viewerId),
                "current-class-id" to current.orEmpty(),
            )
        }
        val skillLines = requirements.skillPoints.entries.sortedBy(Map.Entry<String, Int>::key).map { (id, required) ->
            val current = player?.skillPoints(id) ?: 0
            val name = settings.skills.getValue(id).displayName
            line(
                settings.display.skillLine,
                satisfied = current >= required,
                viewerId = viewerId,
                "skill" to LanguageModule.resolve(viewerId, name),
                "skill-id" to id,
                "required-points" to required,
                "current-points" to current,
            )
        }
        return settings.display.lore.flatMap { configured ->
            when {
                configured.contains("{level-requirement}") ->
                    levelLine?.let { listOf(configured.replace("{level-requirement}", it)) }.orEmpty()
                configured.contains("{class-requirement}") ->
                    classLine?.let { listOf(configured.replace("{class-requirement}", it)) }.orEmpty()
                configured.contains("{skill-requirements}") ->
                    skillLines.map { configured.replace("{skill-requirements}", it) }
                else -> listOf(LanguageModule.resolve(viewerId, configured))
            }
        }
    }

    fun isSatisfied(requirements: ItemRequirements, player: Player): Boolean {
        if (player.level < requirements.level) return false
        if (requirements.classes.isNotEmpty() && player.playerClass.id !in requirements.classes) return false
        return requirements.skillPoints.all { (id, required) -> player.skillPoints(id) >= required }
    }

    private fun line(
        template: String,
        satisfied: Boolean,
        viewerId: UUID?,
        vararg replacements: Pair<String, Any?>,
    ): String {
        val display = ItemModule.settings.requirements.display
        val icon = LanguageModule.resolve(
            viewerId,
            if (satisfied) display.satisfiedIcon else display.unsatisfiedIcon,
        )
        return replacements.fold(LanguageModule.resolve(viewerId, template).replace("{status}", icon)) {
                result, (key, value) -> result.replace("{$key}", value?.toString().orEmpty())
        }
    }

    private fun className(
        settings: ItemRequirementSettings,
        id: String?,
        viewerId: UUID?,
    ): String {
        if (id == null) return ""
        return settings.classes[id]?.displayName?.let { LanguageModule.resolve(viewerId, it) } ?: id
    }

    /** Finds the color immediately before {classes} in the configured line. */
    private fun classNameColor(template: String, viewerId: UUID?): String {
        val resolved = LanguageModule.resolve(viewerId, template)
        val prefix = resolved.substringBefore("{classes}", resolved)
        return COLOR_CODE.findAll(prefix).lastOrNull()?.value ?: ChatColor.WHITE.toString()
    }

    private val COLOR_CODE = Regex("§(?:[0-9a-fk-or]|x(?:§[0-9a-f]){6})", RegexOption.IGNORE_CASE)
}
