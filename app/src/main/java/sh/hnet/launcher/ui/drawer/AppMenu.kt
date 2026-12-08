@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package sh.hnet.launcher.ui.drawer

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.ShortcutEntry
import sh.hnet.launcher.ui.components.ShortcutIcon

/**
 * What an icon can do, given by the home screen to every cell under it: open the app or one of its shortcuts, show
 * its app info, uninstall it, and load the shortcuts for its menu.
 */
@Stable
class AppActions(
    val openShortcut: (ShortcutEntry, Rect) -> Unit,
    val appInfo: (AppEntry, Rect) -> Unit,
    val uninstall: (AppEntry) -> Unit,
    val menuShortcuts: suspend (AppEntry) -> List<ShortcutEntry>,
    /** Add to home screen (SPEC §10.2): the first free cell, with a snackbar naming the page. */
    val addToHome: (AppEntry) -> Unit,
    /** Remove (SPEC §7.2): off the home screen at once, with Undo; [label] names it in the snackbar. */
    val removeFromHome: (id: Long, label: String) -> Unit,
)

val LocalAppActions = staticCompositionLocalOf<AppActions> { error("No AppActions provided") }

/** The menu's width (SPEC §10.1); a long label ends with an ellipsis. */
private val MENU_WIDTH = 268.dp

/**
 * An app's menu in the drawer and in search results (SPEC §10.1–10.2), the family's `DropdownMenuPopup` with groups:
 * the app's shortcuts (when it has any), App info, and Uninstall in a group of its own in `error` (only for an app
 * that can be uninstalled). Add to home screen in the drawer, Remove on the home screen. Hide comes with stage 4,
 * Widgets with stage 3.
 */
@Composable
fun AppMenu(
    expanded: Boolean,
    entry: AppEntry,
    shortcuts: List<ShortcutEntry>,
    bounds: Rect,
    onDismiss: () -> Unit,
    /** On the home screen and in the dock: Remove; elsewhere (the drawer, search) Add to home screen instead. */
    onRemove: (() -> Unit)? = null,
) {
    val actions = LocalAppActions.current
    val groups = buildList {
        if (shortcuts.isNotEmpty()) add(0)
        add(1)
        if (entry.canUninstall) add(2)
    }
    DropdownMenuPopup(expanded = expanded, onDismissRequest = onDismiss) {
        groups.forEachIndexed { groupIndex, group ->
            if (groupIndex > 0) Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(groupIndex, groups.size), modifier = Modifier.width(MENU_WIDTH)) {
                when (group) {
                    0 -> shortcuts.forEachIndexed { index, shortcut ->
                        DropdownMenuItem(
                            text = { Text(shortcut.shortLabel.ifEmpty { shortcut.longLabel }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { ShortcutIcon(shortcut, entry, 24.dp, MaterialTheme.colorScheme.surfaceContainer, showBadge = false) },
                            shape = MenuDefaults.itemShape(index, shortcuts.size).shape,
                            onClick = {
                                onDismiss()
                                actions.openShortcut(shortcut, bounds)
                            },
                        )
                    }
                    1 -> {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.menu_app_info), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_info), contentDescription = null, modifier = Modifier.size(24.dp)) },
                            shape = MenuDefaults.itemShape(0, 2).shape,
                            onClick = {
                                onDismiss()
                                actions.appInfo(entry, bounds)
                            },
                        )
                        if (onRemove != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_remove), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { Icon(painterResource(R.drawable.ic_close), contentDescription = null, modifier = Modifier.size(24.dp)) },
                                shape = MenuDefaults.itemShape(1, 2).shape,
                                onClick = {
                                    onDismiss()
                                    onRemove()
                                },
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_add_to_home), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { Icon(painterResource(R.drawable.ic_add_to_home_screen), contentDescription = null, modifier = Modifier.size(24.dp)) },
                                shape = MenuDefaults.itemShape(1, 2).shape,
                                onClick = {
                                    onDismiss()
                                    actions.addToHome(entry)
                                },
                            )
                        }
                    }
                    else -> {
                        val error = MaterialTheme.colorScheme.error
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.menu_uninstall), color = error, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null, tint = error, modifier = Modifier.size(24.dp)) },
                            shape = MenuDefaults.itemShape(0, 1).shape,
                            onClick = {
                                onDismiss()
                                actions.uninstall(entry)
                            },
                        )
                    }
                }
            }
        }
    }
}
