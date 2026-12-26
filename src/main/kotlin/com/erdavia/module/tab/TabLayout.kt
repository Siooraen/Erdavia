package com.erdavia.module.tab

internal object TabLayout {
    const val COLUMNS = 4
    const val ROWS = 20
    const val SIZE = COLUMNS * ROWS

    fun listOrder(column: Int, row: Int): Int {
        require(column in 0 until COLUMNS)
        require(row in 0 until ROWS)
        return SIZE - 1 - (column * ROWS + row)
    }

    /** Each column has one title and exactly 19 data rows. Translate before inserting the player name. */
    fun render(
        columns: Map<TabColumn, TabColumnSettings>,
        names: Map<TabColumn, List<String>>,
        translate: (String) -> String,
    ): List<String> = buildList(SIZE) {
        for (column in TabColumn.entries) {
            val settings = columns.getValue(column)
            val values = names.getValue(column)
            add(translate(settings.title))
            val format = translate(settings.playerFormat)
            repeat(ROWS - 1) { row ->
                add(when {
                    row < values.size -> format.replace("{name}", values[row])
                    values.isEmpty() -> settings.emptyLines.getOrNull(row)?.let(translate).orEmpty()
                    else -> ""
                })
            }
        }
    }
}
