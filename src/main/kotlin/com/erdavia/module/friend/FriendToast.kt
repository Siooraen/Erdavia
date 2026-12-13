package com.erdavia.module.friend

import com.erdavia.module.chat.ChatModule
import com.erdavia.module.language.LanguageModule
import com.erdavia.module.player.PlayerModule
import com.erdavia.util.CommandUtil.color
import com.erdavia.util.setModelData
import net.minecraft.advancements.Advancement
import net.minecraft.advancements.AdvancementHolder
import net.minecraft.advancements.AdvancementProgress
import net.minecraft.advancements.AdvancementRequirements
import net.minecraft.advancements.AdvancementRewards
import net.minecraft.advancements.AdvancementType
import net.minecraft.advancements.CriteriaTriggers
import net.minecraft.advancements.Criterion
import net.minecraft.advancements.DisplayInfo
import net.minecraft.advancements.criterion.ImpossibleTrigger
import net.minecraft.network.protocol.game.ClientboundUpdateAdvancementsPacket
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStackTemplate
import org.bukkit.craftbukkit.entity.CraftPlayer
import org.bukkit.craftbukkit.inventory.CraftItemStack
import org.bukkit.craftbukkit.util.CraftChatMessage
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.SkullMeta
import taboolib.common.platform.function.submit
import java.util.Optional
import java.util.UUID

object FriendToast {

    fun show(viewer: Player, joined: Player) {
        val settings = FriendModule.settings.toast
        val data = PlayerModule.getOrNull(joined) ?: return
        val replacements = arrayOf<Pair<String, Any?>>(
            "player" to joined.name,
            "display_name" to ChatModule.displayName(joined),
            "profile" to LanguageModule.resolve(viewer, data.activeProfileName),
            "class" to LanguageModule.text(viewer, "item.classes.${data.playerClass.id}"),
            "class_id" to data.playerClass.id,
            "level" to data.level,
        )
        fun render(configured: String): String = color(replacements.fold(LanguageModule.resolve(viewer, configured)) {
            text, (key, value) -> text.replace("{$key}", value.toString())
        })
        if (settings.chatEnabled) viewer.sendMessage(render(settings.chatMessage))
        if (!settings.enabled) return

        val icon = ItemStack(settings.material).also { item ->
            val meta = item.itemMeta
            if (meta is SkullMeta) meta.owningPlayer = joined
            meta?.setModelData(settings.customModelData)
            item.itemMeta = meta
        }
        val nmsIcon = ItemStackTemplate.fromNonEmptyStack(CraftItemStack.asNMSCopy(icon))
        val criterionName = "friend_online"
        val criteria = mapOf(criterionName to Criterion(CriteriaTriggers.IMPOSSIBLE, ImpossibleTrigger.TriggerInstance()))
        val requirements = AdvancementRequirements.allOf(criteria.keys)
        val id = Identifier.fromNamespaceAndPath("erdavia", "friend_online/${UUID.randomUUID()}")
        val title = CraftChatMessage.fromStringOrEmpty(render(settings.title))
        val advancement = Advancement(
            Optional.empty(),
            Optional.of(DisplayInfo(nmsIcon, title, title, Optional.empty(),
                AdvancementType.valueOf(settings.frame), true, false, true)),
            AdvancementRewards.EMPTY,
            criteria,
            requirements,
            false,
        )
        val progress = AdvancementProgress().apply {
            update(requirements)
            grantProgress(criterionName)
        }
        val connection = (viewer as CraftPlayer).handle.connection
        connection.send(ClientboundUpdateAdvancementsPacket(false, listOf(AdvancementHolder(id, advancement)),
            emptySet(), mapOf(id to progress), false))
        submit(delay = 10L) {
            if (viewer.isOnline) {
                connection.send(ClientboundUpdateAdvancementsPacket(false, emptyList(), setOf(id), emptyMap(), false))
            }
        }
    }
}
