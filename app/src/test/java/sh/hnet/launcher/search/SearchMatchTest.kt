package sh.hnet.launcher.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class SearchMatchTest {
    private fun level(label: String, query: String) = SearchMatch.level(SearchMatch.normalize(label), SearchMatch.normalize(query))

    @Test
    fun accentsAndCaseMakeNoDifference() {
        assertEquals(0, level("Żółw", "zolw"))
        assertEquals(0, level("Wiadomości", "WIADOMOSCI"))
        assertEquals(0, level("Łódź", "lodz"))
        assertEquals(0, level("zolw", "Żółw"))
    }

    @Test
    fun threeLevelsAndSeveralWords() {
        assertEquals(0, level("Kalendarz", "kal"))
        assertEquals(1, level("Google Kalendarz", "kal"))
        assertEquals(1, level("Notatki-Kalendarz", "kal"))
        assertEquals(2, level("Zakładki", "kład"))
        assertEquals(3, level("Nowa wiadomość", "wiad now"))
        assertNull(level("Kalendarz", "zegar"))
        assertNull(level("Kalendarz", ""))
    }

    @Test
    fun aWordStartBeatsAnEarlierMatchInsideAWord() {
        // "ma" is inside "Kamera" first, then starts "Mapy"
        assertEquals(1, level("Kamera Mapy", "ma"))
    }

    @Test
    fun rankKeepsTheGivenOrderWithinALevel() {
        val apps = listOf("Aparat", "Kalkulator", "Kalendarz", "Notatki kalendarza", "Zakładka")
        val ranked = SearchMatch.rank(apps, "kal") { listOf(SearchMatch.normalize(it)) }
        assertEquals(listOf("Kalkulator", "Kalendarz", "Notatki kalendarza"), ranked)
    }

    @Test
    fun bestOfSeveralLabels() {
        val shortcuts = listOf("Nowy" to "Nowe wydarzenie", "Wydarzenie" to "Wydarzenie")
        val ranked = SearchMatch.rank(shortcuts, "wyd") { listOf(SearchMatch.normalize(it.first), SearchMatch.normalize(it.second)) }
        assertEquals(listOf("Wydarzenie" to "Wydarzenie", "Nowy" to "Nowe wydarzenie"), ranked)
    }

    @Test
    fun blankQueryFindsNothing() {
        assertEquals(emptyList<String>(), SearchMatch.rank(listOf("Aparat"), "   ") { listOf(SearchMatch.normalize(it)) })
    }

    @Test
    fun privateSpaceFoundFromFourLettersOfItsNameOrAWord() {
        val names = listOf("Przestrzeń prywatna", "Prywatne")
        assertTrue(SearchMatch.findsByName(names, "prywat"))
        assertTrue(SearchMatch.findsByName(names, "przes"))
        assertTrue(SearchMatch.findsByName(names, "PRZESTRZEN"))
        assertTrue(SearchMatch.findsByName(names, "przestrzeń pry"))
        // Fewer than four letters, or not at a word's start
        assertFalse(SearchMatch.findsByName(names, "pry"))
        assertFalse(SearchMatch.findsByName(names, "watna"))
        assertFalse(SearchMatch.findsByName(names, "aparat"))
    }
}
