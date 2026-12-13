package com.erdavia.module.tab

internal object TabLayout {

    const val COLUMNS = 4
    const val ROWS = 20

    fun listOrder(column: Int, row: Int): Int {
        require(column in 0 until COLUMNS)
        require(row in 0 until ROWS)
        return COLUMNS * ROWS - 1 - (column * ROWS + row)
    }
}
