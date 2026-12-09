package sh.hnet.launcher.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sh.hnet.launcher.apps.AppKey
import sh.hnet.launcher.apps.Profile

class FolderOpsTest {
    private var id = 1L
    private fun item() = AppItem(id++, AppKey("pkg.$id/.Main", Profile.MAIN))
    private fun layout(vararg items: Placed, dock: List<Item> = emptyList()) =
        Layout(nextId = 1000, grids = mapOf(Layout.COMPACT to Grid(4, 5, listOf(Page(items.toList())))), dock = dock)
    private fun Layout.at(x: Int, y: Int) = grids.getValue(Layout.COMPACT).pages[0].items.firstOrNull { it.x == x && it.y == y }?.item

    @Test
    fun anIconOnAnIconMakesAFolderInItsPlace() {
        val a = item()
        val b = item()
        val after = LayoutOps.merge(layout(Placed(a, 0, 0), Placed(b, 2, 3)), b, b.id, a.id, 500, "Social").layout
        assertEquals(FolderItem(500, "Social", listOf(a, b)), after.at(0, 0))
        assertNull(after.at(2, 3))
    }

    @Test
    fun anIconOnAFolderJoinsItAtTheEnd() {
        val a = item()
        val b = item()
        val c = item()
        val folder = FolderItem(id++, "", listOf(a, b))
        val after = LayoutOps.merge(layout(Placed(folder, 1, 1)), c, null, folder.id, 999, "").layout
        assertEquals(listOf(a, b, c), (after.at(1, 1) as FolderItem).items)
    }

    @Test
    fun inTheDockToo() {
        val phone = item()
        val sms = item()
        val app = item()
        val after = LayoutOps.merge(layout(Placed(app, 0, 0), dock = listOf(phone, sms)), app, app.id, sms.id, 500, "").layout
        assertEquals(listOf(phone, FolderItem(500, "", listOf(sms, app))), after.dock)
    }

    @Test
    fun takingTheSecondToLastOutDissolvesTheFolder() {
        val a = item()
        val b = item()
        val folder = FolderItem(id++, "Two", listOf(a, b))
        val (after, removed) = LayoutOps.remove(layout(Placed(folder, 3, 2)), a.id)
        // The one left takes the folder's cell
        assertEquals(b, after.at(3, 2))
        assertEquals(Where.InFolder(folder.id, 0, "Two", b.id), removed!!.where)
    }

    @Test
    fun undoPutsItBackIntoItsFolder() {
        val a = item()
        val b = item()
        val c = item()
        val folder = FolderItem(id++, "", listOf(a, b, c))
        val start = layout(Placed(folder, 0, 0))
        val (after, removed) = LayoutOps.remove(start, b.id)
        assertEquals(listOf(a, c), (after.at(0, 0) as FolderItem).items)
        assertEquals(start, LayoutOps.undo(after, removed!!))
    }

    @Test
    fun undoAfterTheFolderWentMakesItAgainInPlace() {
        val a = item()
        val b = item()
        val folder = FolderItem(id++, "Two", listOf(a, b))
        val start = layout(Placed(folder, 2, 1))
        val (after, removed) = LayoutOps.remove(start, a.id)
        assertEquals(b, after.at(2, 1))
        assertEquals(start, LayoutOps.undo(after, removed!!))
    }

    @Test
    fun anItemTakenOutOfAFolderOfTwoNeverSharesTheCell() {
        // The folder in the way was to move to (2,0); it dissolved into b, and b moves there
        val a = item()
        val b = item()
        val folder = FolderItem(id++, "", listOf(a, b))
        val start = layout(Placed(folder, 1, 0))
        val after = LayoutOps.dropOnPage(start, a, a.id, 0, Landing.Place(Cell(0, 1, 0), mapOf(folder.id to Cell(0, 2, 0)))).layout
        assertEquals(a, after.at(1, 0))
        assertEquals(b, after.at(2, 0))
    }

    @Test
    fun draggingAnItemOutOfItsFolderOntoTheOneLeftMakesTheFolderAgain() {
        val a = item()
        val b = item()
        val folder = FolderItem(id++, "Two", listOf(a, b))
        // a leaves the folder (dissolving it into b) and is dropped on b
        val after = LayoutOps.merge(layout(Placed(folder, 0, 0)), a, a.id, b.id, 600, "New").layout
        assertEquals(FolderItem(600, "New", listOf(b, a)), after.at(0, 0))
    }

    @Test
    fun renameAndReorder() {
        val a = item()
        val b = item()
        val c = item()
        val folder = FolderItem(id++, "", listOf(a, b, c))
        val start = layout(Placed(folder, 0, 0))
        assertEquals("Games", (LayoutOps.rename(start, folder.id, "Games").at(0, 0) as FolderItem).name)
        assertEquals(listOf(c, a, b), (LayoutOps.reorder(start, folder.id, c.id, 0).at(0, 0) as FolderItem).items)
        assertTrue(LayoutOps.folder(start, folder.id) != null)
    }
}
