package local.zhuyin.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageGridTest {
    @Test
    fun allSpansOneIsThePlainGrid() {
        val cols = 7
        val placed = PageGrid.place(IntArray(25) { 1 }, cols)
        for (p in placed) {
            assertEquals(p.index / cols, p.row)
            assertEquals(p.index % cols, p.col)
            assertEquals(1, p.span)
        }
        assertEquals(4, PageGrid.rowCount(placed))
    }

    @Test
    fun wideItemsWrapWhenTheyDoNotFit() {
        // 5 columns: 1 1 2 | 2 (does not fit after 4) -> next row | 1
        val placed = PageGrid.place(intArrayOf(1, 1, 2, 2, 1), 5)
        assertEquals(listOf(0, 0, 0, 1, 1), placed.map { it.row })
        assertEquals(listOf(0, 1, 2, 0, 2), placed.map { it.col })
    }

    @Test
    fun spanIsLimitedToTheRow() {
        val placed = PageGrid.place(intArrayOf(9, 1), 4)
        assertEquals(4, placed[0].span)
        assertEquals(1, placed[1].row)
    }

    @Test
    fun emptyAndOneColumn() {
        assertEquals(0, PageGrid.rowCount(PageGrid.place(IntArray(0), 5)))
        val placed = PageGrid.place(intArrayOf(1, 2, 3), 0) // columns < 1 counts as 1
        assertEquals(listOf(0, 1, 2), placed.map { it.row })
    }

    @Test
    fun spanFormula() {
        // ceil((text + 2 * pad) / column)
        assertEquals(1, PageGrid.spanFor(26f, 10f, 48f))
        assertEquals(2, PageGrid.spanFor(52f, 10f, 48f)) // 72 / 48 = 1.5
        assertEquals(2, PageGrid.spanFor(76f, 10f, 48f)) // 96 / 48 = 2 exactly
        assertEquals(3, PageGrid.spanFor(77f, 10f, 48f))
        assertEquals(1, PageGrid.spanFor(0f, 0f, 48f))
    }

    @Test
    fun hitTestUsesTheSamePlacement() {
        val spans = intArrayOf(1, 1, 2, 2, 1)
        val placed = PageGrid.place(spans, 5)
        // Row 0: item 0 at col 0, item 1 at col 1, item 2 at cols 2-3, col 4 empty.
        assertEquals(0, PageGrid.indexAt(placed, 0, 0))
        assertEquals(1, PageGrid.indexAt(placed, 0, 1))
        assertEquals(2, PageGrid.indexAt(placed, 0, 2))
        assertEquals(2, PageGrid.indexAt(placed, 0, 3))
        assertEquals(-1, PageGrid.indexAt(placed, 0, 4))
        // Row 1: item 3 at cols 0-1, item 4 at col 2.
        assertEquals(3, PageGrid.indexAt(placed, 1, 1))
        assertEquals(4, PageGrid.indexAt(placed, 1, 2))
        assertEquals(-1, PageGrid.indexAt(placed, 1, 3))
        assertEquals(-1, PageGrid.indexAt(placed, 2, 0))
        assertEquals(-1, PageGrid.indexAt(placed, -1, 0))
    }

    @Test
    fun everyCellOfAPlainGridHitsItsIndex() {
        val placed = PageGrid.place(IntArray(30) { 1 }, 6)
        for (r in 0 until 5) for (c in 0 until 6) assertEquals(r * 6 + c, PageGrid.indexAt(placed, r, c))
        assertTrue(PageGrid.rowCount(placed) == 5)
    }
}
