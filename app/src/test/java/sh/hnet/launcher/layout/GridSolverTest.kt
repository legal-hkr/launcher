package sh.hnet.launcher.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sh.hnet.launcher.apps.AppKey
import sh.hnet.launcher.apps.Profile

class GridSolverTest {
    private var id = 1L
    private fun item() = AppItem(id++, AppKey("pkg.${id}/.Main", Profile.MAIN))
    private fun grid(columns: Int, rows: Int, vararg items: Placed) = Grid(columns, rows, listOf(Page(items.toList())))

    @Test
    fun aFreeCellIsTaken() {
        assertEquals(Landing.Place(Cell(0, 2, 1)), GridSolver.land(grid(4, 5), 0, 1, 1, 2, 1))
    }

    @Test
    fun theItemInTheWayMovesToTheNearestFreeCell() {
        val a = item()
        val landing = GridSolver.land(grid(4, 5, Placed(a, 1, 1)), 0, 1, 1, 1, 1) as Landing.Place
        assertEquals(Cell(0, 1, 1), landing.cell)
        val moved = landing.moves.getValue(a.id)
        assertEquals(1, (moved.x - 1) * (moved.x - 1) + (moved.y - 1) * (moved.y - 1))
    }

    @Test
    fun theDraggedItemsOwnCellIsFree() {
        val a = item()
        assertEquals(Landing.Place(Cell(0, 0, 0)), GridSolver.land(grid(1, 1, Placed(a, 0, 0)), 0, 1, 1, 0, 0, dragged = a.id))
    }

    @Test
    fun aWideItemPushesSeveralIcons() {
        val icons = (0 until 4).map { x -> Placed(item(), x, 0) }
        val landing = GridSolver.land(grid(4, 5, *icons.toTypedArray()), 0, 4, 2, 0, 0) as Landing.Place
        assertEquals(Cell(0, 0, 0), landing.cell)
        assertEquals(4, landing.moves.size)
        assertTrue(landing.moves.values.all { it.y >= 2 })
        assertEquals(4, landing.moves.values.toSet().size)
    }

    @Test
    fun withoutRoomToMoveTheNearestFreeCell() {
        // A full 2 × 2 page but for one cell: dropping on a taken cell goes to the free one
        val items = listOf(Placed(item(), 0, 0), Placed(item(), 1, 0), Placed(item(), 0, 1))
        val landing = GridSolver.land(grid(2, 2, *items.toTypedArray()), 0, 1, 1, 0, 0)
        // The icon at (0,0) moves to the free (1,1): still a place found
        assertTrue(landing is Landing.Place)
    }

    @Test
    fun aFullPageHasNoRoom() {
        val items = (0 until 2).flatMap { y -> (0 until 2).map { x -> Placed(item(), x, y) } }
        assertEquals(Landing.NoRoom, GridSolver.land(grid(2, 2, *items.toTypedArray()), 0, 1, 1, 1, 1))
    }

    @Test
    fun dropOnPageMovesAndTakesFromTheOrigin() {
        val a = item()
        val b = item()
        val layout = Layout(nextId = 100, grids = mapOf(Layout.COMPACT to Grid(4, 5, listOf(Page(listOf(Placed(a, 0, 0), Placed(b, 1, 0))), Page(listOf(Placed(item(), 0, 0)))))))
        val landing = GridSolver.land(layout.grids.getValue(Layout.COMPACT), 0, 1, 1, 1, 0, dragged = a.id) as Landing.Place
        val after = LayoutOps.dropOnPage(layout, a, a.id, 0, landing).layout
        val page = after.grids.getValue(Layout.COMPACT).pages[0].items
        assertEquals(Placed(a, 1, 0), page.first { it.item == a })
        assertEquals(2, page.size)
        assertTrue(page.first { it.item == b }.let { it.x != 1 || it.y != 0 })
    }

    @Test
    fun aDropPastTheLastPageMakesOneAndEmptyPagesGo() {
        val a = item()
        val layout = Layout(nextId = 100, grids = mapOf(Layout.COMPACT to Grid(4, 5, listOf(Page(), Page(listOf(Placed(a, 0, 0)))))))
        // The only icon of page 2 goes to a new page 3: page 2 is left empty and goes, the first stays
        val dropped = LayoutOps.dropOnPage(layout, a, a.id, 2, Landing.Place(Cell(2, 0, 0)))
        val pages = dropped.layout.grids.getValue(Layout.COMPACT).pages
        assertEquals(2, pages.size)
        assertEquals(a, pages[1].items.single().item)
        // The new page was third; with the empty second gone it is second
        assertEquals(1, dropped.pageAfter(2))
        assertEquals(0, dropped.pageAfter(1))
    }

    @Test
    fun dockDrops() {
        val phone = item()
        val sms = item()
        val camera = item()
        val app = item()
        val layout = Layout(nextId = 100, grids = mapOf(Layout.COMPACT to Grid(4, 5, listOf(Page(listOf(Placed(app, 2, 2)))))), dock = listOf(phone, sms, camera))
        // From the page into the dock, between phone and SMS
        val fromPage = LayoutOps.dropInDock(layout, app, app.id, 1).layout
        assertEquals(listOf(phone, app, sms, camera), fromPage.dock)
        assertTrue(fromPage.grids.getValue(Layout.COMPACT).pages[0].items.isEmpty())
        // Within the dock: camera to the front
        assertEquals(listOf(camera, phone, sms), LayoutOps.dropInDock(layout, camera, camera.id, 0).layout.dock)
    }
}
