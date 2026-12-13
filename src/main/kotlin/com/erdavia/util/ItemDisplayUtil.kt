package com.erdavia.util

import org.bukkit.inventory.ItemFlag
import org.bukkit.inventory.meta.ItemMeta

/** Client-side tooltip controls shared by non-managed menu items. */
object ItemDisplayUtil {
    fun hideVanillaData(meta: ItemMeta) {
        meta.addItemFlags(
            ItemFlag.HIDE_ENCHANTS,
            ItemFlag.HIDE_ATTRIBUTES,
            ItemFlag.HIDE_UNBREAKABLE,
            ItemFlag.HIDE_DESTROYS,
            ItemFlag.HIDE_PLACED_ON,
            ItemFlag.HIDE_ADDITIONAL_TOOLTIP,
            ItemFlag.HIDE_DYE,
            ItemFlag.HIDE_ARMOR_TRIM,
        )
    }

    fun hideBannerData(meta: ItemMeta) {
        hideVanillaData(meta)
    }
}
