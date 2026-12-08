package sh.hnet.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Test
import sh.hnet.launcher.apps.AppKey
import sh.hnet.launcher.apps.Profile

class RecentListTest {
    private fun app(name: String, profile: Profile = Profile.MAIN) = AppKey("pkg.$name/.Main", profile)

    @Test
    fun newestFirstWithoutRepeatsAndAtMostFour() {
        var list = emptyList<AppKey>()
        for (name in listOf("a", "b", "c", "a", "d", "e")) list = RecentList.pushed(list, app(name))
        assertEquals(listOf("e", "d", "a", "c").map { app(it) }, list)
    }

    @Test
    fun uninstalledAppsLeaveAtTheNextRecord() {
        val list = listOf(app("a"), app("gone"), app("b"))
        assertEquals(listOf(app("c"), app("a"), app("b")), RecentList.pushed(list, app("c")) { it != app("gone") })
    }

    @Test
    fun theSameAppInTheWorkProfileIsAnotherEntry() {
        val list = RecentList.pushed(RecentList.pushed(emptyList(), app("a")), app("a", Profile.WORK))
        assertEquals(listOf(app("a", Profile.WORK), app("a")), list)
    }

    @Test
    fun fourOfEachProfile() {
        var list = emptyList<AppKey>()
        list = RecentList.pushed(list, app("w", Profile.WORK))
        for (name in listOf("a", "b", "c", "d", "e")) list = RecentList.pushed(list, app(name))
        assertEquals(listOf("e", "d", "c", "b").map { app(it) } + app("w", Profile.WORK), list)
    }

    @Test
    fun privateSpaceIsNeverRecorded() {
        val list = RecentList.pushed(listOf(app("a")), app("b", Profile.PRIVATE))
        assertEquals(listOf(app("a")), list)
        assertEquals(emptyList<AppKey>(), RecentList.decode("""{"formatVersion":1,"apps":[{"component":"x/.Y","profile":"private"}]}"""))
    }

    @Test
    fun roundTrip() {
        val list = listOf(app("a"), app("b", Profile.WORK))
        assertEquals(list, RecentList.decode(RecentList.encode(list)))
        assertEquals(true, RecentList.encode(list).contains("\"profile\":\"work\""))
    }

    @Test
    fun anUnreadableOrNewerFileIsAnEmptyList() {
        assertEquals(emptyList<AppKey>(), RecentList.decode("not json"))
        assertEquals(emptyList<AppKey>(), RecentList.decode("""{"formatVersion":2,"apps":[{"component":"x/.Y","profile":"main"}]}"""))
        assertEquals(emptyList<AppKey>(), RecentList.decode("""{"apps":[{"component":"x/.Y","profile":"tablet"}]}"""))
    }
}
