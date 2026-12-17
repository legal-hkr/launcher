package sh.hnet.launcher.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import sh.hnet.launcher.BuildConfig
import sh.hnet.launcher.LauncherApplication
import sh.hnet.launcher.R
import sh.hnet.launcher.layout.LayoutOps
import sh.hnet.launcher.ui.components.LocalIconShape
import sh.hnet.launcher.ui.components.ProblemCard
import sh.hnet.launcher.ui.components.SettingsGroup
import sh.hnet.launcher.ui.components.SettingsLinkRow
import sh.hnet.launcher.ui.components.SettingsNavigationRow
import sh.hnet.launcher.ui.components.SettingsPage

/**
 * The Settings root, the bottom page of the settings' activity (SPEC §15.1). First, when another app is the home
 * screen, the family's problem card with the role request (SPEC §15.3, the family's neutral card with one action
 * rather than the SPEC's error card with two: a request without a dialog opens the system's page by itself). Then
 * Appearance (Home screen, Icons, App drawer), Privacy (Hidden apps, Private space), App (Default home screen, Language), Data
 * (Backup and restore, Reset) and About on its own.
 */
@Composable
fun SettingsRootScreen(onBack: () -> Unit, onOpenDrawer: () -> Unit, onOpenHome: () -> Unit, onOpenIcons: () -> Unit, onOpenHidden: () -> Unit, onOpenPrivateSpace: () -> Unit, onOpenLanguage: () -> Unit, onOpenBackup: () -> Unit, onOpenReset: () -> Unit, onOpenAbout: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as LauncherApplication
    val version = BuildConfig.VERSION_NAME.removePrefix("v")
    // Read on every composition: changing it recreates the activity anyway
    val language = appLanguages.firstOrNull { it.tag == currentLanguageTag(context) } ?: appLanguages.first()
    var home by remember { mutableStateOf(HomeRole.isHeld(context)) }
    // The role changes outside the app (the system's home page); looked at again whenever the page comes back
    LifecycleResumeEffect(Unit) {
        home = HomeRole.isHeld(context)
        onPauseOrDispose {}
    }
    val askRole = rememberHomeRoleAsk { home = HomeRole.isHeld(context) }
    val recent by app.preferences.recentEnabled.collectAsStateWithLifecycle(true)
    val layout by app.home.layout.collectAsStateWithLifecycle()
    val appList by app.apps.apps.collectAsStateWithLifecycle()
    val grid = layout?.let { LayoutOps.grid(it) }
    val searchField by app.preferences.searchField.collectAsStateWithLifecycle(true)
    val privateShown = rememberPrivateSpaceShown(home)
    SettingsPage(title = stringResource(R.string.title_settings), onBack = onBack) {
        if (!home) {
            ProblemCard(R.drawable.ic_home, stringResource(R.string.title_not_home), stringResource(R.string.desc_not_home), action = stringResource(R.string.button_set), onAction = askRole)
        }
        SettingsGroup(stringResource(R.string.title_group_appearance)) {
            row { shapes ->
                // "Grid 4 × 5, search" (SPEC §15.1 without the dock's limit); the grid once the layout is read
                val summary = grid?.let {
                    stringResource(if (searchField) R.string.desc_home_screen_summary else R.string.desc_home_screen_summary_no_search, it.columns, it.rows)
                }
                SettingsNavigationRow(shapes, R.drawable.ic_home, stringResource(R.string.title_home_screen), summary, onClick = onOpenHome)
            }
            row { shapes ->
                SettingsNavigationRow(shapes, R.drawable.ic_interests, stringResource(R.string.title_icons), stringResource(R.string.desc_icons_shape, shapeName(LocalIconShape.current)), onClick = onOpenIcons)
            }
            row { shapes ->
                SettingsNavigationRow(shapes, R.drawable.ic_apps, stringResource(R.string.title_app_drawer), if (recent) stringResource(R.string.title_recent) else null, onClick = onOpenDrawer)
            }
        }
        SettingsGroup(stringResource(R.string.title_group_privacy)) {
            row { shapes ->
                // As the list counts them: installed apps (an entry of an app not installed waits for it)
                val count = layout?.hidden?.count { hidden -> appList.apps[hidden.profile].orEmpty().any { it.key.packageName == hidden.packageName } } ?: 0
                SettingsNavigationRow(shapes, R.drawable.ic_visibility_off, stringResource(R.string.title_hidden_apps), pluralStringResource(R.plurals.plural_apps, count, count), onClick = onOpenHidden)
            }
            if (privateShown) {
                row { shapes -> PrivateSpaceRow(shapes, home, onOpen = onOpenPrivateSpace) }
            }
        }
        SettingsGroup(stringResource(R.string.title_settings_group_app)) {
            row { shapes ->
                SettingsLinkRow(
                    shapes,
                    R.drawable.ic_home_app_logo,
                    stringResource(R.string.title_default_home),
                    stringResource(if (home) R.string.label_this_app else R.string.label_another_app),
                    onClick = { HomeRole.openHomeSettings(context) },
                )
            }
            row { shapes ->
                SettingsNavigationRow(shapes, R.drawable.ic_translate, stringResource(R.string.title_settings_language), stringResource(language.name), onClick = onOpenLanguage)
            }
        }
        SettingsGroup(stringResource(R.string.title_settings_group_data)) {
            row { shapes ->
                SettingsNavigationRow(shapes, R.drawable.ic_settings_backup_restore, stringResource(R.string.title_backup), stringResource(R.string.desc_backup_row), onClick = onOpenBackup)
            }
            row { shapes ->
                SettingsNavigationRow(shapes, R.drawable.ic_restart_alt, stringResource(R.string.title_settings_reset), stringResource(R.string.desc_settings_reset_row), onClick = onOpenReset)
            }
        }
        SettingsGroup {
            row { shapes ->
                SettingsNavigationRow(shapes, R.drawable.ic_info, stringResource(R.string.title_settings_about), stringResource(R.string.label_version_value, version), onClick = onOpenAbout)
            }
        }
    }
}
