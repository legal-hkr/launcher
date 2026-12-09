package sh.hnet.launcher.ui.settings

import android.content.ActivityNotFoundException
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import sh.hnet.launcher.LauncherApplication
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.DrawerOrder
import sh.hnet.launcher.apps.Profile
import sh.hnet.launcher.search.SearchMatch
import sh.hnet.launcher.ui.components.AppIcon
import sh.hnet.launcher.ui.components.EmptyState
import sh.hnet.launcher.ui.components.MAIN_ACTION_CLEARANCE
import sh.hnet.launcher.ui.components.MainActionButton
import sh.hnet.launcher.ui.components.SettingsDescription
import sh.hnet.launcher.ui.components.SettingsGroup
import sh.hnet.launcher.ui.components.SettingsPage
import sh.hnet.launcher.ui.components.mainActionPlace
import sh.hnet.launcher.ui.components.settingsRowColors
import sh.hnet.launcher.ui.drawer.SearchField

/** An app's first launcher entry in [profile] (its icon and name for the lists), among [apps]. */
private fun entryOf(apps: Map<Profile, List<AppEntry>>, packageName: String, profile: Profile): AppEntry? =
    apps[profile]?.firstOrNull { it.key.packageName == packageName }

private val AppEntry.system: Boolean get() = info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0

/** The profiles' headers, only with a work profile (SPEC §13.3). */
@Composable
private fun profileTitle(profile: Profile, withWork: Boolean): String? =
    if (!withWork) null else stringResource(if (profile == Profile.WORK) R.string.label_work else R.string.label_personal)

/**
 * Settings › Hidden apps (SPEC §13.3): what hiding does, the hidden apps per profile (installed ones; an entry of an
 * app not installed waits for it) – a tap opens the app, Show puts it back – and the main action Hide an app.
 */
@Composable
fun HiddenAppsScreen(onBack: () -> Unit, onHideApp: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val app = context.applicationContext as LauncherApplication
    val layout by app.home.layout.collectAsStateWithLifecycle()
    val list by app.apps.apps.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]
    val order = remember(locale) { DrawerOrder(locale) }
    val hidden = remember(layout, list, order) {
        layout?.hidden.orEmpty().mapNotNull { entryOf(list.apps, it.packageName, it.profile) }
            .groupBy { it.key.profile }
            .mapValues { (_, entries) -> order.sorted(entries, label = { it.label }, tieBreak = { it.key.component }) }
    }
    val withWork = list.users.containsKey(Profile.WORK)
    Box(Modifier.fillMaxSize()) {
        SettingsPage(title = stringResource(R.string.title_hidden_apps), onBack = onBack) {
            SettingsDescription(stringResource(R.string.desc_hidden_apps))
            if (hidden.isEmpty()) {
                EmptyState(R.drawable.ic_visibility_off, stringResource(R.string.msg_no_hidden_apps), Modifier.height(360.dp))
            }
            for (profile in listOf(Profile.MAIN, Profile.WORK)) {
                val entries = hidden[profile] ?: continue
                SettingsGroup(profileTitle(profile, withWork)) {
                    for (entry in entries) {
                        row { shapes ->
                            SegmentedListItem(
                                onClick = {
                                    try {
                                        app.apps.launch(entry, view, null)
                                    } catch (_: ActivityNotFoundException) {
                                    } catch (_: SecurityException) {
                                    }
                                },
                                shapes = shapes,
                                colors = settingsRowColors(),
                                leadingContent = { AppIcon(entry, 40.dp) },
                                trailingContent = {
                                    FilledTonalButton(onClick = { app.home.show(entry.key.packageName, entry.key.profile) }, modifier = Modifier.height(40.dp)) {
                                        Text(stringResource(R.string.button_show))
                                    }
                                },
                                supportingContent = if (entry.system) ({ Text(stringResource(R.string.label_system_app)) }) else null,
                            ) {
                                Text(entry.label)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(MAIN_ACTION_CLEARANCE))
        }
        MainActionButton(R.drawable.ic_visibility_off, stringResource(R.string.button_hide_app), onClick = onHideApp, modifier = Modifier.align(Alignment.BottomCenter).mainActionPlace())
    }
}

/**
 * Settings › Hidden apps › Hide an app (SPEC §13.3): the visible apps with a search field, per profile; a tap hides
 * the app ([onHide]: the same as the menu's Hide, Undo included) and goes back.
 */
@Composable
fun HideAppScreen(onBack: () -> Unit, onHide: (AppEntry) -> Unit) {
    val app = LocalContext.current.applicationContext as LauncherApplication
    val layout by app.home.layout.collectAsStateWithLifecycle()
    val list by app.apps.apps.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]
    val order = remember(locale) { DrawerOrder(locale) }
    val query = rememberTextFieldState()
    val text = SearchMatch.normalize(query.text.toString())
    val hiddenKeys = remember(layout) { layout?.hidden.orEmpty().map { it.packageName to it.profile }.toSet() }
    // One row per app (an app with several icons is hidden whole)
    val visible = remember(list, hiddenKeys, order) {
        listOf(Profile.MAIN, Profile.WORK).associateWith { profile ->
            val entries = list.apps[profile].orEmpty().filter { (it.key.packageName to profile) !in hiddenKeys }.distinctBy { it.key.packageName }
            order.sorted(entries, label = { it.label }, tieBreak = { it.key.component })
        }.filterValues { it.isNotEmpty() }
    }
    val withWork = list.users.containsKey(Profile.WORK)
    var chosen by remember { mutableStateOf(false) }
    SettingsPage(
        title = stringResource(R.string.title_hide_app),
        onBack = onBack,
        pinned = { SearchField(query, stringResource(R.string.hint_search_apps_to_hide), onSearch = {}, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) },
    ) {
        for ((profile, entries) in visible) {
            val shown = if (text.isEmpty()) entries else entries.filter { SearchMatch.normalize(it.label).contains(text) }
            if (shown.isEmpty()) continue
            SettingsGroup(profileTitle(profile, withWork)) {
                for (entry in shown) {
                    row { shapes ->
                        SegmentedListItem(
                            // Once: the page goes back after it, a second tap mustn't hide another app
                            onClick = {
                                if (!chosen) {
                                    chosen = true
                                    onHide(entry)
                                }
                            },
                            shapes = shapes,
                            colors = settingsRowColors(),
                            leadingContent = { AppIcon(entry, 40.dp) },
                            supportingContent = if (entry.system) ({ Text(stringResource(R.string.label_system_app)) }) else null,
                        ) {
                            Text(entry.label)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
