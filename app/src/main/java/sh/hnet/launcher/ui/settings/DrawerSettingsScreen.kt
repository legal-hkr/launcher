package sh.hnet.launcher.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import sh.hnet.launcher.LauncherApplication
import sh.hnet.launcher.R
import sh.hnet.launcher.ui.components.SettingsGroup
import sh.hnet.launcher.ui.components.SettingsPage
import sh.hnet.launcher.ui.components.SettingsSwitchRow

/** Settings › App drawer (SPEC §15.5): Recently opened (turning it off deletes the record) and Show the keyboard at once. */
@Composable
fun DrawerSettingsScreen(onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as LauncherApplication
    val preferences = app.preferences
    val scope = rememberCoroutineScope()
    val recent by preferences.recentEnabled.collectAsStateWithLifecycle(true)
    val keyboard by preferences.keyboardAtOnce.collectAsStateWithLifecycle(false)
    SettingsPage(title = stringResource(R.string.title_app_drawer), onBack = onBack) {
        SettingsGroup {
            row { shapes ->
                SettingsSwitchRow(shapes, R.drawable.ic_history, stringResource(R.string.title_recent), recent, onCheckedChange = { on ->
                    scope.launch { preferences.setRecentEnabled(on) }
                    if (!on) app.recents.clear()
                }, supporting = stringResource(R.string.desc_recent))
            }
            row { shapes ->
                SettingsSwitchRow(shapes, R.drawable.ic_keyboard, stringResource(R.string.title_keyboard_drawer), keyboard, onCheckedChange = { on ->
                    scope.launch { preferences.setKeyboardAtOnce(on) }
                }, supporting = stringResource(R.string.desc_keyboard_drawer))
            }
        }
    }
}
