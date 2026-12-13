package com.erdavia.module.item.type

object ItemTypeRegistry {

    private val handlers: Map<ItemCategory, ItemTypeHandler> = listOf(
        EquipmentItemType,
        MaterialItemType,
    ).associateBy(ItemTypeHandler::category)

    fun handlers(): Collection<ItemTypeHandler> = handlers.values

    fun handler(category: ItemCategory): ItemTypeHandler = checkNotNull(handlers[category]) {
        "No item type handler registered for ${category.id}."
    }
}
