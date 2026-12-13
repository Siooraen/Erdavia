package com.erdavia.module.player

import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredDouble
import com.erdavia.util.ConfigurationUtil.requiredIntegerList
import com.erdavia.util.ConfigurationUtil.requiredLong
import com.erdavia.util.ConfigurationUtil.requiredSection
import com.erdavia.util.ConfigurationUtil.requiredString
import org.bukkit.Material
import org.bukkit.Sound
import taboolib.module.configuration.Configuration
import java.util.Locale

data class ProfileUiIconSettings(
    val material: Material,
    val customModelData: Int?,
)

data class ProfileSoundSettings(val enabled: Boolean, val sound: Sound, val volume: Float, val pitch: Float) {
    companion object {
        fun read(config: Configuration, path: String): ProfileSoundSettings {
            val enabled = config.requiredBoolean("$path.enabled")
            val sound = runCatching { Sound.valueOf(config.requiredString("$path.sound").uppercase(Locale.ROOT)) }
                .getOrElse { error("Unknown Profile UI sound at $path.sound") }
            val volume = config.requiredDouble("$path.volume").toFloat()
            val pitch = config.requiredDouble("$path.pitch").toFloat()
            require(volume >= 0f && pitch > 0f) { "Profile UI sound volume must be non-negative and pitch positive: $path" }
            return ProfileSoundSettings(enabled, sound, volume, pitch)
        }
    }
}

data class ProfileClassIconSettings(
    val slot: Int,
    val icon: ProfileUiIconSettings,
)

data class ProfileBlindnessSettings(
    val enabled: Boolean,
    val amplifier: Int,
)

data class ProfileUiSettings(
    val rows: Int,
    val profileSlots: List<Int>,
    val createSlot: Int,
    val infoSlot: Int,
    val createIcon: ProfileUiIconSettings,
    val infoIcon: ProfileUiIconSettings,
    val classRows: Int,
    val classIcons: Map<PlayerClass, ProfileClassIconSettings>,
    val classBackSlot: Int,
    val classBackIcon: ProfileUiIconSettings,
    val deleteRows: Int,
    val deletePreviewSlot: Int,
    val deleteConfirmSlot: Int,
    val deleteCancelSlot: Int,
    val deleteConfirmIcon: ProfileUiIconSettings,
    val deleteCancelIcon: ProfileUiIconSettings,
    val blindness: ProfileBlindnessSettings?,
    val sounds: Map<String, ProfileSoundSettings>,
)

data class PlayerSettings(
    val defaultMaxHealth: Double,
    val defaultMaxMana: Double,
    val defaultMaxStamina: Double,
    val defaultSkillPoints: Map<String, Int>,
    val maximumProfiles: Int,
    val profileNameMaximumLength: Int,
    val profileUi: ProfileUiSettings,
    val trash: ProfileTrashSettings,
    val autosaveEnabled: Boolean,
    val autosavePeriodTicks: Long,
    val staminaEnabled: Boolean,
    val staminaDrain: Double,
    val staminaRegeneration: Double,
    val staminaPeriodTicks: Long,
) {

    companion object {

        fun from(config: Configuration): PlayerSettings {
            val defaultMaxHealth = config.requiredDouble("defaults.max-health")
            val defaultMaxMana = config.requiredDouble("defaults.max-mana")
            val defaultMaxStamina = config.requiredDouble("defaults.max-stamina")
            val defaultSkillPoints = config.requiredSection("defaults.skill-points").getKeys(false).associate { rawId ->
                val id = rawId.trim().uppercase()
                val value = config.get("defaults.skill-points.$rawId") as? Number
                    ?: error("player.yml defaults.skill-points.$rawId must be an integer.")
                val points = value.toLong()
                require(value.toDouble() == points.toDouble() && points in 0..Int.MAX_VALUE.toLong()) {
                    "player.yml defaults.skill-points.$rawId must be a non-negative integer."
                }
                id to points.toInt()
            }
            require(defaultSkillPoints.isNotEmpty()) { "player.yml defaults.skill-points must not be empty." }
            val maximumProfiles = config.requiredLong("profiles.maximum-count")
            val profileNameMaximumLength = config.requiredLong("profiles.name-maximum-length")
            require(maximumProfiles in 1..100) { "player.yml profiles.maximum-count must be between 1 and 100." }
            require(profileNameMaximumLength in 1..128) {
                "player.yml profiles.name-maximum-length must be between 1 and 128."
            }
            val profileUi = loadProfileUi(config, maximumProfiles.toInt())
            val trash = ProfileTrashSettings.read(config)
            require(trash.entrySlot in 0 until profileUi.rows * 9 &&
                trash.entrySlot !in profileUi.profileSlots &&
                trash.entrySlot != profileUi.createSlot && trash.entrySlot != profileUi.infoSlot) {
                "player.yml profiles.ui.trash.entry-slot overlaps another button or is outside the menu."
            }
            val autosavePeriodTicks = config.requiredLong("autosave.period-ticks")
            val staminaDrain = config.requiredDouble("stamina.drain-per-period")
            val staminaRegeneration = config.requiredDouble("stamina.regeneration-per-period")
            val staminaPeriodTicks = config.requiredLong("stamina.period-ticks")
            require(defaultMaxMana.isFinite() && defaultMaxMana >= 0.0) {
                "player.yml defaults.max-mana must be a finite non-negative number."
            }
            require(defaultMaxHealth.isFinite() && defaultMaxHealth >= 1.0) {
                "player.yml defaults.max-health must be a finite number of at least 1."
            }
            require(defaultMaxStamina.isFinite() && defaultMaxStamina >= 0.0) {
                "player.yml defaults.max-stamina must be a finite non-negative number."
            }
            require(autosavePeriodTicks >= 20L) { "player.yml autosave.period-ticks must be at least 20." }
            require(staminaDrain.isFinite() && staminaDrain >= 0.0) {
                "player.yml stamina.drain-per-period must be a finite non-negative number."
            }
            require(staminaRegeneration.isFinite() && staminaRegeneration >= 0.0) {
                "player.yml stamina.regeneration-per-period must be a finite non-negative number."
            }
            require(staminaPeriodTicks >= 1L) { "player.yml stamina.period-ticks must be positive." }
            return PlayerSettings(
                defaultMaxHealth = defaultMaxHealth,
                defaultMaxMana = defaultMaxMana,
                defaultMaxStamina = defaultMaxStamina,
                defaultSkillPoints = defaultSkillPoints,
                maximumProfiles = maximumProfiles.toInt(),
                profileNameMaximumLength = profileNameMaximumLength.toInt(),
                profileUi = profileUi,
                trash = trash,
                autosaveEnabled = config.requiredBoolean("autosave.enabled"),
                autosavePeriodTicks = autosavePeriodTicks,
                staminaEnabled = config.requiredBoolean("stamina.enabled"),
                staminaDrain = staminaDrain,
                staminaRegeneration = staminaRegeneration,
                staminaPeriodTicks = staminaPeriodTicks,
            )
        }

        private fun loadProfileUi(config: Configuration, maximumProfiles: Int): ProfileUiSettings {
            val rows = requiredRows(config, "profiles.ui.rows")
            val profileSlots = config.requiredIntegerList("profiles.ui.profile-slots")
            require(profileSlots.size >= maximumProfiles) {
                "player.yml profiles.ui.profile-slots must contain at least profiles.maximum-count slots."
            }
            validateSlots(profileSlots, rows, "profiles.ui.profile-slots")
            val createSlot = requiredSlot(config, "profiles.ui.create-slot", rows)
            val infoSlot = requiredSlot(config, "profiles.ui.info-slot", rows)
            require(createSlot !in profileSlots && infoSlot !in profileSlots && createSlot != infoSlot) {
                "player.yml profile list action slots must not overlap profile-slots."
            }

            val classRows = requiredRows(config, "profiles.ui.class-selection.rows")
            val classIcons = PlayerClass.entries.associateWith { playerClass ->
                val path = "profiles.ui.class-selection.classes.${playerClass.id}"
                ProfileClassIconSettings(
                    slot = requiredSlot(config, "$path.slot", classRows),
                    icon = loadIcon(config, path),
                )
            }
            require(classIcons.values.map(ProfileClassIconSettings::slot).distinct().size == classIcons.size) {
                "player.yml class selection slots must be unique."
            }
            val classBackSlot = requiredSlot(config, "profiles.ui.class-selection.back-slot", classRows)
            require(classBackSlot !in classIcons.values.map(ProfileClassIconSettings::slot)) {
                "player.yml profiles.ui.class-selection.back-slot overlaps a class slot."
            }

            val deleteRows = requiredRows(config, "profiles.ui.delete-confirmation.rows")
            val deletePreviewSlot = requiredSlot(config, "profiles.ui.delete-confirmation.preview-slot", deleteRows)
            val deleteConfirmSlot = requiredSlot(config, "profiles.ui.delete-confirmation.confirm-slot", deleteRows)
            val deleteCancelSlot = requiredSlot(config, "profiles.ui.delete-confirmation.cancel-slot", deleteRows)
            require(setOf(deletePreviewSlot, deleteConfirmSlot, deleteCancelSlot).size == 3) {
                "player.yml delete confirmation slots must be unique."
            }

            val blindness = if (config.getConfigurationSection("profiles.ui.blindness") == null) {
                null
            } else {
                val enabled = config.requiredBoolean("profiles.ui.blindness.enabled")
                val amplifier = config.requiredLong("profiles.ui.blindness.amplifier")
                require(amplifier in 0..255) {
                    "player.yml profiles.ui.blindness.amplifier must be between 0 and 255."
                }
                ProfileBlindnessSettings(enabled, amplifier.toInt())
            }

            val soundKeys = listOf(
                "profile-select", "profile-rename", "profile-delete", "create", "info", "trash",
                "class-select", "class-back", "delete-confirm", "delete-cancel", "trash-restore",
                "trash-previous", "trash-next", "trash-back",
            )
            val sounds = soundKeys.associateWith { key -> ProfileSoundSettings.read(config, "profiles.ui.sounds.$key") }

            return ProfileUiSettings(
                rows = rows,
                profileSlots = profileSlots,
                createSlot = createSlot,
                infoSlot = infoSlot,
                createIcon = loadIcon(config, "profiles.ui.create-icon"),
                infoIcon = loadIcon(config, "profiles.ui.info-icon"),
                classRows = classRows,
                classIcons = classIcons,
                classBackSlot = classBackSlot,
                classBackIcon = loadIcon(config, "profiles.ui.class-selection.back-icon"),
                deleteRows = deleteRows,
                deletePreviewSlot = deletePreviewSlot,
                deleteConfirmSlot = deleteConfirmSlot,
                deleteCancelSlot = deleteCancelSlot,
                deleteConfirmIcon = loadIcon(config, "profiles.ui.delete-confirmation.confirm-icon"),
                deleteCancelIcon = loadIcon(config, "profiles.ui.delete-confirmation.cancel-icon"),
                blindness = blindness,
                sounds = sounds,
            )
        }

        private fun loadIcon(config: Configuration, path: String): ProfileUiIconSettings {
            val materialName = config.requiredString("$path.material").uppercase(Locale.ROOT)
            val material = Material.matchMaterial(materialName)
                ?: error("player.yml $path.material contains unknown material '$materialName'.")
            val model = config.get("$path.custom-model-data") as? Number
                ?: error("player.yml $path.custom-model-data must be an integer.")
            val modelValue = model.toLong()
            require(model.toDouble() == modelValue.toDouble() && modelValue in 0..Int.MAX_VALUE.toLong()) {
                "player.yml $path.custom-model-data must be a non-negative integer."
            }
            return ProfileUiIconSettings(material, modelValue.toInt().takeIf { it > 0 })
        }

        private fun requiredRows(config: Configuration, path: String): Int {
            val rows = config.requiredLong(path)
            require(rows in 1..6) { "player.yml $path must be between 1 and 6." }
            return rows.toInt()
        }

        private fun requiredSlot(config: Configuration, path: String, rows: Int): Int {
            val slot = config.requiredLong(path)
            require(slot in 0 until rows * 9) { "player.yml $path is outside the configured inventory." }
            return slot.toInt()
        }

        private fun validateSlots(slots: List<Int>, rows: Int, path: String) {
            require(slots.isNotEmpty() && slots.distinct().size == slots.size) {
                "player.yml $path must contain unique slots."
            }
            require(slots.all { it in 0 until rows * 9 }) {
                "player.yml $path contains a slot outside the configured inventory."
            }
        }

    }
}
