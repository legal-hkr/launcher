package sh.hnet.launcher.search

import java.text.Normalizer

/**
 * Finding apps and shortcuts by what is typed (SPEC §9.5, LOGIKA §8.1). Case and accents make no difference, so
 * "zolw" finds "Żółw" and "wiadomosci" finds "Wiadomości". A label matches at one of three levels, best first: it
 * starts with the query, one of its words does, or the query is somewhere in it; a query of several words also
 * matches, last, when each of them is somewhere in the label. Pure Kotlin, unit-tested.
 */
object SearchMatch {
    private val MARKS = Regex("\\p{Mn}+")
    private val SPACES = Regex("\\s+")
    private val WORD_START = Regex("[\\s\\p{Punct}]")

    /** [text] in lower case without its accents; "ł", a letter of its own and not an "l" with a mark, becomes "l" (as Calendar's search). */
    fun normalize(text: String): String =
        MARKS.replace(Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD), "").replace('ł', 'l').trim().replace(SPACES, " ")

    /** How well [label] (already [normalize]d) matches [query] (already normalized): 0 best, 3 worst, null not at all. */
    fun level(label: String, query: String): Int? {
        if (query.isEmpty()) return null
        if (label.startsWith(query)) return 0
        var at = label.indexOf(query, 1)
        var inside = false
        while (at > 0) {
            if (WORD_START.matches(label[at - 1].toString())) return 1
            inside = true
            at = label.indexOf(query, at + 1)
        }
        if (inside) return 2
        val words = query.split(' ')
        return if (words.size > 1 && words.all { it in label }) 3 else null
    }

    /**
     * Whether [query] (raw, as typed) finds the private space by one of its [names] (LOGIKA §8.2): at least four
     * letters, the start of a name or of one of its words – so "prywat" finds "Przestrzeń prywatna", "przes" too.
     */
    fun findsByName(names: List<String>, query: String): Boolean {
        val q = normalize(query)
        if (q.count { it.isLetter() } < 4) return false
        return names.any { name ->
            val n = normalize(name)
            n.startsWith(q) || n.split(' ').any { it.startsWith(q) }
        }
    }

    /** The best level among [labels] (normalized); null when none matches. */
    fun bestLevel(labels: List<String>, query: String): Int? = labels.mapNotNull { level(it, query) }.minOrNull()

    /**
     * [items] that match [query] (raw, as typed), best level first; within a level in the order of [items], which the
     * caller gives in the drawer's order (so ties go A–Ż). [labels] gives each item's normalized labels.
     */
    fun <T> rank(items: List<T>, query: String, labels: (T) -> List<String>): List<T> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()
        return items.mapNotNull { item -> bestLevel(labels(item), q)?.let { item to it } }
            .sortedBy { it.second } // stable: the drawer's order stays within a level
            .map { it.first }
    }
}
