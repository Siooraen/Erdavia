package com.erdavia.module.level

import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredDouble
import com.erdavia.util.ConfigurationUtil.requiredInt
import com.erdavia.util.ConfigurationUtil.requiredLong
import com.erdavia.util.ConfigurationUtil.requiredMapList
import com.erdavia.util.ConfigurationUtil.requiredSection
import com.erdavia.util.ConfigurationUtil.requiredString
import taboolib.module.configuration.Configuration
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.pow

data class LevelSettings(
    val enabled: Boolean,
    val minimumLevel: Int,
    val maximumLevel: Int,
    val experienceCurve: ExperienceCurve,
    val vanillaBar: VanillaBarSettings,
    val commonLevelUpEffects: List<LevelUpEffect>,
    val specificLevelUpEffects: Map<Int, List<LevelUpEffect>>,
) {

    private val experienceRequirements: Map<Int, Long> =
        (minimumLevel until maximumLevel).associateWith { level ->
            experienceCurve.required(level, minimumLevel)
        }

    fun requiredExperience(level: Int): Long {
        require(level in minimumLevel until maximumLevel) {
            "Level $level has no next-level experience requirement."
        }
        return experienceRequirements.getValue(level)
    }

    fun levelUpEffects(level: Int): List<LevelUpEffect> {
        return commonLevelUpEffects + specificLevelUpEffects[level].orEmpty()
    }

    companion object {

        fun from(config: Configuration): LevelSettings {
            val minimum = config.requiredInt("minimum-level")
            val maximum = config.requiredInt("maximum-level")
            require(minimum >= 0) { "level.yml minimum-level must be zero or positive." }
            require(maximum > minimum) { "level.yml maximum-level must be greater than minimum-level." }
            val curve = when (config.requiredString("experience.mode").uppercase(Locale.ROOT)) {
                "TABLE" -> loadTable(config, minimum, maximum)
                "FUNCTION" -> loadFunction(config)
                "FORMULA" -> FormulaExperienceCurve(
                    minimumLevel = minimum,
                    maximumLevel = maximum,
                    formula = LevelFormula.compile(config.requiredString("experience.formula")),
                )
                "SEGMENTED" -> loadSegmented(config, minimum, maximum)
                else -> error("level.yml experience.mode must be TABLE, FUNCTION, FORMULA, or SEGMENTED.")
            }
            val maxProgress = config.requiredDouble("vanilla-bar.max-level-progress")
            require(maxProgress.isFinite() && maxProgress in 0.0..1.0) {
                "level.yml vanilla-bar.max-level-progress must be between 0.0 and 1.0."
            }
            return LevelSettings(
                enabled = config.requiredBoolean("enabled"),
                minimumLevel = minimum,
                maximumLevel = maximum,
                experienceCurve = curve,
                vanillaBar = VanillaBarSettings(
                    enabled = config.requiredBoolean("vanilla-bar.enabled"),
                    captureVanillaExperience = config.requiredBoolean("vanilla-bar.capture-vanilla-experience"),
                    maxLevelProgress = maxProgress.toFloat(),
                ),
                commonLevelUpEffects = loadEffects(config, "level-up.effects"),
                specificLevelUpEffects = loadSpecificEffects(config, minimum, maximum),
            )
        }

        private fun loadTable(config: Configuration, minimum: Int, maximum: Int): ExperienceCurve {
            val section = config.requiredSection("experience.table")
            val values = section.getKeys(false).associate { rawLevel ->
                val level = rawLevel.toIntOrNull()
                    ?: error("level.yml experience.table key '$rawLevel' must be an integer level.")
                val value = config.requiredLong("experience.table.$rawLevel")
                require(value > 0L) { "Experience required for level $level must be positive." }
                level to value
            }
            val expected = (minimum until maximum).toSet()
            require(values.keys == expected) {
                "level.yml experience.table must define exactly levels $minimum through ${maximum - 1}. " +
                    "Missing=${expected - values.keys}, extra=${values.keys - expected}"
            }
            return TableExperienceCurve(values)
        }

        private fun loadFunction(config: Configuration): ExperienceCurve {
            return when (config.requiredString("experience.function.type").uppercase(Locale.ROOT)) {
                "LINEAR" -> LinearExperienceCurve(
                    base = positiveFinite(config, "experience.function.base"),
                    increment = finite(config, "experience.function.increment"),
                )
                "QUADRATIC" -> QuadraticExperienceCurve(
                    base = positiveFinite(config, "experience.function.base"),
                    linear = finite(config, "experience.function.linear"),
                    quadratic = finite(config, "experience.function.quadratic"),
                )
                "EXPONENTIAL" -> ExponentialExperienceCurve(
                    base = positiveFinite(config, "experience.function.base"),
                    multiplier = positiveFinite(config, "experience.function.multiplier"),
                )
                else -> error("level.yml experience.function.type must be LINEAR, QUADRATIC, or EXPONENTIAL.")
            }
        }

        private fun loadSegmented(config: Configuration, minimum: Int, maximum: Int): ExperienceCurve {
            val segments = config.requiredMapList("experience.segments").mapIndexed { index, values ->
                val path = "level.yml experience.segments[$index]"
                val first = requiredInt(values, "min-level", path)
                val last = requiredInt(values, "max-level", path)
                require(first <= last) { "$path min-level must not exceed max-level." }
                require(first >= minimum && last < maximum) {
                    "$path must stay inside the required-level range $minimum through ${maximum - 1}."
                }
                FormulaExperienceSegment(
                    minimumLevel = first,
                    maximumLevel = last,
                    formula = LevelFormula.compile(requiredString(values, "formula", path)),
                )
            }.sortedBy(FormulaExperienceSegment::minimumLevel)
            require(segments.isNotEmpty()) { "level.yml experience.segments must not be empty." }
            val coverage = mutableMapOf<Int, Int>()
            segments.forEachIndexed { index, segment ->
                (segment.minimumLevel..segment.maximumLevel).forEach { level ->
                    val previous = coverage.put(level, index)
                    require(previous == null) { "level.yml experience.segments overlap at level $level." }
                }
            }
            val expected = (minimum until maximum).toSet()
            require(coverage.keys == expected) {
                "level.yml experience.segments must cover exactly levels $minimum through ${maximum - 1}. " +
                    "Missing=${expected - coverage.keys}, extra=${coverage.keys - expected}"
            }
            return SegmentedExperienceCurve(minimum, maximum, segments)
        }

        private fun loadSpecificEffects(
            config: Configuration,
            minimum: Int,
            maximum: Int,
        ): Map<Int, List<LevelUpEffect>> {
            return config.requiredSection("level-up.levels").getKeys(false).associate { rawLevel ->
                val level = rawLevel.toIntOrNull()
                    ?: error("level.yml level-up.levels key '$rawLevel' must be an integer target level.")
                require(level in (minimum + 1)..maximum) {
                    "level.yml level-up.levels.$rawLevel must target level ${minimum + 1} through $maximum."
                }
                level to loadEffects(config, "level-up.levels.$rawLevel")
            }
        }

        private fun loadEffects(config: Configuration, configPath: String): List<LevelUpEffect> {
            return config.requiredMapList(configPath).mapIndexed { index, values ->
                val path = "$configPath[$index]"
                when (requiredString(values, "type", path).uppercase(Locale.ROOT)) {
                    "MESSAGE" -> MessageLevelUpEffect(requiredString(values, "text", path))
                    "ACTIONBAR", "ACTION_BAR" -> ActionBarLevelUpEffect(requiredString(values, "text", path))
                    "TITLE" -> TitleLevelUpEffect(
                        title = requiredString(values, "title", path),
                        subtitle = requiredString(values, "subtitle", path),
                        fadeIn = requiredNonNegativeInt(values, "fade-in", path),
                        stay = requiredNonNegativeInt(values, "stay", path),
                        fadeOut = requiredNonNegativeInt(values, "fade-out", path),
                    )
                    else -> error("$path.type must be MESSAGE, ACTIONBAR, or TITLE.")
                }
            }
        }

        private fun finite(config: Configuration, path: String): Double {
            return config.requiredDouble(path).also { require(it.isFinite()) { "level.yml $path must be finite." } }
        }

        private fun positiveFinite(config: Configuration, path: String): Double {
            return finite(config, path).also { require(it > 0.0) { "level.yml $path must be positive." } }
        }

        private fun requiredString(values: Map<*, *>, key: String, path: String): String {
            return (values[key] as? String)?.takeIf(String::isNotBlank)
                ?: error("$path.$key must be a non-blank string.")
        }

        private fun requiredNonNegativeInt(values: Map<*, *>, key: String, path: String): Int {
            val value = values[key] as? Number ?: error("$path.$key must be an integer.")
            val result = value.toLong()
            require(value.toDouble() == result.toDouble() && result in 0..Int.MAX_VALUE.toLong()) {
                "$path.$key must be a non-negative integer."
            }
            return result.toInt()
        }

        private fun requiredInt(values: Map<*, *>, key: String, path: String): Int {
            val value = values[key] as? Number ?: error("$path.$key must be an integer.")
            val result = value.toLong()
            require(value.toDouble() == result.toDouble() && result in Int.MIN_VALUE..Int.MAX_VALUE) {
                "$path.$key must be an integer in the Int range."
            }
            return result.toInt()
        }
    }
}

data class VanillaBarSettings(
    val enabled: Boolean,
    val captureVanillaExperience: Boolean,
    val maxLevelProgress: Float,
)

sealed interface ExperienceCurve {
    fun required(level: Int, minimumLevel: Int): Long

    fun checked(value: Double, level: Int): Long {
        require(value.isFinite() && value > 0.0 && value <= Long.MAX_VALUE.toDouble()) {
            "Experience function produced invalid requirement $value for level $level."
        }
        return ceil(value).toLong().coerceAtLeast(1L)
    }
}

data class TableExperienceCurve(val values: Map<Int, Long>) : ExperienceCurve {
    override fun required(level: Int, minimumLevel: Int): Long = values.getValue(level)
}

data class LinearExperienceCurve(val base: Double, val increment: Double) : ExperienceCurve {
    override fun required(level: Int, minimumLevel: Int): Long = checked(
        base + increment * (level - minimumLevel),
        level,
    )
}

data class QuadraticExperienceCurve(
    val base: Double,
    val linear: Double,
    val quadratic: Double,
) : ExperienceCurve {
    override fun required(level: Int, minimumLevel: Int): Long {
        val offset = (level - minimumLevel).toDouble()
        return checked(base + linear * offset + quadratic * offset * offset, level)
    }
}

data class ExponentialExperienceCurve(val base: Double, val multiplier: Double) : ExperienceCurve {
    override fun required(level: Int, minimumLevel: Int): Long = checked(
        base * multiplier.pow(level - minimumLevel),
        level,
    )
}

data class FormulaExperienceCurve(
    val minimumLevel: Int,
    val maximumLevel: Int,
    val formula: LevelFormula,
) : ExperienceCurve {
    override fun required(level: Int, minimumLevel: Int): Long = checked(
        formula.evaluate(
            LevelFormulaContext(
                level = level,
                minimumLevel = this.minimumLevel,
                maximumLevel = maximumLevel,
                segmentMinimumLevel = this.minimumLevel,
            ),
        ),
        level,
    )
}

data class FormulaExperienceSegment(
    val minimumLevel: Int,
    val maximumLevel: Int,
    val formula: LevelFormula,
)

data class SegmentedExperienceCurve(
    val minimumLevel: Int,
    val maximumLevel: Int,
    val segments: List<FormulaExperienceSegment>,
) : ExperienceCurve {

    override fun required(level: Int, minimumLevel: Int): Long {
        val segment = segments.firstOrNull { level in it.minimumLevel..it.maximumLevel }
            ?: error("No experience formula segment covers level $level.")
        return checked(
            segment.formula.evaluate(
                LevelFormulaContext(
                    level = level,
                    minimumLevel = this.minimumLevel,
                    maximumLevel = maximumLevel,
                    segmentMinimumLevel = segment.minimumLevel,
                ),
            ),
            level,
        )
    }
}

sealed interface LevelUpEffect

data class MessageLevelUpEffect(val text: String) : LevelUpEffect
data class ActionBarLevelUpEffect(val text: String) : LevelUpEffect
data class TitleLevelUpEffect(
    val title: String,
    val subtitle: String,
    val fadeIn: Int,
    val stay: Int,
    val fadeOut: Int,
) : LevelUpEffect
