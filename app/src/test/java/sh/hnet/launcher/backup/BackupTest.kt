package sh.hnet.launcher.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sh.hnet.launcher.apps.AppKey
import sh.hnet.launcher.apps.Profile
import sh.hnet.launcher.layout.AppItem
import sh.hnet.launcher.layout.FolderItem
import sh.hnet.launcher.layout.Grid
import sh.hnet.launcher.layout.Layout
import sh.hnet.launcher.layout.Page
import sh.hnet.launcher.layout.Placed
import sh.hnet.launcher.layout.WidgetItem

class BackupTest {
    private val layout = Layout(
        nextId = 9,
        grids = mapOf(Layout.COMPACT to Grid(4, 5, listOf(Page(listOf(
            Placed(FolderItem(1, "Praca", listOf(AppItem(2, AppKey("a/.A", Profile.MAIN)), AppItem(3, AppKey("b/.B", Profile.WORK)))), 0, 0),
            Placed(WidgetItem(4, null, "c/.W", Profile.MAIN), 0, 1, 4, 2),
        ))))),
        dock = listOf(AppItem(5, AppKey("d/.D", Profile.MAIN))),
    )

    private fun file(layout: Layout? = this.layout) = BackupFile(appVersion = "0.3.0", appVersionCode = 4, createdAt = "2026-12-17T12:00:00Z", settings = BackupSettings(iconShape = "square", labels = false), layout = layout)

    @Test
    fun roundTrip() {
        val check = Backup.check(Backup.encode(file()))
        assertTrue(check is BackupCheck.Valid)
        assertEquals(file(), (check as BackupCheck.Valid).backup)
    }

    @Test
    fun otherJsonIsNotOurs() {
        assertTrue(Backup.check("""{"format":"sh.hnet.calendar.backup","formatVersion":1}""") is BackupCheck.NotOurs)
        assertTrue(Backup.check("not json") is BackupCheck.NotOurs)
    }

    @Test
    fun newerFormatIsNewer() {
        val text = Backup.encode(file()).replace("\"formatVersion\": 1,", "\"formatVersion\": 2,")
        assertTrue(Backup.check(text) is BackupCheck.Newer)
    }

    @Test
    fun aLayoutOutsideItsGridIsRefused() {
        val broken = layout.copy(grids = mapOf(Layout.COMPACT to Grid(4, 5, listOf(Page(listOf(Placed(AppItem(1, AppKey("a/.A", Profile.MAIN)), 4, 0)))))))
        assertTrue(Backup.check(Backup.encode(file(broken))) is BackupCheck.NotOurs)
    }

    @Test
    fun withoutALayout() {
        val check = Backup.check(Backup.encode(file(null)))
        assertEquals(null, (check as BackupCheck.Valid).backup.layout)
    }
}
