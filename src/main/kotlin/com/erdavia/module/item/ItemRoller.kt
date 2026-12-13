package com.erdavia.module.item

import kotlin.math.round
import kotlin.random.Random

object ItemRoller {

    const val MIN_ROLL = 0
    const val MAX_ROLL = 10_000

    fun roll(ranges: Collection<StatRange>, random: Random = Random.Default): Map<String, Int> {
        return ranges.associate { range ->
            range.statId to if (range.fixed) MAX_ROLL else random.nextInt(MIN_ROLL, MAX_ROLL + 1)
        }
    }

    fun value(definition: StatDefinition, range: StatRange, roll: Int): Double {
        val normalized = roll.coerceIn(MIN_ROLL, MAX_ROLL).toDouble() / MAX_ROLL
        val rolled = range.minimum + (range.maximum - range.minimum) * normalized
        return if (definition.percentage) {
            rolled.toInt() / 100.0
        } else {
            rolled.toInt().toDouble()
        }
    }

    fun percentage(stat: RolledStat): Int = round(actualPercentage(stat)).toInt().coerceIn(0, 100)

    /**
     * Returns the average roll percentage for non-fixed stats only.
     * Fixed stats are deterministic values and therefore do not affect overall quality.
     */
    fun overallPercentage(stats: Collection<RolledStat>): Int? {
        val variableStats = stats.filterNot { it.range.fixed }
        if (variableStats.isEmpty()) return null
        return round(variableStats.map(::actualPercentage).average()).toInt().coerceIn(0, 100)
    }

    /**
     * Normal stats treat larger values as better. A reversed stat treats lower values as better,
     * keeping identification quality aligned with its reversed beneficial-value color.
     */
    private fun actualPercentage(stat: RolledStat): Double {
        if (stat.range.fixed) return 100.0
        val actual = readableValue(stat.definition, stat.value)
        val minimum = readableValue(
            stat.definition,
            value(stat.definition, stat.range, MIN_ROLL),
        )
        val maximum = readableValue(
            stat.definition,
            value(stat.definition, stat.range, MAX_ROLL),
        )
        if (minimum == maximum) return 100.0
        val ascendingQuality = ((actual - minimum) / (maximum - minimum) * 100.0)
            .coerceIn(0.0, 100.0)
        return if (stat.definition.reverseColor) {
            100.0 - ascendingQuality
        } else {
            ascendingQuality
        }
    }

    private fun readableValue(definition: StatDefinition, value: Double): Double {
        return if (definition.percentage) value * 100.0 else value
    }
}
