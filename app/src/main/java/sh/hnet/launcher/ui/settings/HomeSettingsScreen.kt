package sh.hnet.launcher.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import sh.hnet.launcher.COLUMN_CHOICES
import sh.hnet.launcher.IconSize
import sh.hnet.launcher.LauncherApplication
import sh.hnet.launcher.R
import sh.hnet.launcher.ROW_CHOICES
import sh.hnet.launcher.apps.Browser
import sh.hnet.launcher.layout.LayoutOps
import sh.hnet.launcher.search.SearchEngine
import sh.hnet.launcher.ui.components.ConfirmDestructiveDialog
import sh.hnet.launcher.ui.components.DestructiveButton
import sh.hnet.launcher.ui.components.RowIcon
import sh.hnet.launcher.ui.components.SettingsGroup
import sh.hnet.launcher.ui.components.SettingsPage
import sh.hnet.launcher.ui.components.SettingsSwitchRow
import sh.hnet.launcher.ui.components.settingsRowColors

/**
 * Settings › Home screen (SPEC §15.2): Layout (columns, rows, icon size; no dock limit – owner, 9 Dec 2026), Behavior (labels, two-line labels,
 * search field, the search engine – owner, 8 Dec 2026 – with the check row when Internet search can't work, new apps,
 * wallpaper scroll, swipe down), and Reset layout last.
 */
@Composable
fun HomeSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as LauncherApplication
    val preferences = app.preferences
    val scope = rememberCoroutineScope()
    val layout by app.home.layout.collectAsStateWithLifecycle()
    val grid = layout?.let { LayoutOps.grid(it) }
    val iconSize by preferences.iconSize.collectAsStateWithLifecycle(IconSize.MEDIUM)
    val labels by preferences.labels.collectAsStateWithLifecycle(true)
    val twoLines by preferences.twoLineLabels.collectAsStateWithLifecycle(false)
    val searchField by preferences.searchField.collectAsStateWithLifecycle(true)
    val engine by preferences.searchEngine.collectAsStateWithLifecycle(SearchEngine.DUCKDUCKGO)
    val newApps by preferences.newAppsOnHome.collectAsStateWithLifecycle(true)
    val wallpaperScroll by preferences.wallpaperScroll.collectAsStateWithLifecycle(true)
    val swipeDown by preferences.swipeDown.collectAsStateWithLifecycle(false)
    val browser by app.apps.browser.collectAsStateWithLifecycle()
    val browserChecked by app.apps.browserChecked.collectAsStateWithLifecycle()
    // The default browser may change in the system's settings (the check row's link): asked again on every return
    LifecycleResumeEffect(Unit) {
        app.apps.refreshBrowser()
        onPauseOrDispose {}
    }
    var confirmReset by remember { mutableStateOf(false) }
    SettingsPage(title = stringResource(R.string.title_home_screen), onBack = onBack) {
        SettingsGroup(stringResource(R.string.title_group_layout)) {
            // The grid lives in the layout (it is rebuilt for a new size, LOGIKA [D1]): shown once the layout is read
            if (grid != null) {
                row { shapes ->
                    ChoiceRow(shapes, stringResource(R.string.title_columns), COLUMN_CHOICES.map { it to it.toString() }, grid.columns) { app.home.resizeGrid(it, grid.rows) }
                }
                row { shapes ->
                    ChoiceRow(shapes, stringResource(R.string.title_rows), ROW_CHOICES.map { it to it.toString() }, grid.rows) { app.home.resizeGrid(grid.columns, it) }
                }
            }
            row { shapes ->
                val sizes = listOf(IconSize.SMALL to stringResource(R.string.label_small), IconSize.MEDIUM to stringResource(R.string.label_medium), IconSize.LARGE to stringResource(R.string.label_large))
                ChoiceRow(shapes, stringResource(R.string.title_icon_size), sizes, iconSize) { scope.launch { preferences.setIconSize(it) } }
            }
        }
        SettingsGroup(stringResource(R.string.title_group_behavior)) {
            row { shapes ->
                SettingsSwitchRow(shapes, R.drawable.ic_label, stringResource(R.string.title_labels), labels, onCheckedChange = { scope.launch { preferences.setLabels(it) } })
            }
            // Two lines only mean something with labels shown
            if (labels) {
                row { shapes ->
                    SettingsSwitchRow(shapes, R.drawable.ic_wrap_text, stringResource(R.string.title_two_line_labels), twoLines, onCheckedChange = { scope.launch { preferences.setTwoLineLabels(it) } })
                }
            }
            row { shapes ->
                SettingsSwitchRow(shapes, R.drawable.ic_search, stringResource(R.string.title_search_field), searchField, onCheckedChange = { scope.launch { preferences.setSearchField(it) } }, supporting = stringResource(R.string.desc_search_field))
            }
            row { shapes ->
                val engines = listOf(SearchEngine.DUCKDUCKGO to stringResource(R.string.label_engine_duckduckgo), SearchEngine.BROWSER to stringResource(R.string.label_engine_browser))
                ChoiceRow(shapes, stringResource(R.string.title_search_engine), engines, engine) { scope.launch { preferences.setSearchEngine(it) } }
            }
            // Not before the browser was asked: null means "not known yet" until then
            webSearchProblem(browser, engine).takeIf { browserChecked }?.let { problem ->
                row { shapes -> WebSearchUnavailableRow(shapes, stringResource(problem)) }
            }
            row { shapes ->
                SettingsSwitchRow(shapes, R.drawable.ic_add_to_home_screen, stringResource(R.string.title_new_apps), newApps, onCheckedChange = { scope.launch { preferences.setNewAppsOnHome(it) } })
            }
            row { shapes ->
                SettingsSwitchRow(shapes, R.drawable.ic_wallpaper, stringResource(R.string.title_wallpaper_scroll), wallpaperScroll, onCheckedChange = { scope.launch { preferences.setWallpaperScroll(it) } })
            }
            row { shapes ->
                SettingsSwitchRow(shapes, R.drawable.ic_swipe_down, stringResource(R.string.title_swipe_down), swipeDown, onCheckedChange = { scope.launch { preferences.setSwipeDown(it) } }, supporting = stringResource(R.string.desc_swipe_down_search))
            }
        }
        Spacer(Modifier.height(8.dp))
        DestructiveButton(stringResource(R.string.title_reset_layout), R.drawable.ic_restart_alt, onClick = { confirmReset = true }, modifier = Modifier.padding(horizontal = 16.dp), enabled = layout != null)
    }
    if (confirmReset) {
        ConfirmDestructiveDialog(
            R.drawable.ic_restart_alt,
            stringResource(R.string.title_reset_layout_dialog),
            AnnotatedString(stringResource(R.string.desc_reset_layout)),
            confirmLabel = stringResource(R.string.button_reset),
            onConfirm = {
                confirmReset = false
                app.home.resetLayout()
            },
            onDismiss = { confirmReset = false },
        )
    }
}

/**
 * Why "Search" in the search sheet can't reach the Internet (SPEC §9.6, LOGIKA §8.4), or null when it can: DuckDuckGo
 * needs a default browser; the browser's own engine also needs it to take `WEB_SEARCH`.
 */
private fun webSearchProblem(browser: Browser?, engine: SearchEngine): Int? = when {
    browser == null -> R.string.desc_web_search_no_browser
    engine == SearchEngine.BROWSER && !browser.searches -> R.string.desc_web_search_unavailable
    else -> null
}

/** The family's check row for a problem (SPEC §9.6): the icon on `errorContainer`, a link to the system's default apps. */
@Composable
private fun WebSearchUnavailableRow(shapes: ListItemShapes, text: String) {
    val context = LocalContext.current
    SegmentedListItem(
        onClick = {
            try {
                context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                // A system without the page: nothing to open
            }
        },
        shapes = shapes,
        colors = settingsRowColors(),
        leadingContent = { RowIcon(R.drawable.ic_public, error = true) },
        trailingContent = { Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null) },
        supportingContent = { Text(text, color = MaterialTheme.colorScheme.error) },
    ) {
        Text(stringResource(R.string.title_web_search_unavailable))
    }
}
