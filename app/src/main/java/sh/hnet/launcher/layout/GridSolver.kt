package sh.hnet.launcher.layout

/** Where a dragged item would land on a page: its cell and the other items moved out of its way. */
sealed interface Landing {
    data class Place(val cell: Cell, val moves: Map<Long, Cell> = emptyMap()) : Landing

    /** The page has no free place of the item's size even with others moved (SPEC §7.2 "No room"). */
    data object NoRoom : Landing
}

/**
 * Making room on a page for a dragged item (LOGIKA §12.1): the target place if it is free; otherwise the items in
 * the way move, one by one in reading order, each to the nearest free place of its size; when they can't, the
 * nearest free place to the target; when the page has none, no room. Pure Kotlin, unit-tested.
 */
object GridSolver {
    /**
     * Where a [w] × [h] item lands on [page] of [grid] when dropped with its top left cell at [x], [y]. [dragged] is
     * the item's own id when it comes from this page (its cells count as free).
     */
    fun land(grid: Grid, page: Int, w: Int, h: Int, x: Int, y: Int, dragged: Long? = null): Landing {
        val tx = x.coerceIn(0, (grid.columns - w).coerceAtLeast(0))
        val ty = y.coerceIn(0, (grid.rows - h).coerceAtLeast(0))
        val taken = LayoutOps.occupancy(grid, page, dragged)
        if (LayoutOps.fits(taken, tx, ty, w, h)) return Landing.Place(Cell(page, tx, ty))

        val items = grid.pages.getOrNull(page)?.items.orEmpty().filter { it.item.id != dragged }
        val inTheWay = items.filter { it.overlaps(tx, ty, w, h) }.sortedWith(compareBy({ it.y }, { it.x }))
        // The cells left: the page without the items in the way, the target taken by the dragged item
        val free = Array(grid.columns) { c -> BooleanArray(grid.rows) { r -> taken[c][r] } }
        inTheWay.forEach { it.mark(free, false) }
        mark(free, tx, ty, w, h, true)
        val moves = mutableMapOf<Long, Cell>()
        var allMoved = true
        for (placed in inTheWay) {
            val spot = nearest(free, placed.spanX, placed.spanY, placed.x, placed.y)
            if (spot == null) {
                allMoved = false
                break
            }
            mark(free, spot.first, spot.second, placed.spanX, placed.spanY, true)
            moves[placed.item.id] = Cell(page, spot.first, spot.second)
        }
        if (allMoved) return Landing.Place(Cell(page, tx, ty), moves)

        val near = nearest(taken, w, h, tx, ty) ?: return Landing.NoRoom
        return Landing.Place(Cell(page, near.first, near.second))
    }

    private fun Placed.overlaps(x: Int, y: Int, w: Int, h: Int) = this.x < x + w && x < this.x + spanX && this.y < y + h && y < this.y + spanY

    private fun Placed.mark(cells: Array<BooleanArray>, value: Boolean) = mark(cells, x, y, spanX, spanY, value)

    private fun mark(cells: Array<BooleanArray>, x: Int, y: Int, w: Int, h: Int, value: Boolean) {
        for (cx in x until minOf(x + w, cells.size)) for (cy in y until minOf(y + h, cells[cx].size)) cells[cx][cy] = value
    }

    /** The free [w] × [h] place nearest to [x], [y] (ties in reading order). */
    private fun nearest(cells: Array<BooleanArray>, w: Int, h: Int, x: Int, y: Int): Pair<Int, Int>? {
        val columns = cells.size
        val rows = cells.firstOrNull()?.size ?: 0
        var best: Pair<Int, Int>? = null
        var bestDistance = Int.MAX_VALUE
        for (cy in 0..rows - h) for (cx in 0..columns - w) {
            if (!LayoutOps.fits(cells, cx, cy, w, h)) continue
            val distance = (cx - x) * (cx - x) + (cy - y) * (cy - y)
            if (distance < bestDistance) {
                bestDistance = distance
                best = cx to cy
            }
        }
        return best
    }
}
