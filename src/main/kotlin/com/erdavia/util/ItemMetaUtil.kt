package com.erdavia.util

import org.bukkit.inventory.meta.ItemMeta

/** Bridges integer configuration values to Minecraft 26.1 item components. */
fun ItemMeta.setModelData(value: Int?) {
    if (value == null) {
        setCustomModelDataComponent(null)
        return
    }
    val component = customModelDataComponent
    component.floats = listOf(value.toFloat())
    component.flags = emptyList()
    component.strings = emptyList()
    component.colors = emptyList()
    setCustomModelDataComponent(component)
}

fun ItemMeta.modelDataValue(): Int? {
    if (!hasCustomModelDataComponent()) return null
    return customModelDataComponent.floats.firstOrNull()?.toInt()
}
