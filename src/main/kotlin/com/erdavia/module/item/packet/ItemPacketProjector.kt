package com.erdavia.module.item.packet

import com.erdavia.module.item.ItemComponentCodec
import com.erdavia.module.item.ItemViewRenderer
import com.mojang.datafixers.util.Pair
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket
import net.minecraft.network.protocol.game.ClientboundMerchantOffersPacket
import net.minecraft.network.protocol.game.ClientboundSetCursorItemPacket
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack as NmsItemStack
import net.minecraft.world.item.trading.MerchantOffer
import net.minecraft.world.item.trading.MerchantOffers
import net.minecraft.world.item.trading.ItemCost
import org.bukkit.craftbukkit.inventory.CraftItemStack
import org.bukkit.entity.Player
import taboolib.module.nms.Packet

/** Projects server items into their client-only 26.1 representation. */
internal object ItemPacketProjector {

    fun project(player: Player, packet: Packet): Boolean {
        val replacement = when (val source = packet.source) {
            is ClientboundContainerSetSlotPacket -> projectSlot(player, source)
            is ClientboundContainerSetContentPacket -> projectContent(player, source)
            is ClientboundSetCursorItemPacket -> projectCursor(player, source)
            is ClientboundSetEquipmentPacket -> projectEquipment(player, source)
            is ClientboundMerchantOffersPacket -> projectOffers(player, source)
            else -> return false
        }
        if (replacement === packet.source) return false
        packet.overwrite(replacement)
        return true
    }

    private fun projectSlot(player: Player, packet: ClientboundContainerSetSlotPacket): Any {
        val rendered = render(player, packet.item)
        return if (rendered === packet.item) packet else ClientboundContainerSetSlotPacket(
            packet.containerId,
            packet.stateId,
            packet.slot,
            rendered,
        )
    }

    private fun projectContent(player: Player, packet: ClientboundContainerSetContentPacket): Any {
        val items = mapChanged(packet.items()) { render(player, it) }
        val carried = render(player, packet.carriedItem())
        if (items === packet.items() && carried === packet.carriedItem()) return packet
        return ClientboundContainerSetContentPacket(packet.containerId(), packet.stateId(), items, carried)
    }

    private fun projectCursor(player: Player, packet: ClientboundSetCursorItemPacket): Any {
        val rendered = render(player, packet.contents())
        return if (rendered === packet.contents()) packet else ClientboundSetCursorItemPacket(rendered)
    }

    private fun projectEquipment(player: Player, packet: ClientboundSetEquipmentPacket): Any {
        val slots = mapChanged(packet.slots) { pair ->
            val rendered = render(player, pair.second)
            if (rendered === pair.second) pair else Pair.of<EquipmentSlot, NmsItemStack>(pair.first, rendered)
        }
        return if (slots === packet.slots) packet else ClientboundSetEquipmentPacket(packet.entity, slots)
    }

    private fun projectOffers(player: Player, packet: ClientboundMerchantOffersPacket): Any {
        var changed = false
        val offers = MerchantOffers()
        packet.offers.forEach { offer ->
            val baseCost = renderCost(player, offer.baseCostA)
            val secondCost = offer.costB.map { renderCost(player, it) }
            val result = render(player, offer.result)
            if (baseCost === offer.baseCostA && secondCost == offer.costB && result === offer.result) {
                offers += offer
            } else {
                changed = true
                offers += copyOffer(offer, baseCost, secondCost, result)
            }
        }
        if (!changed) return packet
        return ClientboundMerchantOffersPacket(
            packet.containerId,
            offers,
            packet.villagerLevel,
            packet.villagerXp,
            packet.showProgress(),
            packet.canRestock(),
        )
    }

    private fun copyOffer(
        source: MerchantOffer,
        baseCost: ItemCost,
        secondCost: java.util.Optional<ItemCost>,
        result: NmsItemStack,
    ): MerchantOffer {
        return MerchantOffer(
            baseCost,
            secondCost,
            result,
            source.uses,
            source.maxUses,
            source.xp,
            source.priceMultiplier,
            source.demand,
        ).also { copy ->
            copy.rewardExp = source.rewardExp
            copy.specialPriceDiff = source.specialPriceDiff
        }
    }

    private fun renderCost(player: Player, source: ItemCost): ItemCost {
        val rendered = render(player, source.itemStack())
        return if (rendered === source.itemStack()) source else ItemCost(
            source.item(),
            source.count(),
            source.components(),
            rendered,
        )
    }

    /** Keep the packet's list unless a slot actually changes. The original packet may have other viewers. */
    private inline fun <T> mapChanged(source: List<T>, project: (T) -> T): List<T> {
        var result: MutableList<T>? = null
        source.forEachIndexed { index, original ->
            val rendered = project(original)
            if (rendered !== original) {
                val copy = result ?: source.toMutableList().also { result = it }
                copy[index] = rendered
            }
        }
        return result ?: source
    }

    private fun render(player: Player, source: NmsItemStack): NmsItemStack {
        if (source.isEmpty) return source
        val data = ItemComponentCodec.read(source) ?: return source
        val rendered = ItemViewRenderer.project(data, player) { CraftItemStack.asBukkitCopy(source) } ?: return source
        return CraftItemStack.asNMSCopy(rendered)
    }
}
