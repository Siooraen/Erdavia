package com.erdavia.module.badge

import com.erdavia.module.language.LanguageModule
import java.util.UUID

object BadgeLoreRenderer {

    private val placeholder = Regex("\\{([a-zA-Z0-9_-]+)}")

    fun render(template: List<String>, badge: BadgeDefinition, rarity: BadgeRarity, viewerId: UUID?): List<String> {
        return template.flatMap { line ->
            val localized = LanguageModule.resolve(viewerId, line)
            if (containsLorePlaceholder(localized)) {
                badge.lore.map { loreLine -> replace(localized, badge, rarity, loreLine, viewerId) }
            } else {
                listOf(replace(localized, badge, rarity, null, viewerId))
            }
        }
    }

    private fun containsLorePlaceholder(line: String): Boolean {
        return placeholder.findAll(line).any { it.groupValues[1].isLorePlaceholder() }
    }

    private fun replace(
        line: String,
        badge: BadgeDefinition,
        rarity: BadgeRarity,
        loreLine: String?,
        viewerId: UUID?,
    ): String {
        return placeholder.replace(line) { match ->
            when (match.groupValues[1].lowercase()) {
                "name" -> LanguageModule.resolve(viewerId, badge.name)
                "id" -> badge.id
                "lore", "badge-lore", "badge_lore" -> loreLine?.let { LanguageModule.resolve(viewerId, it) }.orEmpty()
                "rarity" -> LanguageModule.resolve(viewerId, rarity.displayName)
                "rarity-id", "rarity_id" -> rarity.id
                "rarity-color", "rarity_color" -> rarity.color
                "obtain-method", "obtain_method" -> LanguageModule.resolve(viewerId, badge.obtainMethod)
                "custom-model-data", "custom_model_data" -> badge.customModelData?.toString().orEmpty()
                else -> match.value
            }
        }
    }

    private fun String.isLorePlaceholder(): Boolean {
        return equals("lore", ignoreCase = true) ||
            equals("badge-lore", ignoreCase = true) ||
            equals("badge_lore", ignoreCase = true)
    }
}
