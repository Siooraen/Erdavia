package com.erdavia.module.trademarket

import com.erdavia.module.item.ItemRequirements
import com.erdavia.module.item.type.EquipmentKind
import com.erdavia.module.item.type.ItemCategory
import com.erdavia.util.ItemStackSerialization
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.inventory.ItemStack
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.UUID

class TradeMarketStorage(private val file: File) {

    fun load(): List<TradeListing> {
        if (!file.isFile) {
            save(emptyList())
            return emptyList()
        }
        val yaml = YamlConfiguration.loadConfiguration(file)
        val schema = requiredInt(yaml, "schema-version")
        require(schema == SCHEMA_VERSION) {
            "Trade market data has unsupported schema $schema; expected $SCHEMA_VERSION."
        }
        val section = yaml.getConfigurationSection("listings")
            ?: error("Trade market data path 'listings' must be a section.")
        return section.getKeys(false).map { rawId ->
            val path = "listings.$rawId"
            val id = runCatching { UUID.fromString(rawId) }
                .getOrElse { error("Trade market listing ID '$rawId' is invalid.") }
            val categoryId = requiredString(yaml, "$path.category").uppercase(Locale.ROOT)
            val category = ItemCategory.entries.firstOrNull { it.id == categoryId }
                ?: error("Trade market listing $id has unknown category '$categoryId'.")
            val typeId = requiredString(yaml, "$path.equipment-type")
            val equipmentType = typeId.takeUnless { it == "NONE" }?.let { requested ->
                EquipmentKind.entries.firstOrNull { it.id == requested }
                    ?: error("Trade market listing $id has unknown equipment type '$requested'.")
            }
            require((category == ItemCategory.EQUIPMENT) == (equipmentType != null)) {
                "Trade market listing $id has inconsistent category and equipment type."
            }
            TradeListing(
                id = id,
                sellerId = uuid(requiredString(yaml, "$path.seller-uuid"), "$path.seller-uuid"),
                sellerName = requiredString(yaml, "$path.seller-name"),
                price = requiredLong(yaml, "$path.price").also { require(it > 0L) },
                createdAt = requiredLong(yaml, "$path.created-at").also { require(it >= 0L) },
                itemId = requiredString(yaml, "$path.item-id"),
                category = category,
                equipmentType = equipmentType,
                requirements = ItemRequirements(
                    level = requiredInt(yaml, "$path.requirements.level").also { require(it >= 0) },
                    classes = requiredStringList(yaml, "$path.requirements.classes").toSet(),
                    skillPoints = requiredIntMap(yaml, "$path.requirements.skills"),
                ),
                item = decodeItem(requiredString(yaml, "$path.item-data"), id),
            )
        }
    }

    fun save(listings: Collection<TradeListing>) {
        val parent = file.parentFile
        check(parent.exists() || parent.mkdirs()) { "Unable to create market data directory '${parent.absolutePath}'." }
        val temporary = Files.createTempFile(parent.toPath(), ".trademarket.", ".tmp").toFile()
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
        yaml.save(temporary)
        try {
            try {
                Files.move(
                    temporary.toPath(),
                    file.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    private fun decodeItem(encoded: String, listingId: UUID): ItemStack {
        return runCatching { ItemStackSerialization.decode(encoded) ?: error("serialized item is empty") }
            .getOrElse { error("Trade market listing $listingId contains invalid item data: ${it.message}") }
    }

    private fun uuid(value: String, path: String): UUID = runCatching { UUID.fromString(value) }
        .getOrElse { error("Trade market data path '$path' must contain a UUID.") }

    private fun requiredString(yaml: YamlConfiguration, path: String): String = yaml.get(path) as? String
        ?: error("Trade market data path '$path' must be a string.")

    private fun requiredInt(yaml: YamlConfiguration, path: String): Int {
        val number = yaml.get(path) as? Number ?: error("Trade market data path '$path' must be an integer.")
        val value = number.toLong()
        require(number.toDouble() == value.toDouble() && value in Int.MIN_VALUE..Int.MAX_VALUE) {
            "Trade market data path '$path' must be an integer in the Int range."
        }
        return value.toInt()
    }

    private fun requiredLong(yaml: YamlConfiguration, path: String): Long {
        val number = yaml.get(path) as? Number ?: error("Trade market data path '$path' must be an integer.")
        val value = number.toLong()
        require(number.toDouble() == value.toDouble()) { "Trade market data path '$path' must be an integer." }
        return value
    }

    private fun requiredStringList(yaml: YamlConfiguration, path: String): List<String> {
        val value = yaml.get(path)
        require(value is List<*> && value.all { it is String }) {
            "Trade market data path '$path' must be a list of strings."
        }
        return value.filterIsInstance<String>()
    }

    private fun requiredIntMap(yaml: YamlConfiguration, path: String): Map<String, Int> {
        val section = yaml.getConfigurationSection(path)
            ?: error("Trade market data path '$path' must be a section.")
        return section.getKeys(false).associateWith { key ->
            requiredInt(yaml, "$path.$key").also { require(it >= 0) }
        }
    }

    companion object {
        const val SCHEMA_VERSION = 1
    }
}
