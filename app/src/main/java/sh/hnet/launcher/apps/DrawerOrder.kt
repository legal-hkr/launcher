package sh.hnet.launcher.apps

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/**
 * The drawer's order and its fast scroller's letters (SPEC §6.3–6.4, LOGIKA §7.2), for the app's language: in Polish
 * ą comes after a, ł after l and ż last, and each of them is a section of its own; in English an accented letter
 * belongs to its base letter. Pure Kotlin, unit-tested.
 */
class DrawerOrder(private val locale: Locale) {
    // Case makes no difference to the order, accents do (Polish letters are letters of their own there)
    private val collator: Collator = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
    private val primary: Collator = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }

    /** [items] in the drawer's order by [label]; equal labels keep a stable order by [tieBreak]. */
    fun <T> sorted(items: List<T>, label: (T) -> String, tieBreak: (T) -> String): List<T> =
        items.map { Triple(collator.getCollationKey(label(it).trim()), tieBreak(it), it) }
            .sortedWith { a, b -> a.first.compareTo(b.first).takeIf { it != 0 } ?: a.second.compareTo(b.second) }
            .map { it.third }

    /**
     * The fast scroller's letter for [label]: its first letter in upper case, or [OTHER] for a digit or a sign. A letter
     * with an accent is its own section only where the language's order makes it a letter of its own (Ł, Ś, Ż in
     * Polish); otherwise it joins its base letter (É under E), so every section is one run of the sorted list.
     */
    fun section(label: String): String {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return OTHER
        val codePoint = trimmed.codePointAt(0)
        if (!Character.isLetter(codePoint)) return OTHER
        val letter = String(Character.toChars(codePoint)).uppercase(locale)
        val base = baseLetter(letter)
        return if (base.isNotEmpty() && base != letter && primary.compare(letter, base) == 0) base else letter
    }

    private fun baseLetter(letter: String): String =
        MARKS.replace(Normalizer.normalize(letter, Normalizer.Form.NFD), "").replace('Ł', 'L')

    companion object {
        /** The section of labels that start with a digit or a sign. */
        const val OTHER = "#"
        private val MARKS = Regex("\\p{Mn}+")
    }
}
