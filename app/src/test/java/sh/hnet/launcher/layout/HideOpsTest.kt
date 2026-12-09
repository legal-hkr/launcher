package sh.hnet.launcher.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sh.hnet.launcher.apps.AppKey
import sh.hnet.launcher.apps.Profile
import sh.hnet.launcher.apps.ShortcutKey

class HideOpsTest {
    private fun app(name: String, profile: Profile = Profile.MAIN) = AppKey("pkg.$name/.Main", profile)
    private val main = Profile.MAIN

    private fun layout(vararg placed: Placed, dock: List<Item> = emptyList()) =
        Layout(nextId = 100, grids = mapOf(Layout.COMPACT to Grid(4, 5, listOf(Page(placed.toList())))), dock = dock)

    private fun Layout.at(x: Int, y: Int) = grids.getValue(Layout.COMPACT).pages[0].items.firstOrNull { it.covers(x, y) }?.item

    @Test
    fun hidingTakesEveryIconAndShortcutAndShowPutsThemBack() {
        val icon = AppItem(1, app("a"))
        val shortcut = ShortcutItem(2, ShortcutKey("pkg.a", "s1", main), "S")
        val other = AppItem(3, app("b"))
        val start = layout(Placed(icon, 0, 0), Placed(shortcut, 1, 0), Placed(other, 2, 0), dock = listOf(AppItem(4, app("a"))))
        val hidden = LayoutOps.hide(start, "pkg.a", main)
        assertTrue(LayoutOps.isHidden(hidden, "pkg.a", main))
        assertNull(hidden.at(0, 0))
        assertNull(hidden.at(1, 0))
        assertEquals(other, hidden.at(2, 0))
        assertTrue(hidden.dock.isEmpty())
        // Another profile's same package isn't hidden
        assertFalse(LayoutOps.isHidden(hidden, "pkg.a", Profile.WORK))
        val shown = LayoutOps.show(hidden, "pkg.a", main)
        assertFalse(LayoutOps.isHidden(shown, "pkg.a", main))
        assertEquals(icon, shown.at(0, 0))
        assertEquals(shortcut, shown.at(1, 0))
        // The dock's icon comes back to its place
        assertEquals(listOf(AppItem(4, app("a"))), shown.dock)
    }

    @Test
    fun showLeavesATakenCellToItsNewItemAndPlacesShortcutsElsewhere() {
        val icon = AppItem(1, app("a"))
        val shortcut = ShortcutItem(2, ShortcutKey("pkg.a", "s1", main), "S")
        val hidden = LayoutOps.hide(layout(Placed(icon, 0, 0), Placed(shortcut, 1, 0)), "pkg.a", main)
        val newcomer = AppItem(5, app("c"))
        val filled = LayoutOps.dropOnPage(hidden, newcomer, null, 0, Landing.Place(Cell(0, 0, 0))).layout
        val blocker = AppItem(6, app("d"))
        val both = LayoutOps.dropOnPage(filled, blocker, null, 0, Landing.Place(Cell(0, 1, 0))).layout
        val shown = LayoutOps.show(both, "pkg.a", main)
        assertEquals(newcomer, shown.at(0, 0))
        assertEquals(blocker, shown.at(1, 0))
        // The app's icon is only in the drawer now; its shortcut found the first free cell
        assertEquals(shortcut, shown.at(2, 0))
    }

    @Test
    fun aDrawerFolderLetsGoOfAHiddenApp() {
        val start = LayoutOps.drawerMerge(layout(), main, app("a"), app("b"), 50, 51L to 52L, "")
        val hidden = LayoutOps.hide(start, "pkg.a", main)
        assertNull(LayoutOps.drawerFolder(hidden, main, 50))
    }

    @Test
    fun hiddenAppsSurviveTheFile() {
        val hidden = LayoutOps.hide(layout(Placed(AppItem(1, app("a")), 0, 0)), "pkg.a", main)
        assertEquals(hidden, LayoutFormat.decode(LayoutFormat.encode(hidden)))
    }

    @Test
    fun aRememberedPageFollowsThePagesThatGo() {
        val icon = AppItem(1, app("a"))
        val start = Layout(nextId = 100, grids = mapOf(Layout.COMPACT to Grid(4, 5, listOf(Page(listOf(Placed(AppItem(2, app("b")), 0, 0))), Page(listOf(Placed(icon, 0, 0))), Page(listOf(Placed(AppItem(3, app("c")), 0, 0)))))))
        // Page 2 empties: the next drop takes it away, page 3 becomes page 2
        val hidden = LayoutOps.hide(start, "pkg.a", main)
        val dropped = LayoutOps.dropOnPage(hidden, AppItem(5, app("d")), null, 0, Landing.Place(Cell(0, 1, 0))).layout
        assertEquals(2, dropped.grids.getValue(Layout.COMPACT).pages.size)
        assertEquals(-1, dropped.hidden.single().taken.single().page)
    }
}
