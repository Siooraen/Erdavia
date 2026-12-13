package com.erdavia.module.tab

import kotlin.test.Test
import kotlin.test.assertEquals

class TabLayoutTest {

    @Test
    fun `vanilla four-column layout keeps every column title on its first row`() {
        val clientColumns = clientColumns()

        assertEquals((0 until TabLayout.COLUMNS).toList(), clientColumns.map { column -> column.first().first })
        assertEquals(List(TabLayout.COLUMNS) { 0 }, clientColumns.map { column -> column.first().second })
    }

    @Test
    fun `client rows remain top to bottom inside every column`() {
        val clientColumns = clientColumns()

        clientColumns.forEachIndexed { columnIndex, entries ->
            assertEquals(List(TabLayout.ROWS) { columnIndex }, entries.map(Pair<Int, Int>::first))
            assertEquals((0 until TabLayout.ROWS).toList(), entries.map(Pair<Int, Int>::second))
        }
    }

    private fun clientColumns(): List<List<Pair<Int, Int>>> = buildList {
        repeat(TabLayout.COLUMNS) { column ->
            repeat(TabLayout.ROWS) { row -> add(column to row) }
        }
    }.sortedByDescending { (column, row) -> TabLayout.listOrder(column, row) }
        .chunked(TabLayout.ROWS)
}
