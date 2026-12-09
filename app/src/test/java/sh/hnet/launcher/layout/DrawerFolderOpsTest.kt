package sh.hnet.launcher.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sh.hnet.launcher.apps.AppKey
import sh.hnet.launcher.apps.Profile

class DrawerFolderOpsTest {
    private fun app(name: String) = AppKey("pkg.$name/.Main", Profile.MAIN)
    private val main = Profile.MAIN
    private fun apps(layout: Layout, id: Long) = LayoutOps.drawerFolder(layout, main, id)?.items?.map { (it as AppItem).app }

    @Test
    fun anAppOnAnAppMakesAFolder() {
        val after = LayoutOps.drawerMerge(Layout(), main, app("a"), app("b"), 10, 11L to 12L, "Games")
        assertEquals(listOf(app("a"), app("b")), apps(after, 10))
        assertEquals("Games", LayoutOps.drawerFolder(after, main, 10)!!.name)
        assertEquals(setOf(app("a"), app("b")), LayoutOps.inDrawerFolders(after, main))
        // Per profile: the work drawer has none
        assertTrue(LayoutOps.inDrawerFolders(after, Profile.WORK).isEmpty())
    }

    @Test
    fun addingMovesAnAppFromItsFolderAndDissolvesTheOneLeftWithOne() {
        var layout = LayoutOps.drawerMerge(Layout(), main, app("a"), app("b"), 10, 11L to 12L, "")
        layout = LayoutOps.drawerMerge(layout, main, app("c"), app("d"), 20, 21L to 22L, "")
        // b moves to the second folder: the first is left with a alone and goes
        layout = LayoutOps.drawerAdd(layout, main, 20, app("b"), 23)
        assertNull(LayoutOps.drawerFolder(layout, main, 10))
        assertEquals(listOf(app("c"), app("d"), app("b")), apps(layout, 20))
    }

    @Test
    fun takeOutRenameReorder() {
        var layout = LayoutOps.drawerMerge(Layout(), main, app("a"), app("b"), 10, 11L to 12L, "")
        layout = LayoutOps.drawerAdd(layout, main, 10, app("c"), 13)
        layout = LayoutOps.drawerRename(layout, main, 10, "Tools")
        layout = LayoutOps.drawerReorder(layout, main, 10, 13, 0)
        assertEquals(listOf(app("c"), app("a"), app("b")), apps(layout, 10))
        assertEquals("Tools", LayoutOps.drawerFolder(layout, main, 10)!!.name)
        layout = LayoutOps.drawerTakeOut(layout, main, app("a"))
        layout = LayoutOps.drawerTakeOut(layout, main, app("c"))
        assertNull(LayoutOps.drawerFolder(layout, main, 10))
        assertTrue(layout.drawerFolders.isEmpty())
    }

    @Test
    fun addingToTheFolderItIsAlreadyInChangesNothingAndAnAppOnItselfNeither() {
        val layout = LayoutOps.drawerMerge(Layout(), main, app("a"), app("b"), 10, 11L to 12L, "")
        assertEquals(layout, LayoutOps.drawerAdd(layout, main, 10, app("a"), 99))
        assertEquals(layout, LayoutOps.drawerMerge(layout, main, app("a"), app("a"), 30, 31L to 32L, ""))
    }

    @Test
    fun uninstallingLeavesTheOtherAppLoose() {
        val layout = LayoutOps.drawerMerge(Layout(), main, app("a"), app("b"), 10, 11L to 12L, "")
        val after = LayoutOps.removePackage(layout, "pkg.a", main)
        assertNull(LayoutOps.drawerFolder(after, main, 10))
    }

    @Test
    fun anAppIsNeverInTwoFolders() {
        // A stored folder of one app (its other app gone): the app shows loose, and a drop on it takes it out of there
        val stale = Layout(drawerFolders = mapOf(main to listOf(FolderItem(10, "", listOf(AppItem(11, app("a")))))))
        val after = LayoutOps.drawerMerge(stale, main, app("a"), app("b"), 20, 21L to 22L, "")
        assertNull(LayoutOps.drawerFolder(after, main, 10))
        assertEquals(listOf(app("a"), app("b")), apps(after, 20))
    }
}
