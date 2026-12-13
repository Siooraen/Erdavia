package com.erdavia.module.guild

import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredInt
import com.erdavia.util.ConfigurationUtil.requiredLong
import com.erdavia.util.ConfigurationUtil.requiredSection
import com.erdavia.util.ConfigurationUtil.requiredString
import com.erdavia.util.ConfigurationUtil.requiredStringList
import org.bukkit.Material
import org.bukkit.Sound
import taboolib.module.configuration.Configuration

data class GuildIconSettings(
    val material: Material,
    val customModelData: Int?,
    val name: String,
    val lore: List<String>,
) {
    companion object {
        fun read(config: Configuration, path: String): GuildIconSettings {
            val material = Material.matchMaterial(config.requiredString("$path.material"))
                ?: error("Unknown Guild UI material at $path.material")
            require(!material.isAir && material.isItem) { "Guild UI material cannot be air: $path.material" }
            val model = config.requiredInt("$path.custom-model-data")
            require(model >= 0)
            return GuildIconSettings(material, model.takeIf { it > 0 }, config.requiredString("$path.name"),
                config.requiredStringList("$path.lore"))
        }
    }
}

data class GuildButtonSettings(val enabled: Boolean, val slot: Int, val icon: GuildIconSettings)

data class GuildScreenSettings(
    val title: String,
    val rows: Int,
    val buttons: Map<String, GuildButtonSettings>,
    val contentSlots: List<Int> = emptyList(),
) {
    fun button(id: String): GuildButtonSettings = buttons[id] ?: error("Missing Guild UI button '$id'.")
}

data class GuildSoundSettings(val enabled: Boolean, val sound: Sound, val volume: Float, val pitch: Float) {
    companion object {
        fun read(config: Configuration, path: String): GuildSoundSettings {
            val enabled = config.requiredBoolean("$path.enabled")
            val sound = runCatching { Sound.valueOf(config.requiredString("$path.sound").uppercase()) }
                .getOrElse { error("Unknown Guild sound at $path.sound") }
            val volume = config.getString("$path.volume")?.toFloatOrNull() ?: config.getDouble("$path.volume").toFloat()
            val pitch = config.getString("$path.pitch")?.toFloatOrNull() ?: config.getDouble("$path.pitch").toFloat()
            require(volume >= 0f && pitch > 0f)
            return GuildSoundSettings(enabled, sound, volume, pitch)
        }
    }
}

data class GuildUiSettings(
    val main: GuildScreenSettings,
    val info: GuildScreenSettings,
    val members: GuildScreenSettings,
    val vault: GuildScreenSettings,
    val banner: GuildScreenSettings,
    val bannerColors: GuildScreenSettings,
    val bannerPatterns: GuildScreenSettings,
    val bannerPatternColors: GuildScreenSettings,
    val logs: GuildScreenSettings,
    val bannerLayerSlots: List<Int>,
    val memberIcon: GuildIconSettings,
    val lockedRowIcon: GuildIconSettings,
    val layerIcon: GuildIconSettings,
    val bannerColorIcon: GuildIconSettings,
    val bannerPatternIcon: GuildIconSettings,
    val bannerPatternColorIcon: GuildIconSettings,
    val logIcons: Map<String, GuildIconSettings>,
    val buttonSounds: Map<String, GuildSoundSettings>,
    val sounds: Map<String, GuildSoundSettings>,
) {
    companion object {
        private fun screen(config: Configuration, path: String, actions: Set<String>, content: Boolean = false): GuildScreenSettings {
            val rows = config.requiredInt("$path.rows")
            require(rows in 1..6)
            val contentSlots = if (content) config.getIntegerList("$path.content-slots") else emptyList()
            require(contentSlots.distinct().size == contentSlots.size && contentSlots.all { it in 0 until rows * 9 })
            val section = config.requiredSection("$path.buttons")
            val buttons = section.getKeys(false).associate { key ->
                val p = "$path.buttons.$key"
                val enabled = config.requiredBoolean("$p.enabled")
                val slot = config.requiredInt("$p.slot")
                require(slot in 0 until rows * 9 && (!enabled || slot !in contentSlots))
                val action = config.requiredString("$p.action")
                require(action in actions) { "Unknown Guild UI action '$action' at $p.action" }
                key to GuildButtonSettings(enabled, slot, GuildIconSettings.read(config, p))
            }
            val active = buttons.values.filter { it.enabled }
            require(active.map { it.slot }.distinct().size == active.size)
            return GuildScreenSettings(config.requiredString("$path.title"), rows, buttons, contentSlots)
        }

        fun from(config: Configuration, maximumRows: Int): GuildUiSettings {
            val logIcons = config.requiredSection("ui.logs.log-icons").getKeys(false).associateWith { key ->
                GuildIconSettings.read(config, "ui.logs.log-icons.$key")
            }
            val sounds = config.requiredSection("ui.vault.operation-sounds").getKeys(false).associateWith { key ->
                GuildSoundSettings.read(config, "ui.vault.operation-sounds.$key")
            }
            val buttonSounds = config.requiredSection("ui.sounds.buttons").getKeys(false).associateWith { key ->
                GuildSoundSettings.read(config, "ui.sounds.buttons.$key")
            }
            return GuildUiSettings(
                main = screen(config, "ui.main", setOf("info", "members", "vault", "banner", "logs", "close")),
                info = screen(config, "ui.info", setOf("back"), true),
                members = screen(config, "ui.members", setOf("back"), true),
                vault = screen(config, "ui.vault", setOf("switch", "logs", "back"), true),
                banner = screen(config, "ui.banner", setOf("base-color", "preview", "confirm", "cancel")),
                bannerColors = screen(config, "ui.banner-colors", setOf("back"), true),
                bannerPatterns = screen(config, "ui.banner-patterns", setOf("clear", "back"), true),
                bannerPatternColors = screen(config, "ui.banner-pattern-colors", setOf("back"), true),
                logs = screen(config, "ui.logs", setOf("back"), true),
                bannerLayerSlots = config.getIntegerList("ui.banner.layer-slots"),
                memberIcon = GuildIconSettings.read(config, "ui.members.member-icon"),
                lockedRowIcon = GuildIconSettings.read(config, "ui.vault.locked-row-icon"),
                layerIcon = GuildIconSettings.read(config, "ui.banner.layer-icon"),
                bannerColorIcon = GuildIconSettings.read(config, "ui.banner-colors.entry-icon"),
                bannerPatternIcon = GuildIconSettings.read(config, "ui.banner-patterns.entry-icon"),
                bannerPatternColorIcon = GuildIconSettings.read(config, "ui.banner-pattern-colors.entry-icon"),
                logIcons = logIcons,
                buttonSounds = buttonSounds,
                sounds = sounds,
            ).also {
                require(it.vault.rows > maximumRows) { "Guild UI vault rows must exceed maximum vault content rows." }
                require(it.vault.contentSlots.size == maximumRows * 9)
                require(it.logs.contentSlots.isNotEmpty())
                require(it.info.contentSlots.size == 1)
                require(it.bannerColors.contentSlots.size >= GuildBannerCatalog.colors.size)
                require(it.bannerPatternColors.contentSlots.size >= GuildBannerCatalog.colors.size)
                require(it.bannerPatterns.contentSlots.size >= GuildBannerCatalog.patterns.count { pattern ->
                    pattern != org.bukkit.block.banner.PatternType.BASE
                }) { "Guild pattern menu does not have enough content slots for every banner pattern." }
                require(it.banner.rows >= 4 && it.bannerPatterns.rows >= 6)
                require(it.bannerLayerSlots.size == 6 && it.bannerLayerSlots.distinct().size == 6 &&
                    it.bannerLayerSlots.all { slot -> slot in 0 until it.banner.rows * 9 })
                val requiredLogIcons = GuildLogType.entries
                    .filterNot { type -> type == GuildLogType.DEPOSIT || type == GuildLogType.WITHDRAW }
                    .mapTo(mutableSetOf()) { type -> type.name.lowercase() }
                    .apply {
                        GuildVaultKind.entries.forEach { vault ->
                            add("vault-deposit-${vault.name.lowercase()}")
                            add("vault-withdraw-${vault.name.lowercase()}")
                        }
                    }
                require("default" in it.logIcons && requiredLogIcons.all(it.logIcons::containsKey)) {
                    "Guild log-icons must configure default and every Guild log type."
                }
            }
        }
    }
}

data class GuildLevelSettings(
    val fromLevel: Int,
    val toLevel: Int,
    val experiencePerLevel: Long,
    val maximumMembers: Int,
    val publicVaultRows: Int,
    val officerVaultRows: Int,
)

data class GuildSettings(
    val enabled: Boolean,
    val nameMinimumLength: Int,
    val nameMaximumLength: Int,
    val tagMinimumLength: Int,
    val tagMaximumLength: Int,
    val maximumLogs: Int,
    val invitationLifetimeMillis: Long,
    val vaultMaximumRows: Int,
    val levelSettings: List<GuildLevelSettings>,
    val defaultBannerColor: org.bukkit.DyeColor,
    val ui: GuildUiSettings,
) {
    fun level(level: Int): GuildLevelSettings = levelSettings.first { level in it.fromLevel..it.toLevel }
    val maximumLevel: Int get() = levelSettings.maxOf { it.toLevel }

    companion object {
        fun from(config: Configuration): GuildSettings {
            val levelSection = config.requiredSection("guild-levels")
            val levels = levelSection.getKeys(false).map { key ->
                val path = "guild-levels.$key"
                GuildLevelSettings(
                    fromLevel = config.requiredInt("$path.from"),
                    toLevel = config.requiredInt("$path.to"),
                    experiencePerLevel = config.requiredLong("$path.experience-per-level"),
                    maximumMembers = config.requiredInt("$path.maximum-members"),
                    publicVaultRows = config.requiredInt("$path.public-vault-rows"),
                    officerVaultRows = config.requiredInt("$path.officer-vault-rows"),
                ).also {
                    require(it.fromLevel >= 1 && it.toLevel >= it.fromLevel && it.experiencePerLevel > 0L &&
                        it.maximumMembers > 0 && it.publicVaultRows in 1..6 && it.officerVaultRows in 1..6)
                }
            }.sortedBy { it.fromLevel }
            require(levels.isNotEmpty()) { "guild.yml guild-levels must not be empty." }
            require(levels.first().fromLevel == 1 && levels.zipWithNext().all { it.first.toLevel + 1 == it.second.fromLevel }) {
                "guild.yml guild-levels must cover contiguous levels starting at 1."
            }
            val result = GuildSettings(
                enabled = config.requiredBoolean("enabled"),
                nameMinimumLength = config.requiredInt("name.minimum-length"),
                nameMaximumLength = config.requiredInt("name.maximum-length"),
                tagMinimumLength = config.requiredInt("tag.minimum-length"),
                tagMaximumLength = config.requiredInt("tag.maximum-length"),
                maximumLogs = config.requiredInt("logs.maximum"),
                invitationLifetimeMillis = Math.multiplyExact(config.requiredLong("invitation-lifetime-seconds"), 1000L),
                vaultMaximumRows = config.requiredInt("vault.maximum-rows"),
                levelSettings = levels,
                defaultBannerColor = runCatching { org.bukkit.DyeColor.valueOf(config.requiredString("banner.default-color").uppercase()) }
                    .getOrElse { error("Unknown guild banner default color.") },
                ui = GuildUiSettings.from(config, config.requiredInt("vault.maximum-rows")),
            ).also {
                require(it.nameMinimumLength in 1..128 && it.nameMaximumLength >= it.nameMinimumLength)
                require(it.tagMinimumLength == 3 && it.tagMaximumLength == 4)
                require(it.invitationLifetimeMillis > 0L)
                require(it.vaultMaximumRows in 1..5 &&
                    it.levelSettings.all { level ->
                        level.publicVaultRows <= it.vaultMaximumRows && level.officerVaultRows <= it.vaultMaximumRows
                    })
                require(it.levelSettings.zipWithNext().all { (before, after) ->
                    after.maximumMembers >= before.maximumMembers &&
                        after.publicVaultRows >= before.publicVaultRows &&
                        after.officerVaultRows >= before.officerVaultRows
                }) { "guild.yml level member and vault limits cannot decrease." }
                require(it.maximumLogs > 0)
            }
            return result
        }
    }
}
