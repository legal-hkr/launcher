package sh.hnet.launcher.ui.settings

import android.content.IntentSender
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import sh.hnet.launcher.LauncherApplication
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.PrivateSpace
import sh.hnet.launcher.apps.PrivateState
import sh.hnet.launcher.apps.startInFront
import sh.hnet.launcher.ui.components.RowIcon
import sh.hnet.launcher.ui.components.SettingsDescription
import sh.hnet.launcher.ui.components.SettingsGroup
import sh.hnet.launcher.ui.components.SettingsLinkRow
import sh.hnet.launcher.ui.components.SettingsNavigationRow
import sh.hnet.launcher.ui.components.SettingsPage
import sh.hnet.launcher.ui.components.settingsRowColors

/**
 * Settings › Privacy › Private space (SPEC §14.5, LOGIKA §18.8): what the space is, then – without one – Set up, the
 * system's page, which sets one up; with one its state, whether its tile shows in the drawer (the system's setting)
 * and the system's page for it. Nothing of it goes into a backup.
 */
@Composable
fun PrivateSpaceScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as LauncherApplication
    val appList by app.apps.apps.collectAsStateWithLifecycle()
    // Asked again whenever the page comes back (the space may have been set up or removed meanwhile)
    val settings = rememberPrivateSpaceSettings()
    val space = appList.privateSpace
    val open: () -> Unit = {
        settings?.let { sender ->
            try {
                startInFront(context, sender)
            } catch (_: IntentSender.SendIntentException) {
                // The system's page went meanwhile: nothing to open
            }
        }
    }
    SettingsPage(title = stringResource(R.string.label_private_space), onBack = onBack) {
        SettingsDescription(stringResource(R.string.desc_private_space))
        SettingsGroup {
            if (space == null) {
                if (settings != null) {
                    row { shapes -> SettingsLinkRow(shapes, R.drawable.ic_lock, stringResource(R.string.title_private_setup), stringResource(R.string.label_system_settings), onClick = open) }
                }
            } else {
                row { shapes ->
                    PlainRow(shapes, if (space.state == PrivateState.LOCKED) R.drawable.ic_lock else R.drawable.ic_lock_open, stringResource(R.string.title_private_state), stateText(space))
                }
                row { shapes ->
                    PlainRow(
                        shapes,
                        R.drawable.ic_apps,
                        stringResource(R.string.title_private_entry),
                        stringResource(if (space.entryHidden) R.string.desc_private_entry_hidden else R.string.desc_private_entry_shown),
                    )
                }
                if (settings != null) {
                    row { shapes -> SettingsLinkRow(shapes, R.drawable.ic_settings, stringResource(R.string.title_private_settings), stringResource(R.string.label_system_settings), onClick = open) }
                }
            }
        }
    }
}

/**
 * The Privacy group's row for the private space (SPEC §15.1): its state, or "Not set up"; without the home role a
 * greyed row saying it needs it (the problem card above offers the role); none when the system doesn't let a launcher
 * reach the space at all.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PrivateSpaceRow(shapes: ListItemShapes, home: Boolean, onOpen: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as LauncherApplication
    val appList by app.apps.apps.collectAsStateWithLifecycle()
    val space = appList.privateSpace
    if (!home) {
        SegmentedListItem(
            onClick = {},
            enabled = false,
            shapes = shapes,
            colors = settingsRowColors(),
            leadingContent = { RowIcon(R.drawable.ic_lock) },
            supportingContent = { Text(stringResource(R.string.desc_private_needs_home)) },
        ) {
            Text(stringResource(R.string.label_private_space))
        }
    } else {
        val supporting = if (space == null) stringResource(R.string.label_private_not_set_up) else stateText(space)
        SettingsNavigationRow(shapes, R.drawable.ic_lock, stringResource(R.string.label_private_space), supporting, onClick = onOpen)
    }
}

/**
 * Whether the row is there at all: with the home role, the system's page for the space must be reachable; without
 * it the row shows, greyed. Looked at again whenever the page comes back.
 */
@Composable
fun rememberPrivateSpaceShown(home: Boolean): Boolean {
    val settings = rememberPrivateSpaceSettings()
    return !home || settings != null
}

/** The system's page for the private space, asked again whenever the page comes back; null when out of reach. */
@Composable
private fun rememberPrivateSpaceSettings(): IntentSender? {
    val app = LocalContext.current.applicationContext as LauncherApplication
    var settings by remember { mutableStateOf<IntentSender?>(null) }
    LifecycleResumeEffect(Unit) {
        settings = app.apps.privateSpaceSettings()
        onPauseOrDispose {}
    }
    return settings
}

/** Locked or Unlocked (while unlocking it already is, to the system). */
@Composable
private fun stateText(space: PrivateSpace): String =
    stringResource(if (space.state == PrivateState.LOCKED) R.string.label_locked else R.string.label_unlocked)

/** A row that only says something (nothing to do, nothing greyed out), as the notification access row. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlainRow(shapes: ListItemShapes, icon: Int, title: String, supporting: String) {
    SegmentedListItem(
        shapes = shapes,
        colors = settingsRowColors(),
        leadingContent = { RowIcon(icon) },
        supportingContent = { Text(supporting) },
    ) {
        Text(title)
    }
}
