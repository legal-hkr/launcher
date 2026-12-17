package sh.hnet.launcher.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sh.hnet.launcher.apps.AppKey
import sh.hnet.launcher.apps.Profile

class RestoreTest {
    private fun app(id: Long, pkg: String, profile: Profile = Profile.MAIN) = AppItem(id, AppKey("$pkg/.Main", profile))

    /** Installed: the packages given, each with its one launcher activity. */
    private fun installed(vararg packages: String): (String, Profile) -> List<AppKey>? = { pkg, profile ->
        if (pkg in packages && profile != Profile.WORK) listOf(AppKey("$pkg/.Main", profile)) else null
    }

    private fun layout(vararg placed: Placed, dock: List<Item> = emptyList()) =
        Layout(nextId = 1, grids = mapOf(Layout.COMPACT to Grid(4, 5, listOf(Page(placed.toList())))), dock = dock)

    private fun page(layout: Layout) = layout.grids.getValue(Layout.COMPACT).pages[0].items

    @Test
    fun missingAppsWaitAndComeBackToTheirCell() {
        val restored = Restore.restored(layout(Placed(app(1, "a"), 0, 0), Placed(app(2, "b"), 2, 3)), installed("a"))
        assertEquals(listOf(1L), page(restored).map { it.item.id })
        assertEquals(1, restored.waiting.size)
        val settled = Restore.settle(restored, installed("a", "b"))
        assertTrue(settled.waiting.isEmpty())
        val back = page(settled).single { it.item.id == 2L }
        assertEquals(2 to 3, back.x to back.y)
    }

    @Test
    fun aTakenCellSendsItToTheFirstFree() {
        val restored = Restore.restored(layout(Placed(app(1, "a"), 0, 0), Placed(app(2, "b"), 0, 1)), installed("a"))
        val user = restored.copy(grids = restored.grids.mapValues { (_, g) -> g.copy(pages = listOf(Page(page(restored) + Placed(app(9, "a"), 0, 1)))) })
        val back = page(Restore.settle(user, installed("a", "b"))).single { it.item.id == 2L }
        assertEquals(1 to 0, back.x to back.y)
    }

    @Test
    fun folderWithOneAppThereWaitsWholeKeepingItsName() {
        val folder = FolderItem(5, "Gry", listOf(app(6, "a"), app(7, "b"), app(8, "c")))
        val restored = Restore.restored(layout(Placed(folder, 1, 1)), installed("a"))
        assertTrue(page(restored).isEmpty())
        val partly = Restore.settle(restored, installed("a", "b"))
        val back = page(partly).single().item as FolderItem
        assertEquals("Gry", back.name)
        assertEquals(listOf(6L, 7L), back.items.map { it.id })
        // The third app waits inside it
        val whole = Restore.settle(partly, installed("a", "b", "c"))
        assertEquals(listOf(6L, 7L, 8L), (page(whole).single().item as FolderItem).items.map { it.id })
        assertTrue(whole.waiting.isEmpty())
    }

    @Test
    fun dockKeepsItsPlaceAndWorkWaitsForItsProfile() {
        val restored = Restore.restored(layout(dock = listOf(app(1, "a"), app(2, "b"), app(3, "w", Profile.WORK))), installed("a"))
        assertEquals(listOf(1L), restored.dock.map { it.id })
        val settled = Restore.settle(restored, installed("a", "b", "w"))
        assertEquals(listOf(1L, 2L), settled.dock.map { it.id })
        assertEquals(1, settled.waiting.size)
    }

    @Test
    fun backupHasPlaceholdersAndNothingPrivate() {
        val widget = WidgetItem(4, 77, "x/.W", Profile.MAIN)
        val adding = WidgetItem(5, 78, "y/.W", Profile.MAIN, ready = false)
        val source = layout(Placed(widget, 0, 0, 2, 2), Placed(adding, 2, 0, 2, 2), Placed(app(6, "p", Profile.PRIVATE), 0, 3))
        val backup = Restore.forBackup(source.copy(drawerFolders = mapOf(Profile.PRIVATE to listOf(FolderItem(9, "", listOf(app(10, "p", Profile.PRIVATE), app(11, "q", Profile.PRIVATE)))))))
        val items = page(backup).map { it.item }
        assertEquals(listOf(4L), items.map { it.id })
        val placeholder = items.single() as WidgetItem
        assertNull(placeholder.appWidgetId)
        assertTrue(placeholder.placeholder)
        assertTrue(backup.drawerFolders.isEmpty())
    }

    @Test
    fun idsContinueAfterTheHighest() {
        val restored = Restore.restored(layout(Placed(app(40, "a"), 0, 0)), installed("a"))
        assertEquals(41L, restored.nextId)
    }

    @Test
    fun anAppWithItsActivityRenamedPointsAtTheNewOne() {
        val renamed: (String, Profile) -> List<AppKey>? = { pkg, profile -> if (pkg == "a") listOf(AppKey("a/.New", profile)) else null }
        val restored = Restore.restored(layout(Placed(app(1, "a"), 0, 0)), installed())
        val settled = Restore.settle(restored, renamed)
        assertEquals("a/.New", (page(settled).single().item as AppItem).app.component)
    }

    @Test
    fun anInstalledAppWithAnotherActivityNameIsKeptAtOnce() {
        val renamed: (String, Profile) -> List<AppKey>? = { pkg, profile -> if (pkg == "a") listOf(AppKey("a/.New", profile)) else null }
        val restored = Restore.restored(layout(Placed(app(1, "a"), 2, 2)), renamed)
        val placed = page(restored).single()
        assertEquals("a/.New", (placed.item as AppItem).app.component)
        assertEquals(2 to 2, placed.x to placed.y)
        assertTrue(restored.waiting.isEmpty())
    }

    @Test
    fun anAppHiddenMeanwhileDoesNotComeBackWithItsFolder() {
        val folder = FolderItem(5, "Gry", listOf(app(6, "a"), app(7, "b"), app(8, "c")))
        val restored = Restore.restored(layout(Placed(folder, 1, 1)), installed("a"))
        val hidden = LayoutOps.hide(restored, "a/.Main".substringBefore('/'), Profile.MAIN)
        val back = page(Restore.settle(hidden, installed("a", "b", "c"))).single().item as FolderItem
        assertEquals(listOf(7L, 8L), back.items.map { it.id })
    }

    @Test
    fun aPausedProfileKeepsItsItemsInPlace() {
        val paused: (String, Profile) -> List<AppKey>? = { pkg, profile -> if (profile == Profile.WORK) emptyList() else if (pkg == "a") listOf(AppKey("a/.Main", profile)) else null }
        val restored = Restore.restored(layout(Placed(app(1, "w", Profile.WORK), 0, 0)), paused)
        assertEquals(listOf(1L), page(restored).map { it.item.id })
    }

    @Test
    fun theRefusedClocksRowMovesUp() {
        val shifted = LayoutOps.shiftUp(layout(Placed(app(1, "a"), 0, 2), Placed(app(2, "b"), 1, 2)), 0, 2)
        assertEquals(listOf(0, 0), page(shifted).map { it.y })
    }
}
