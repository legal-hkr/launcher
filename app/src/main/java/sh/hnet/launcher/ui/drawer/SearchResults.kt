package sh.hnet.launcher.ui.drawer

import android.util.Patterns
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.AppKey
import sh.hnet.launcher.apps.Browser
import sh.hnet.launcher.apps.Profile
import sh.hnet.launcher.apps.ShortcutEntry
import sh.hnet.launcher.search.SearchEngine
import sh.hnet.launcher.search.WebQuery
import sh.hnet.launcher.ui.components.RowIcon
import sh.hnet.launcher.ui.components.ShortcutIcon
import sh.hnet.launcher.ui.components.groupShapes
import sh.hnet.launcher.ui.components.settingsRowColors

/** A row of the Internet section (SPEC §9.4): open [text] as an address, or search it. */
sealed interface WebRow {
    val text: String

    data class Open(override val text: String) : WebRow
    data class Search(override val text: String) : WebRow
}

/**
 * The Internet rows for [query]: Open first when it looks like an address, then Search. None without a default
 * browser, or when [engine] is the browser's own and it doesn't take searches (SPEC §9.6: no section then).
 */
fun internetRows(query: String, browser: Browser?, engine: SearchEngine): List<WebRow> {
    val text = WebQuery.clean(query)
    if (text.isEmpty() || browser == null || (engine == SearchEngine.BROWSER && !browser.searches)) return emptyList()
    val search = WebRow.Search(text)
    return if (WebQuery.looksLikeAddress(text) { Patterns.WEB_URL.matcher(it).matches() }) listOf(WebRow.Open(text), search) else listOf(search)
}

/** What [query] found among the apps and the shortcuts of [profiles], and whether it names the private space. */
class SearchFound(val query: String, val profiles: Set<Profile>, val apps: List<AppEntry>, val shortcuts: List<ShortcutEntry>, val privateSpace: Boolean = false) {
    val isEmpty: Boolean get() = apps.isEmpty() && shortcuts.isEmpty() && !privateSpace
}

/**
 * The results (SPEC §9.4): sections Internet, Apps and Shortcuts, each with its header; Internet only in the search
 * sheet. Apps are the drawer's cells; [highlightFirstApp] marks the one Enter opens (the drawer's field). A drag
 * on the list hides the keyboard, as it is in the way of the results.
 */
@Composable
fun SearchResultsGrid(
    web: List<WebRow>,
    browser: Browser?,
    engine: SearchEngine,
    found: SearchFound,
    /** The private space's tile, shown first among the apps when the query names it (LOGIKA §18.5). */
    privateTile: PrivateSpaceTile?,
    apps: (AppKey) -> AppEntry?,
    columns: Int,
    iconSize: Dp,
    highlightFirstApp: Boolean,
    contentPadding: PaddingValues,
    scroll: NestedScrollConnection,
    onWeb: (WebRow) -> Unit,
    onOpen: (AppEntry, Rect) -> Unit,
    onOpenShortcut: (ShortcutEntry, Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberLazyGridState()
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = state,
        contentPadding = contentPadding,
        modifier = modifier.fillMaxSize().nestedScroll(scroll),
    ) {
        if (web.isNotEmpty() && browser != null) {
            sectionHeader("internet", R.string.title_section_internet)
            itemsIndexed(web, key = { _, row -> if (row is WebRow.Open) "web:open" else "web:search" }, span = { _, _ -> GridItemSpan(maxLineSpan) }) { index, row ->
                // Search with DuckDuckGo names both, "DuckDuckGo (Vanadium)"; the rest names the browser
                val supporting = if (row is WebRow.Search && engine == SearchEngine.DUCKDUCKGO) {
                    stringResource(R.string.label_engine_in_browser, DUCKDUCKGO_NAME, browser.label)
                } else {
                    browser.label
                }
                SegmentedListItem(
                    onClick = { onWeb(row) },
                    shapes = groupShapes(index, web.size),
                    colors = settingsRowColors(),
                    leadingContent = { RowIcon(if (row is WebRow.Open) R.drawable.ic_public else R.drawable.ic_search) },
                    supportingContent = { Text(supporting, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.padding(horizontal = ROW_INSET, vertical = 1.dp),
                ) {
                    Text(
                        if (row is WebRow.Open) stringResource(R.string.label_web_open, row.text) else stringResource(R.string.label_web_search, row.text),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        val tile = privateTile?.takeIf { found.privateSpace }
        if (found.apps.isNotEmpty() || tile != null) {
            sectionHeader("apps", R.string.title_section_apps)
            if (tile != null) item(key = "private_space") { PrivateSpaceCell(tile, iconSize) }
            itemsIndexed(found.apps, key = { _, entry -> "app:" + entry.key.component + ":" + entry.key.profile }) { index, entry ->
                AppCell(entry, iconSize, highlighted = false, selected = highlightFirstApp && index == 0, onOpen = onOpen)
            }
        }
        if (found.shortcuts.isNotEmpty()) {
            sectionHeader("shortcuts", R.string.title_section_shortcuts)
            itemsIndexed(found.shortcuts, key = { _, entry -> "shortcut:" + entry.key }, span = { _, _ -> GridItemSpan(maxLineSpan) }) { index, entry ->
                ShortcutRow(entry, apps, index, found.shortcuts.size, onOpenShortcut)
            }
        }
    }
}

private const val DUCKDUCKGO_NAME = "DuckDuckGo"

/** Rows stand 16 dp from the sheet's sides: the grid's 12 dp and these 4. */
private val ROW_INSET = 4.dp

private fun LazyGridScope.sectionHeader(key: String, title: Int) {
    item(key = "header:$key", span = { GridItemSpan(maxLineSpan) }) {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 32.dp - 12.dp, top = 16.dp, bottom = 8.dp),
        )
    }
}

@Composable
private fun ShortcutRow(entry: ShortcutEntry, apps: (AppKey) -> AppEntry?, index: Int, count: Int, onOpen: (ShortcutEntry, Rect) -> Unit) {
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val app = entry.app?.let(apps)
    val colors = settingsRowColors()
    SegmentedListItem(
        onClick = { onOpen(entry, bounds) },
        shapes = groupShapes(index, count),
        colors = colors,
        leadingContent = {
            ShortcutIcon(entry, app, 40.dp, MaterialTheme.colorScheme.surfaceContainer, Modifier.onGloballyPositioned { bounds = it.boundsInWindow() })
        },
        supportingContent = app?.let { { Text(it.label, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        modifier = Modifier.padding(horizontal = ROW_INSET, vertical = 1.dp),
    ) {
        Column(verticalArrangement = Arrangement.Center) {
            Text(entry.shortLabel.ifEmpty { entry.longLabel }, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
