package sh.hnet.launcher.ui.home

import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import sh.hnet.launcher.LauncherApplication
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.AppKey
import sh.hnet.launcher.layout.ShortcutItem
import sh.hnet.launcher.ui.components.AppIcon
import sh.hnet.launcher.ui.components.ShortcutIcon
import sh.hnet.launcher.ui.components.rememberMenuState
import sh.hnet.launcher.ui.drawer.LocalAppActions

/**
 * A pinned shortcut on the home screen (SPEC §4.1): its own icon with its app's icon as a badge (40 %, bottom end),
 * its label in the wallpaper's colors. A tap opens it (a disabled one is drawn faded and says why); a long press, its
 * menu (App info, Remove); a long press and a move drags it as any item. No folder takes it (a folder's previews are
 * apps), and it takes nothing.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeShortcut(item: ShortcutItem, source: DragSource, page: Int?, iconSize: Dp, labelWidth: Dp?, editing: Boolean, apps: (AppKey) -> AppEntry?) {
    val app = LocalContext.current.applicationContext as LauncherApplication
    val actions = LocalAppActions.current
    val dragging = LocalDragController.current
    val text = LocalWallpaperText.current
    val density = LocalDensity.current.density
    val iconPx = with(LocalDensity.current) { iconSize.toPx() }
    val pinned by app.home.pinned.collectAsStateWithLifecycle()
    val list by app.apps.apps.collectAsStateWithLifecycle()
    val entry = pinned[item.shortcut]
    val owner = entry?.app?.let(apps) ?: list.of(item.shortcut.profile).firstOrNull { it.key.packageName == item.shortcut.packageName }
    val enabled = entry?.info?.isEnabled != false
    val held = rememberPressScale()
    var bounds by remember { mutableStateOf(Rect.Zero) }
    var menu by rememberMenuState()
    Column(
        Modifier
            .iconGestures(
                key = item.id,
                // A disabled one (its app turned it off) fails to open, with the family's error
                onTap = { if (!editing && entry != null) actions.openShortcut(entry, bounds) },
                onLongPress = { menu = true },
                onDragStart = { press, finger ->
                    menu = false
                    val scale = if (bounds.width > 0f) iconPx / bounds.width else 1f
                    val normal = bounds.width / held.value.coerceAtLeast(0.01f)
                    val origin = bounds.center - Offset(normal / 2, normal / 2)
                    held.snap()
                    dragging.start(
                        Drag(item, owner, source, (press - bounds.topLeft) * scale, startScale = 1f / scale, origin = origin, originPage = page, label = item.label, shortcut = entry),
                        finger,
                    )
                },
                onDrag = dragging::move,
                onDragEnd = dragging::drop,
                onDragCancel = dragging::cancel,
                onPress = { held.pressed = it },
            )
            // One node with the label (M3's basics): opened and its menu reached by accessibility actions too
            .clearAndSetSemantics {
                contentDescription = item.label
                onClick {
                    if (!editing && entry != null) actions.openShortcut(entry, bounds)
                    true
                }
                onLongClick {
                    menu = true
                    true
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val iconModifier = Modifier
            .graphicsLayer {
                scaleX = held.value
                scaleY = held.value
                alpha = if (enabled) 1f else DISABLED_ALPHA
            }
            .onGloballyPositioned { bounds = it.boundsInWindow() }
        Box(contentAlignment = Alignment.Center) {
            when {
                entry != null -> ShortcutIcon(entry, owner, iconSize, Color.Transparent, iconModifier, badge = iconSize * SHORTCUT_BADGE)
                // Not known yet (the system asked after the start), or no home role: its app's icon meanwhile
                owner != null -> AppIcon(owner, iconSize, iconModifier)
                else -> Spacer(iconModifier.size(iconSize))
            }
        }
        if (labelWidth != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                item.label,
                style = text.style(MaterialTheme.typography.bodySmall, density),
                maxLines = LocalLabelLines.current,
                minLines = LocalLabelLines.current,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(labelWidth),
            )
        }
        if (menu) {
            DropdownMenuPopup(expanded = true, onDismissRequest = { menu = false }) {
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                    val items: List<Triple<Int, Int, () -> Unit>> = buildList {
                        if (owner != null) add(Triple(R.string.menu_app_info, R.drawable.ic_info) { actions.appInfo(owner, bounds) })
                        add(Triple(R.string.menu_remove, R.drawable.ic_close) { actions.removeFromHome(item.id, item.label) })
                    }
                    items.forEachIndexed { index, (label, icon, action) ->
                        DropdownMenuItem(
                            text = { Text(stringResource(label)) },
                            leadingIcon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(24.dp)) },
                            shape = MenuDefaults.itemShape(index, items.size).shape,
                            onClick = {
                                menu = false
                                action()
                            },
                        )
                    }
                }
            }
        }
    }
}

/** A shortcut its app turned off, as the system's launchers draw it. */
private const val DISABLED_ALPHA = 0.6f
