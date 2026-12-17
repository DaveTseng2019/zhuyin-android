package local.zhuyin.ime

/** One item of the expanded page: [col] and [span] count grid columns. */
class Placed(val index: Int, val row: Int, val col: Int, val span: Int)

/**
 * Layout of the expanded candidate page. Pure Kotlin, so JVM unit tests can run it.
 * The grid has [columns] columns. An item takes [spans] columns (at least 1, at most the whole row).
 * Items go from left to right; an item that does not fit in the rest of the row starts the next row.
 * With every span 1 this is the plain grid: index i is in row i / columns, column i % columns.
 */
object PageGrid {
    fun place(spans: IntArray, columns: Int): List<Placed> {
        val cols = maxOf(1, columns)
        val out = ArrayList<Placed>(spans.size)
        var row = 0
        var col = 0
        for (i in spans.indices) {
            val span = spans[i].coerceIn(1, cols)
            if (col + span > cols) {
                row++
                col = 0
            }
            out.add(Placed(i, row, col, span))
            col += span
        }
        return out
    }

    fun rowCount(placed: List<Placed>): Int = if (placed.isEmpty()) 0 else placed.last().row + 1

    /** Columns an item of text width [textWidth] needs: ceil((textWidth + 2 * pad) / columnWidth). */
    fun spanFor(textWidth: Float, pad: Float, columnWidth: Float): Int {
        if (columnWidth <= 0f) return 1
        return maxOf(1, Math.ceil(((textWidth + 2 * pad) / columnWidth).toDouble() - 1e-6).toInt())
    }

    /** The item that covers [col] in [row], or -1. [placed] is the result of [place]. */
    fun indexAt(placed: List<Placed>, row: Int, col: Int): Int {
        // Binary search for the first item of the row, then walk the row.
        var lo = 0
        var hi = placed.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (placed[mid].row < row) lo = mid + 1 else hi = mid
        }
        var i = lo
        while (i < placed.size && placed[i].row == row) {
            val p = placed[i]
            if (col >= p.col && col < p.col + p.span) return p.index
            i++
        }
        return -1
    }
}
