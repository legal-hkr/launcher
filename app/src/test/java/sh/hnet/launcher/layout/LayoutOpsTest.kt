package sh.hnet.launcher.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import sh.hnet.launcher.apps.AppKey
import sh.hnet.launcher.apps.Profile
import sh.hnet.launcher.apps.ShortcutKey

class LayoutOpsTest {
    private fun app(name: String, profile: Profile = Profile.MAIN) = AppKey("pkg.$name/.Main", profile)
    private var id = 100L
    private fun item(name: String) = AppItem(id++, app(name))
    private fun layout(columns: Int = 4, rows: Int = 5, vararg pages: List<Placed>) =
        Layout(nextId = 1000, grids = mapOf(Layout.COMPACT to Grid(columns, rows, pages.map { Page(it) }.ifEmpty { listOf(Page()) })))
    private fun Layout.grid() = grids.getValue(Layout.COMPACT)
    private fun Layout.at(page: Int, x: Int, y: Int) = grid().pages[page].items.firstOrNull { it.covers(x, y) }?.item

    @Test
    fun firstFreeGoesRowByRowAndPageByPage() {
        val full = (0 until 4).map { x -> Placed(item("a$x"), x, 0) }
        val grid = layout(4, 2, full, listOf(Placed(item("b"), 0, 0))).grid()
        assertEquals(Cell(0, 0, 1), LayoutOps.firstFree(grid))
        assertEquals(Cell(1, 1, 0), LayoutOps.firstFree(grid, fromPage = 1))
        // Two cells wide: beside the taken one, in the same row
        assertEquals(Cell(1, 1, 0), LayoutOps.firstFree(grid, 2, 1, fromPage = 1))
        assertEquals(Cell(1, 0, 1), LayoutOps.firstFree(grid, 4, 1, fromPage = 1))
    }

    @Test
    fun addingToAFullGridMakesANewPage() {
        val full = (0 until 2).flatMap { y -> (0 until 2).map { x -> Placed(item("a$x$y"), x, y) } }
        val (after, cell) = LayoutOps.addToFirstFree(layout(2, 2, full), item("new"))
        assertEquals(Cell(1, 0, 0), cell)
        assertEquals(2, after.grid().pages.size)
    }

    @Test
    fun undoPutsBackInPlaceOrNearest() {
        val a = item("a")
        val start = layout(4, 5, listOf(Placed(a, 2, 3)))
        val (removed, what) = LayoutOps.remove(start, a.id)
        assertNull(removed.at(0, 2, 3))
        assertEquals(a, LayoutOps.undo(removed, what!!).at(0, 2, 3))
        // Something took the cell meanwhile: the nearest free one
        val (taken, _) = LayoutOps.addToFirstFree(removed, item("x"))
        val moved = LayoutOps.remove(taken, taken.at(0, 0, 0)!!.id).first.let { l ->
            l.copy(grids = mapOf(Layout.COMPACT to l.grid().copy(pages = listOf(Page(listOf(Placed(item("y"), 2, 3)))))))
        }
        val back = LayoutOps.undo(moved, what)
        val placed = back.grid().pages[0].items.first { it.item == a }
        assertEquals(1, (placed.x - 2) * (placed.x - 2) + (placed.y - 3) * (placed.y - 3))
    }

    @Test
    fun dockRemovalAndUndoKeepTheOrder() {
        val dock = listOf(item("phone"), item("sms"), item("camera"))
        val start = layout().copy(dock = dock)
        val (removed, what) = LayoutOps.remove(start, dock[1].id)
        assertEquals(listOf(dock[0], dock[2]), removed.dock)
        assertEquals(dock, LayoutOps.undo(removed, what!!).dock)
    }

    @Test
    fun removingAPackageEmptiesCellsAndDissolvesFolders() {
        val keep = item("keep")
        val gone = item("gone")
        val other = item("other")
        val shortcut = ShortcutItem(id++, ShortcutKey("pkg.gone", "new", Profile.MAIN), "New")
        val folder = FolderItem(id++, "Folder", listOf(gone, other))
        val start = layout(4, 5, listOf(Placed(keep, 0, 0), Placed(gone, 1, 0), Placed(folder, 2, 0), Placed(shortcut, 3, 0))).copy(dock = listOf(item("gone")))
        val after = LayoutOps.removePackage(start, "pkg.gone", Profile.MAIN)
        assertEquals(keep, after.at(0, 0, 0))
        assertNull(after.at(0, 1, 0))
        // The folder left with one app is that app, in the folder's cell
        assertEquals(other, after.at(0, 2, 0))
        assertNull(after.at(0, 3, 0))
        assertTrue(after.dock.isEmpty())
        // The same package in the work profile stays
        assertEquals(start, LayoutOps.removePackage(start, "pkg.gone", Profile.WORK))
    }

    @Test
    fun containsLooksIntoFoldersAndTheDock() {
        val start = layout(4, 5, listOf(Placed(FolderItem(id++, "", listOf(item("a"), item("b"))), 0, 0))).copy(dock = listOf(item("c")))
        assertTrue(LayoutOps.containsApp(start, app("b")))
        assertTrue(LayoutOps.containsApp(start, app("c")))
        assertFalse(LayoutOps.containsApp(start, app("d")))
        assertFalse(LayoutOps.containsApp(start, app("b", Profile.WORK)))
    }

    @Test
    fun emptyPagesGoButTheFirst() {
        val grid = layout(4, 5, emptyList(), listOf(Placed(item("a"), 0, 0)), emptyList()).grid()
        assertEquals(2, LayoutOps.dropEmptyPages(grid).pages.size)
        assertTrue(LayoutOps.dropEmptyPages(grid).pages[0].items.isEmpty())
    }

    @Test
    fun resizeKeepsMovesAndOverflows() {
        // 5 × 5 to 4 × 4: (4,0) no longer fits and goes to the nearest free cell; a full page overflows to one after it
        val a = item("a")
        val b = item("b")
        val bigger = layout(5, 5, listOf(Placed(a, 0, 0), Placed(b, 4, 0)), listOf(Placed(item("z"), 0, 0)))
        val resized = LayoutOps.resize(bigger.grid(), 4, 4)
        assertEquals(4, resized.columns)
        val page = resized.pages[0].items
        assertEquals(Placed(a, 0, 0), page.first { it.item == a })
        assertEquals(3, page.first { it.item == b }.x)
        assertEquals(2, resized.pages.size)

        val full = (0 until 5).flatMap { y -> (0 until 5).map { x -> Placed(item("f$x$y"), x, y) } }
        val shrunk = LayoutOps.resize(layout(5, 5, full, listOf(Placed(item("last"), 0, 0))).grid(), 4, 4)
        // 16 stay, 9 go to a page right after the first, and the old second page follows
        assertEquals(3, shrunk.pages.size)
        assertEquals(16, shrunk.pages[0].items.size)
        assertEquals(9, shrunk.pages[1].items.size)
        assertEquals(1, shrunk.pages[2].items.size)
    }

    @Test
    fun wideItemsShrinkToANarrowerGrid() {
        val widget = WidgetItem(id++, 7, "pkg.clock/.Widget", Profile.MAIN)
        val resized = LayoutOps.resize(layout(5, 5, listOf(Placed(widget, 0, 0, 5, 2))).grid(), 4, 5)
        assertEquals(4, resized.pages[0].items.single().spanX)
    }

    @Test
    fun resizedWidgetsTakeTheirNewSpanFirst() {
        // 4 × 5 to 5 × 6: the widget grows from 3 to 4 columns, keeps its place, and the icon beside it moves aside
        val widget = WidgetItem(id++, 7, "pkg.clock/.Widget", Profile.MAIN)
        val icon = item("news")
        val grid = layout(4, 5, listOf(Placed(icon, 3, 0), Placed(widget, 0, 0, 3, 2))).grid()
        val resized = LayoutOps.resize(grid, 5, 6) { if (it.item == widget) 4 to 2 else it.spanX to it.spanY }
        val items = resized.pages.single().items
        assertEquals(Placed(widget, 0, 0, 4, 2), items.first { it.item == widget })
        assertEquals(4, items.first { it.item == icon }.x)
    }

    @Test
    fun startingLayout() {
        val start = LayoutOps.starting(4, 5, listOf(app("phone"), app("sms")), listOf(app("c"), app("g"), app("m"), app("k"), app("extra")))
        assertEquals(listOf(app("phone"), app("sms")), start.dock.map { (it as AppItem).app })
        assertEquals(4, start.grid().pages[0].items.size)
        assertEquals(start.grid().pages[0].items.map { it.y }.toSet(), setOf(0))
        val ids = start.dock.map { it.id } + start.grid().pages[0].items.map { it.item.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.all { it < start.nextId })
    }

    @Test
    fun fileRoundTripAndNewerVersion() {
        val start = layout(4, 5, listOf(Placed(FolderItem(id++, "Społecznościowe", listOf(item("a"), item("b", ))), 1, 2), Placed(WidgetItem(id++, null, "pkg.clock/.W", Profile.WORK), 0, 3, 4, 2)))
            .copy(dock = listOf(item("d"), ShortcutItem(id++, ShortcutKey("pkg.x", "id", Profile.WORK), "X")))
        val text = LayoutFormat.encode(start)
        assertEquals(start, LayoutFormat.decode(text))
        assertTrue(text.contains("\"type\":\"folder\""))
        try {
            LayoutFormat.decode(text.replace("\"formatVersion\":1", "\"formatVersion\":2"))
            fail("a newer file must not be read")
        } catch (_: UnreadableLayout) {
        }
        try {
            LayoutFormat.decode("{ not json")
            fail("a broken file must not be read")
        } catch (_: UnreadableLayout) {
        }
    }

    @Test
    fun filesTheOperationsCantWorkOnAreUnreadable() {
        for (text in listOf(
            """{"formatVersion":1}""",
            """{"formatVersion":1,"grids":{"compact":{"columns":4,"rows":5,"pages":[]}}}""",
            """{"formatVersion":1,"grids":{"compact":{"columns":4,"rows":5,"pages":[{"items":[{"item":{"type":"app","id":1,"app":{"component":"a/.B","profile":"main"}},"x":4,"y":0}]}]}}}""",
            """{"formatVersion":1,"grids":{"compact":{"columns":4,"rows":5,"pages":[{"items":[{"item":{"type":"app","id":1,"app":{"component":"a/.B","profile":"main"}},"x":-1,"y":0}]}]}}}""",
        )) {
            try {
                LayoutFormat.decode(text)
                fail("must not be read: $text")
            } catch (_: UnreadableLayout) {
            }
        }
    }

    @Test
    fun removeWhereDissolvesFolders() {
        val a = item("a")
        val b = item("b")
        val start = layout(4, 5, listOf(Placed(FolderItem(id++, "", listOf(a, b)), 0, 0)))
        assertEquals(b, LayoutOps.removeWhere(start) { it == a }.at(0, 0, 0))
    }

    @Test
    fun aStartingLayoutAfterAnOldOneUsesNewIds() {
        val fresh = LayoutOps.starting(4, 5, listOf(app("phone")), listOf(app("a"), app("b")), firstId = 40)
        val ids = fresh.dock.map { it.id } + fresh.grid().pages.flatMap { page -> page.items.map { it.item.id } }
        assertEquals(listOf(40L, 41L, 42L), ids)
        assertEquals(43L, fresh.nextId)
    }

    @Test
    fun aWidgetGrowsIntoFreeCellsOnly() {
        val widget = WidgetItem(50, 7, "pkg.w/.W", Profile.MAIN)
        val start = layout(4, 5, listOf(Placed(widget, 0, 0, 2, 2), Placed(item("a"), 3, 0)))
        val wider = LayoutOps.resizePlaced(start, 50, 0, 0, 3, 2)
        assertEquals(3, LayoutOps.placed(wider, 50)!!.spanX)
        // Into the app's cell, or past the grid: unchanged
        assertEquals(wider, LayoutOps.resizePlaced(wider, 50, 0, 0, 4, 2))
        assertEquals(wider, LayoutOps.resizePlaced(wider, 50, 0, 4, 3, 2))
        // Moved by its left edge
        val moved = LayoutOps.placed(LayoutOps.resizePlaced(wider, 50, 1, 0, 2, 3), 50)!!
        assertEquals(listOf(1, 0, 2, 3), listOf(moved.x, moved.y, moved.spanX, moved.spanY))
    }

    @Test
    fun emptyPagesGoAndAPageComesBackWhereItWas() {
        val a = item("a")
        val c = item("c")
        val start = Layout(grids = mapOf(Layout.COMPACT to Grid(4, 5, listOf(Page(listOf(Placed(a, 0, 0))), Page(), Page(listOf(Placed(c, 0, 0)))))))
        val (dropped, gone) = LayoutOps.withoutEmptyPages(start)
        assertEquals(listOf(1), gone)
        assertEquals(2, dropped.grid().pages.size)
        val back = LayoutOps.insertPage(dropped, 1)
        assertEquals(3, back.grid().pages.size)
        assertTrue(back.grid().pages[1].items.isEmpty())
        assertEquals(c, back.at(2, 0, 0))
    }

    @Test
    fun undoIntoAFullDockGoesToThePages() {
        val dock = List(LayoutOps.DOCK_CAPACITY) { item("d$it") }
        val (removed, what) = LayoutOps.remove(layout().copy(dock = dock), dock[2].id)
        // Filled again meanwhile
        val full = removed.copy(dock = removed.dock + item("other"))
        val back = LayoutOps.undo(full, what!!)
        assertEquals(LayoutOps.DOCK_CAPACITY, back.dock.size)
        assertEquals(dock[2], back.at(0, 0, 0))
    }

    @Test
    fun aDropOnACellTakenMeanwhileNeverOverlaps() {
        val dragged = item("dragged")
        val newcomer = item("new")
        // The landing was worked out on an empty page; an app took that cell before the drop
        val now = layout(4, 5, listOf(Placed(newcomer, 1, 1)))
        val dropped = LayoutOps.dropOnPage(now, dragged, null, 0, Landing.Place(Cell(0, 1, 1))).layout
        val items = dropped.grid().pages[0].items
        assertEquals(2, items.size)
        assertEquals(newcomer, dropped.at(0, 1, 1))
        val placed = items.first { it.item == dragged }
        assertFalse(placed.x == 1 && placed.y == 1)
    }

    @Test
    fun retargetMovesAnAppsIconsEverywhere() {
        val old = app("mail")
        val new = AppKey("pkg.mail/.Start", Profile.MAIN)
        val onPage = AppItem(1, old)
        val inDock = AppItem(2, old)
        val other = AppItem(3, app("other"))
        val folder = FolderItem(4, "", listOf(AppItem(5, old), other))
        val start = layout(4, 5, listOf(Placed(onPage, 0, 0), Placed(folder, 1, 0))).copy(dock = listOf(inDock))
        val moved = LayoutOps.retarget(start, old, new)
        assertEquals(setOf(new, other.app), LayoutOps.appKeys(moved))
        assertEquals(onPage.id, (moved.at(0, 0, 0) as AppItem).id)
        assertEquals(new, (moved.dock.single() as AppItem).app)
        assertEquals(other, (moved.at(0, 1, 0) as FolderItem).items[1])
    }
}
