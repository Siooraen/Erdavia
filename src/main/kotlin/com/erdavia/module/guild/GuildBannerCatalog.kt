package com.erdavia.module.guild

import org.bukkit.DyeColor
import org.bukkit.Registry
import org.bukkit.block.banner.PatternType
import java.util.Locale

/**
 * Stable view of the Bukkit banner registry used by the Guild module.
 *
 * PatternType#getKeyOrThrow is not available on Paper 26.1.2. PatternType is
 * Keyed on every supported 26.1 server, so its Bukkit key is the compatible
 * source for configuration and language paths.
 */
internal object GuildBannerCatalog {
    val colors: List<DyeColor> = DyeColor.entries.toList()
    val patterns: List<PatternType> by lazy {
        Registry.BANNER_PATTERN.toList()
    }

    fun colorLanguageKey(color: DyeColor): String =
        "guild.banner.colors.${color.name.lowercase(Locale.ROOT)}"

    @Suppress("DEPRECATION")
    fun patternLanguageKey(pattern: PatternType): String =
        "guild.banner.patterns.${pattern.key.key}"
}
