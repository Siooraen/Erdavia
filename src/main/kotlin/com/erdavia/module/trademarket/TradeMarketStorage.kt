package com.erdavia.module.trademarket

import com.erdavia.module.item.ItemRequirements
import com.erdavia.module.item.type.EquipmentKind
import com.erdavia.module.item.type.ItemCategory
import com.erdavia.util.ItemStackSerialization
import com.erdavia.util.YamlFiles
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.inventory.ItemStack
import java.io.File
import java.util.Locale
import java.util.UUID

class TradeMarketStorage(private val file: File) {

    fun load(): List<TradeListing> {
        if (!file.exists()) {
            save(emptyList())
            return emptyList()
        }
        val yaml = YamlFiles.read(file)
        val schema = YamlFiles.requiredInt(yaml, "schema-version")
        require(schema == SCHEMA_VERSION) {
            "Trade market data has unsupported schema $schema; expected $SCHEMA_VERSION."
        }
        val section = yaml.getConfigurationSection("listings")
            ?: error("Trade market data path 'listings' must be a section.")
        return section.getKeys(false).map { rawId ->
            val path = "listings.$rawId"
            val id = runCatching { UUID.fromString(rawId) }
                .getOrElse { error("Trade market listing ID '$rawId' is invalid.") }
            val categoryId = YamlFiles.requiredString(yaml, "$path.category").uppercase(Locale.ROOT)
            val category = ItemCategory.entries.firstOrNull { it.id == categoryId }
                ?: error("Trade market listing $id has unknown category '$categoryId'.")
            val typeId = YamlFiles.requiredString(yaml, "$path.equipment-type")
            val equipmentType = typeId.takeUnless { it == "NONE" }?.let { requested ->
                EquipmentKind.entries.firstOrNull { it.id == requested }
                    ?: error("Trade market listing $id has unknown equipment type '$requested'.")
            }
            require((category == ItemCategory.EQUIPMENT) == (equipmentType != null)) {
                "Trade market listing $id has inconsistent category and equipment type."
            }
            TradeListing(
                id = id,
                sellerId = uuid(YamlFiles.requiredString(yaml, "$path.seller-uuid"), "$path.seller-uuid"),
                sellerName = YamlFiles.requiredString(yaml, "$path.seller-name"),
                price = YamlFiles.requiredLong(yaml, "$path.price").also { require(it > 0L) },
                createdAt = YamlFiles.requiredLong(yaml, "$path.created-at").also { require(it >= 0L) },
                itemId = YamlFiles.requiredString(yaml, "$path.item-id"),
                category = category,
                equipmentType = equipmentType,
                requirements = ItemRequirements(
                    level = YamlFiles.requiredInt(yaml, "$path.requirements.level").also { require(it >= 0) },
                    classes = YamlFiles.requiredStringList(yaml, "$path.requirements.classes").toSet(),
                    skillPoints = YamlFiles.requiredIntMap(yaml, "$path.requirements.skills"),
                ),
                item = decodeItem(YamlFiles.requiredString(yaml, "$path.item-data"), id),
            )
        }
    }

    fun save(listings: Collection<TradeListing>) {
        val yaml = YamlConfiguration()
        yaml.set("schema-version", SCHEMA_VERSION)
        yaml.createSection("listings")
        listings.sortedBy(TradeListing::createdAt).forEach { listing ->
            val path = "listings.${listing.id}"
            yaml.set("$path.seller-uuid", listing.sellerId.toString())
            yaml.set("$path.seller-name", listing.sellerName)
            yaml.set("$path.price", listing.price)
            yaml.set("$path.created-at", listing.createdAt)
            yaml.set("$path.item-id", listing.itemId)
            yaml.set("$path.category", listing.category.id)
            yaml.set("$path.equipment-type", listing.equipmentType?.id ?: "NONE")
            yaml.set("$path.requirements.level", listing.requirements.level)
            yaml.set("$path.requirements.classes", listing.requirements.classes.sorted())
            yaml.set("$path.requirements.skills", listing.requirements.skillPoints.toSortedMap())
            yaml.set("$path.item-data", ItemStackSerialization.encode(listing.item))
        }
        YamlFiles.write(file, yaml)
    }

    private fun decodeItem(encoded: String, listingId: UUID): ItemStack {
        return runCatching { ItemStackSerialization.decode(encoded) ?: error("serialized item is empty") }
            .getOrElse { error("Trade market listing $listingId contains invalid item data: ${it.message}") }
    }

    private fun uuid(value: String, path: String): UUID = runCatching { UUID.fromString(value) }
        .getOrElse { error("Trade market data path '$path' must contain a UUID.") }

    companion object {
        const val SCHEMA_VERSION = 1
    }
}
