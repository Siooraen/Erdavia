package com.erdavia.module.tab

import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredInt
import com.erdavia.util.ConfigurationUtil.requiredSection
import com.erdavia.util.ConfigurationUtil.requiredString
import com.erdavia.util.ConfigurationUtil.requiredStringList
import taboolib.module.configuration.Configuration

enum class TabColumn(val configId: String) {
    SERVER("server"), FRIENDS("friends"), PARTY("party"), GUILD("guild");
}

data class TabColumnSettings(
    val title: String,
    val playerFormat: String,
    val emptyLines: List<String>,
)

data class TabSettings(
    val enabled: Boolean,
    val refreshTicks: Long,
    val rows: Int,
    val avatarMode: TabAvatarMode,
    val columns: Map<TabColumn, TabColumnSettings>,
) {
    companion object {
        fun from(config: Configuration): TabSettings {
            val rows = config.requiredInt("rows").also { require(it == 20) { "rows must be 20 to preserve four tab columns." } }
            val refreshTicks = config.requiredInt("refresh-ticks").toLong().also { require(it > 0L) }
            val columns = TabColumn.entries.associateWith { column ->
                val path = "columns.${column.configId}"
                TabColumnSettings(
                    title = config.requiredString("$path.title"),
                    playerFormat = config.requiredString("$path.player-format"),
                    emptyLines = config.requiredStringList("$path.empty-lines"),
                )
            }
            config.requiredSection("columns")
            return TabSettings(
                config.requiredBoolean("enabled"),
                refreshTicks,
                rows,
                TabAvatarMode.from(config.get("synthetic-avatar")),
                columns,
            )
        }
    }
}
