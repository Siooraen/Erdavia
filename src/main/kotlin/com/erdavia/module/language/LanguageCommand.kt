package com.erdavia.module.language

import com.erdavia.util.CommandUtil.localized
import org.bukkit.entity.Player
import taboolib.common.platform.command.CommandBody
import taboolib.common.platform.command.CommandHeader
import taboolib.common.platform.command.PermissionDefault
import taboolib.common.platform.command.mainCommand

@CommandHeader(
    name = "language",
    aliases = ["lang"],
    permissionDefault = PermissionDefault.TRUE,
)
object LanguageCommand {

    @CommandBody
    val main = mainCommand {
        dynamic(optional = true, comment = "language") {
            suggestion<Player> { _, _ -> LanguageModule.suggestions() }
            execute<Player> { player, _, argument ->
                val selected = LanguageModule.canonicalId(argument)?.let(LanguageModule::definition)
                    ?: return@execute player.localized("language.unknown", "input" to argument)
                if (!LanguageModule.select(player, selected)) return@execute player.localized("language.save-failed")
                player.localized("language.changed", "language" to selected.displayName)
            }
        }
        execute<Player> { player, _, _ ->
            player.localized(
                "language.current",
                "language" to LanguageModule.definition(player).displayName,
                "languages" to LanguageModule.languageIds().joinToString(),
            )
        }
    }
}
