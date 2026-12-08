package sh.hnet.launcher.search

import java.net.URLEncoder

/**
 * Where "Search" sends the text (owner, 8 Dec 2026, a deviation from SPEC §9.6). [DUCKDUCKGO] (the default): the
 * launcher makes DuckDuckGo's results address and the default browser opens it – one step in every browser.
 * [BROWSER]: `ACTION_WEB_SEARCH` to the default browser and its own engine; Chromium (Vanadium) only puts the text in
 * its search bar there and waits for a second confirmation.
 */
enum class SearchEngine(val key: String) {
    DUCKDUCKGO("duckduckgo"),
    BROWSER("browser"),
    ;

    companion object {
        fun of(key: String?): SearchEngine = entries.firstOrNull { it.key == key } ?: DUCKDUCKGO
    }
}

/**
 * What the search field hands to the browser (SPEC §9.4–9.6, LOGIKA §8.4): text that looks like an address opens as a
 * page, anything else is searched with the browser's own search engine. The launcher never connects to the Internet
 * and keeps nothing that was typed. Pure Kotlin, unit-tested; [isWebUrl] is Android's `Patterns.WEB_URL`, given by
 * the caller.
 */
object WebQuery {
    private val SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")
    private val WEB_SCHEMES = setOf("http://", "https://")

    /** The text as it goes out: without the spaces around it. */
    fun clean(text: String): String = text.trim()

    /** An address: no spaces, a dot between two parts, http or https or no scheme, and a URL as Android reads one. */
    fun looksLikeAddress(text: String, isWebUrl: (String) -> Boolean): Boolean {
        val t = clean(text)
        if (t.isEmpty() || t.any { it.isWhitespace() }) return false
        // Android's pattern takes ftp:// and rtsp:// too, which a browser doesn't open
        SCHEME.find(t)?.let { if (it.value.lowercase() !in WEB_SCHEMES) return false }
        val host = t.replace(SCHEME, "").substringBefore('/')
        val dot = host.indexOf('.')
        if (dot <= 0 || dot == host.length - 1) return false
        return isWebUrl(t)
    }

    /** DuckDuckGo's results for [text]. */
    fun duckDuckGoUrl(text: String): String = "https://duckduckgo.com/?q=" + URLEncoder.encode(clean(text), Charsets.UTF_8)

    /** The address to open: `https://` in front when it has no scheme of its own. */
    fun url(text: String): String {
        val t = clean(text)
        return if (SCHEME.containsMatchIn(t)) t else "https://$t"
    }
}
