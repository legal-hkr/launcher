package sh.hnet.launcher.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebQueryTest {
    // Stands in for Patterns.WEB_URL, which is Android's
    private val anyUrl: (String) -> Boolean = { true }

    @Test
    fun addresses() {
        assertTrue(WebQuery.looksLikeAddress("hnet.sh", anyUrl))
        assertTrue(WebQuery.looksLikeAddress("  git.hnet.sh/hkr/launcher ", anyUrl))
        assertTrue(WebQuery.looksLikeAddress("https://hnet.sh", anyUrl))
    }

    @Test
    fun notAddresses() {
        assertFalse(WebQuery.looksLikeAddress("kino dziś", anyUrl))
        assertFalse(WebQuery.looksLikeAddress("hnet", anyUrl))
        assertFalse(WebQuery.looksLikeAddress(".sh", anyUrl))
        assertFalse(WebQuery.looksLikeAddress("koniec.", anyUrl))
        assertFalse(WebQuery.looksLikeAddress("hnet.sh", { false }))
        assertFalse(WebQuery.looksLikeAddress("", anyUrl))
        // Schemes a browser doesn't open, though Android's URL pattern takes them
        assertFalse(WebQuery.looksLikeAddress("ftp://example.com", anyUrl))
        assertFalse(WebQuery.looksLikeAddress("rtsp://example.com/stream", anyUrl))
        assertTrue(WebQuery.looksLikeAddress("HTTPS://example.com", anyUrl))
    }

    @Test
    fun schemeAddedOnlyWhenMissing() {
        assertEquals("https://hnet.sh", WebQuery.url(" hnet.sh "))
        assertEquals("http://hnet.sh", WebQuery.url("http://hnet.sh"))
    }

    @Test
    fun duckDuckGoResults() {
        assertEquals("https://duckduckgo.com/?q=kino+dzi%C5%9B", WebQuery.duckDuckGoUrl(" kino dziś "))
        assertEquals("https://duckduckgo.com/?q=a%26b%3Dc%23d", WebQuery.duckDuckGoUrl("a&b=c#d"))
    }

    @Test
    fun engineDefaultsToDuckDuckGo() {
        assertEquals(SearchEngine.DUCKDUCKGO, SearchEngine.of(null))
        assertEquals(SearchEngine.DUCKDUCKGO, SearchEngine.of("something removed"))
        assertEquals(SearchEngine.BROWSER, SearchEngine.of("browser"))
    }
}
