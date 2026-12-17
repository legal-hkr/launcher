@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package sh.hnet.launcher.ui.drawer

import sh.hnet.launcher.GridChoice
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import sh.hnet.launcher.ui.components.AppIcon
import sh.hnet.launcher.notifications.NotificationInfo
import sh.hnet.launcher.LauncherApplication
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBox
import android.text.format.DateUtils
import androidx.compose.runtime.key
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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import sh.hnet.launcher.ui.home.LocalDragController
import sh.hnet.launcher.ui.home.DragSource
import sh.hnet.launcher.ui.home.Drag
import sh.hnet.launcher.ui.home.holdToDrag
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
import sh.hnet.launcher.apps.Profile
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
    /** Whether the app has widgets, and its menu's Widgets: the picker with only its widgets (SPEC §10.1). */
    val hasWidgets: suspend (AppEntry) -> Boolean,
    val openWidgets: (AppEntry) -> Unit,
    /** Hide (SPEC §13.2): the whole app off the home screen, the drawer and search, with Undo. */
    val hide: (AppEntry) -> Unit,
)

val LocalAppActions = staticCompositionLocalOf<AppActions> { error("No AppActions provided") }

/** The menu's width (SPEC §10.1); a long label ends with an ellipsis. */
private val MENU_WIDTH = 268.dp

/**
 * An app's menu in the drawer and in search results (SPEC §10.1–10.2), the family's `DropdownMenuPopup` with groups:
 * the app's shortcuts (when it has any), its newest notification (with notification access, SPEC §12), App info,
 * and Uninstall in a group of its own in `error` (only for an app that can be uninstalled). Widgets (when it has any), App info, Hide, and Add to home screen in the drawer or Remove
 * on the home screen.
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
    /** Opened in the drawer's sheet (its shortcuts dragged out keep the sheet for the gesture). */
    inSheet: Boolean = false,
) {
    val actions = LocalAppActions.current
    val dragging = LocalDragController.current
    val density = LocalDensity.current
    // A shortcut held: the menu hides (staying for the gesture, which lives in its window) and the shortcut is dragged
    // onto the home screen as a pinned one (SPEC §10.1)
    var lifted by remember { mutableStateOf(false) }
    var widgets by remember(entry.key) { mutableStateOf(false) }
    // Opened again: seen again
    LaunchedEffect(expanded) { if (expanded) lifted = false }
    // Fading out under the lifted shortcut, not vanishing
    val presence by animateFloatAsState(if (lifted) 0f else 1f, MaterialTheme.motionScheme.fastEffectsSpec(), label = "menu")
    // A private space app (LOGIKA §18.6): nothing of it goes to the home screen – no widgets, no Add to home screen, its
    // shortcuts only opened, never dragged out; and no Hide (the space itself hides it)
    val inPrivateSpace = entry.key.profile == Profile.PRIVATE
    if (expanded && !inPrivateSpace) LaunchedEffect(entry.key) { widgets = actions.hasWidgets(entry) }
    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = { if (!lifted) onDismiss() },
        // Unseen while held and while it goes after the drag (no flash of the whole menu)
        modifier = Modifier.graphicsLayer { alpha = if (!expanded) 0f else presence },
    ) {
        // Read only while the menu shows (every icon has one, closed): the app's newest notification, with access
        val app = LocalContext.current.applicationContext as LauncherApplication
        val notified by app.notifications.byApp.collectAsStateWithLifecycle()
        val notification = notified[entry.key.packageName to entry.user]?.firstOrNull()
        val groups = buildList {
            if (shortcuts.isNotEmpty()) add(0)
            if (notification != null) add(3)
            add(1)
            if (entry.canUninstall) add(2)
        }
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
                            modifier = if (inPrivateSpace) Modifier else Modifier.holdToDrag(
                                key = shortcut.key,
                                onLift = { lifted = true },
                                onStart = { _, _, _ ->
                                    // Held by its middle, growing from the menu's 24 dp icon to the home screen's
                                    val iconPx = dragging.iconPx.takeIf { it > 0f } ?: with(density) { GridChoice.MEDIUM.iconDp.dp.toPx() }
                                    Drag(
                                        item = null,
                                        entry = entry,
                                        source = DragSource.MENU,
                                        grab = Offset(iconPx / 2, iconPx / 2),
                                        startScale = with(density) { 24.dp.toPx() } / iconPx,
                                        shortcut = shortcut,
                                        inSheet = inSheet,
                                        label = shortcut.shortLabel.ifEmpty { shortcut.longLabel },
                                    )
                                },
                                onEnd = { if (lifted) onDismiss() },
                            ),
                        )
                    }
                    1 -> if (inPrivateSpace) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.menu_app_info), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_info), contentDescription = null, modifier = Modifier.size(24.dp)) },
                            shape = MenuDefaults.itemShape(0, 1).shape,
                            onClick = {
                                onDismiss()
                                actions.appInfo(entry, bounds)
                            },
                        )
                    } else {
                        // Widgets (when it has any), App info, Hide, then Remove or Add to home screen
                        val count = if (widgets) 4 else 3
                        val first = if (widgets) 1 else 0
                        if (widgets) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_widgets_app), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { Icon(painterResource(R.drawable.ic_widgets), contentDescription = null, modifier = Modifier.size(24.dp)) },
                                shape = MenuDefaults.itemShape(0, count).shape,
                                onClick = {
                                    onDismiss()
                                    actions.openWidgets(entry)
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.menu_app_info), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_info), contentDescription = null, modifier = Modifier.size(24.dp)) },
                            shape = MenuDefaults.itemShape(first, count).shape,
                            onClick = {
                                onDismiss()
                                actions.appInfo(entry, bounds)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.menu_hide), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_visibility_off), contentDescription = null, modifier = Modifier.size(24.dp)) },
                            shape = MenuDefaults.itemShape(first + 1, count).shape,
                            onClick = {
                                onDismiss()
                                actions.hide(entry)
                            },
                        )
                        if (onRemove != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_remove), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { Icon(painterResource(R.drawable.ic_close), contentDescription = null, modifier = Modifier.size(24.dp)) },
                                shape = MenuDefaults.itemShape(first + 2, count).shape,
                                onClick = {
                                    onDismiss()
                                    onRemove()
                                },
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_add_to_home), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { Icon(painterResource(R.drawable.ic_add_to_home_screen), contentDescription = null, modifier = Modifier.size(24.dp)) },
                                shape = MenuDefaults.itemShape(first + 2, count).shape,
                                onClick = {
                                    onDismiss()
                                    actions.addToHome(entry)
                                },
                            )
                        }
                    }
                    3 -> if (notification != null) {
                        // An older one, after this is dismissed, takes its place afresh; so does this one posted again
                        key(notification.key, notification.postTime) {
                            MenuNotification(entry, notification, onDismissMenu = onDismiss)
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

/**
 * The app's newest notification in its menu (SPEC §10.1): the app's icon, the title with the time, the text in one
 * line; a tap opens it as the shade would, a swipe sideways dismisses it (when it can be).
 */
@Composable
private fun MenuNotification(entry: AppEntry, notification: NotificationInfo, onDismissMenu: () -> Unit) {
    val app = LocalContext.current.applicationContext as LauncherApplication
    val state = rememberSwipeToDismissBoxState()
    val scope = rememberCoroutineScope()
    val justNow = stringResource(R.string.label_now)
    val time = remember(notification.postTime) {
        val now = System.currentTimeMillis()
        // Under a minute "now", not "0 min ago"
        if (now - notification.postTime < DateUtils.MINUTE_IN_MILLIS) {
            justNow
        } else {
            DateUtils.getRelativeTimeSpanString(notification.postTime, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
        }
    }
    SwipeToDismissBox(
        state = state,
        backgroundContent = {},
        gesturesEnabled = notification.clearable,
        // Not dismissed (access gone meanwhile): back in place, not an empty row
        onDismiss = { if (!app.notifications.dismiss(notification)) scope.launch { state.reset() } },
    ) {
        DropdownMenuItem(
            text = {
                Column(Modifier.padding(vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            // Without a title, the app's name
                            notification.title?.toString()?.takeIf { it.isNotBlank() } ?: entry.label,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(time, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    notification.text?.let { text ->
                        Text(text.toString(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            },
            leadingIcon = { AppIcon(entry, 24.dp) },
            shape = MenuDefaults.itemShape(0, 1).shape,
            onClick = {
                onDismissMenu()
                app.notifications.open(notification)
            },
        )
    }
}

