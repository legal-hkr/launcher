package sh.hnet.launcher.apps

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerOrderTest {
    private val polish = DrawerOrder(Locale.forLanguageTag("pl"))
    private val english = DrawerOrder(Locale.ENGLISH)

    private fun DrawerOrder.sort(vararg labels: String) = sorted(labels.toList(), label = { it }, tieBreak = { it })

    @Test
    fun polishLettersFollowTheirBaseLetters() {
        assertEquals(
            listOf("Aparat", "ąbc", "Cebula", "Ćma", "Lupa", "Łódź", "Zegar", "Źródło", "Żółw"),
            polish.sort("Żółw", "Zegar", "Łódź", "Lupa", "Ćma", "Cebula", "Aparat", "Źródło", "ąbc"),
        )
    }

    @Test
    fun caseMakesNoDifference() {
        assertEquals(listOf("aparat", "Bilety", "cebula"), polish.sort("cebula", "Bilety", "aparat"))
    }

    @Test
    fun polishLettersAreSectionsOfTheirOwn() {
        assertEquals(listOf("A", "Ą", "C", "Ć", "L", "Ł", "Ó", "Ś", "Z", "Ż"), listOf("aparat", "ąbc", "Cebula", "ćma", "Lupa", "Łódź", "Ósemka", "Środa", "Zegar", "Żółw").map(polish::section))
    }

    @Test
    fun accentedLettersJoinTheirBaseLetterWhereTheLanguageSaysSo() {
        // French É is an E in Polish order too; Ć is a C in English
        assertEquals("E", polish.section("Éclair"))
        assertEquals("C", english.section("Ćma"))
        assertEquals("E", english.section("éclair"))
    }

    @Test
    fun digitsAndSignsGoToOneSection() {
        assertEquals(listOf("#", "#", "#"), listOf("7-Zip", "\"Quote\"", "").map(polish::section))
    }

    @Test
    fun sectionsAreRunsOfTheSortedList() {
        val labels = listOf("Żółw", "Zegar", "Łódź", "Lupa", "Ćma", "Cebula", "Aparat", "Éclair", "Ekran", "Eta", "2048")
        for (order in listOf(polish, english)) {
            val sections = order.sorted(labels, { it }, { it }).map(order::section)
            val runs = sections.zipWithNext().count { (a, b) -> a != b } + 1
            assertEquals("each letter in one run: $sections", sections.distinct().size, runs)
        }
    }

    @Test
    fun equalLabelsKeepAStableOrder() {
        val items = listOf("Kalendarz" to "b/1", "Kalendarz" to "a/1")
        assertEquals(listOf("a/1", "b/1"), polish.sorted(items, { it.first }, { it.second }).map { it.second })
    }
}
