package com.erdavia.module.craft

import com.erdavia.module.item.MaterialItemDefinition
import com.erdavia.module.item.StatRange
import com.erdavia.module.item.ItemRequirements

object CraftingCalculator {

    private data class Aggregate(
        var minimum: Double = 0.0,
        var maximum: Double = 0.0,
        var fixed: Boolean = true,
    )

    fun combine(materials: Collection<MaterialItemDefinition>): List<StatRange> {
        val aggregates = linkedMapOf<String, Aggregate>()
        materials.forEach { material ->
            material.properties.forEach { property ->
                val aggregate = aggregates.getOrPut(property.propertyId, ::Aggregate)
                aggregate.minimum += property.minimum
                aggregate.maximum += property.maximum
                aggregate.fixed = aggregate.fixed && property.fixed
            }
        }
        return aggregates.map { (statId, value) ->
            StatRange(statId, value.minimum, value.maximum, value.fixed)
        }
    }

    /** Numeric requirements take the highest source value; class alternatives are intersected. */
    fun combineRequirements(materials: Collection<MaterialItemDefinition>): ItemRequirements? {
        val requirements = materials.map(MaterialItemDefinition::requirements)
        val level = requirements.maxOfOrNull(ItemRequirements::level) ?: 0
        val skills = linkedMapOf<String, Int>()
        requirements.forEach { source ->
            source.skillPoints.forEach { (id, value) ->
                skills[id] = maxOf(skills[id] ?: 0, value)
            }
        }
        val classSets = requirements.map(ItemRequirements::classes).filter(Set<String>::isNotEmpty)
        val classes = if (classSets.isEmpty()) {
            emptySet()
        } else {
            classSets.drop(1).fold(classSets.first().toSet()) { result, next -> result intersect next }
                .takeIf(Set<String>::isNotEmpty) ?: return null
        }
        return ItemRequirements(level, classes, skills)
    }
}
