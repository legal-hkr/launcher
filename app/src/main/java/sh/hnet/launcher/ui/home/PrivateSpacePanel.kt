package sh.hnet.launcher.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import kotlin.math.ceil
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.Install
import sh.hnet.launcher.ui.components.InstallingIcon
import sh.hnet.launcher.apps.ShortcutEntry
import sh.hnet.launcher.ui.components.AppIcon
import sh.hnet.launcher.ui.components.LocalNotificationDots
import sh.hnet.launcher.ui.components.TooltipIconButton
import sh.hnet.launcher.ui.components.iconShapePolygon
import sh.hnet.launcher.ui.components.rememberMenuState
import sh.hnet.launcher.ui.drawer.AppMenu
import sh.hnet.launcher.ui.drawer.LocalAppActions
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.toShape

/**
 * The unlocked private space's panel (SPEC §14.4, LOGIKA §18.4), the folder panel's frame one level above the drawer:
 * "Private space" as its header with the space's settings at its end (when the system lets the launcher open them),
 * its apps A–Ż, then Install (the space's app store, when there is one) with a word on what installing there means,
 * and Lock at the bottom. Its apps open with a tap and show their menu on a long press; nothing is dragged out.
 */
@Composable
fun PrivateSpacePanel(
    open: OpenFolder,
    progress: () -> Float,
    back: Float,
    blur: Boolean,
    iconSize: Dp,
    bottomLimit: Float,
    apps: List<AppEntry>,
    /** Apps being installed in the space for the first time (LOGIKA §18.7): the installer's name and picture, a ring. */
    installing: List<Install>,
    onOpen: (AppEntry, Rect) -> Unit,
    onSettings: (() -> Unit)?,
    onInstall: (() -> Unit)?,
    onLock: () -> Unit,
    onClose: () -> Unit,
) {
    val density = LocalDensity.current
    // A cell fits the icon, its gap and one line at any icon size and font scale, as a folder's
    val lineHeight = with(density) { iconLabelStyle().lineHeight.toDp() }
    val cellHeight = maxOf(MIN_CELL_HEIGHT, iconSize + LABEL_GAP + lineHeight + 16.dp)
    val count = apps.size + installing.size + if (onInstall != null) 1 else 0
    val rows = ceil(count / COLUMNS.toFloat()).toInt().coerceAtLeast(1)
    PanelFrame(
        icon = open.icon,
        docked = false,
        overSheet = true,
        progress = progress,
        back = back,
        blur = blur,
        bottomLimit = bottomLimit,
        onOutsideTap = onClose,
        onInsideTap = {},
    ) { width ->
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Row(
                Modifier.fillMaxWidth().height(HEADER_HEIGHT).padding(start = 24.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.label_private_space),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                if (onSettings != null) {
                    // In the panel's colors: no surface under it sets the content color (owner, 17 Dec 2026: it came out black)
                    TooltipIconButton(
                        R.drawable.ic_settings,
                        stringResource(R.string.title_private_settings),
                        onSettings,
                        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            val cellWidth = width / COLUMNS
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(cellHeight * minOf(rows, ROWS_IN_VIEW))
                    .verticalScroll(rememberScrollState()),
            ) {
                // The apps, those being installed, then Install's place (null)
                val cells: List<Any?> = apps + installing + if (onInstall != null) listOf(null) else emptyList()
                cells.chunked(COLUMNS).forEach { row ->
                    Row {
                        row.forEach { cell ->
                            Box(Modifier.size(cellWidth, cellHeight), contentAlignment = Alignment.Center) {
                                when (cell) {
                                    is AppEntry -> key(cell.key) { PrivateCell(cell, iconSize, cellWidth, onOpen) }
                                    is Install -> key(cell.packageName) { InstallingCell(cell, iconSize, cellWidth) }
                                    else -> if (onInstall != null) InstallCell(iconSize, cellWidth, onInstall)
                                }
                            }
                        }
                    }
                }
            }
            if (onInstall != null) {
                Text(
                    stringResource(R.string.desc_private_install),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(
                onClick = onLock,
                contentPadding = ButtonDefaults.contentPaddingFor(LOCK_HEIGHT),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(LOCK_HEIGHT),
            ) {
                Icon(painterResource(R.drawable.ic_lock), contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(LOCK_HEIGHT)))
                Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(LOCK_HEIGHT)))
                Text(stringResource(R.string.button_lock), style = ButtonDefaults.textStyleFor(LOCK_HEIGHT))
            }
        }
    }
}

/** The Lock button's height (SPEC §14.4: 56 dp, M3's medium button). */
private val LOCK_HEIGHT = 56.dp

/**
 * An app of the space: icon (with the space's badge) and label, as in a folder. A tap opens it, a long press shows its
 * menu (App info, its shortcuts, Uninstall – LOGIKA §18.6); moving the finger after it lifts nothing.
 */
@Composable
private fun PrivateCell(entry: AppEntry, iconSize: Dp, cellWidth: Dp, onOpen: (AppEntry, Rect) -> Unit) {
    val actions = LocalAppActions.current
    val held = rememberPressScale()
    var bounds by remember { mutableStateOf(Rect.Zero) }
    var menu by rememberMenuState()
    var shortcuts by remember { mutableStateOf(emptyList<ShortcutEntry>()) }
    if (menu) {
        LaunchedEffect(entry.key, entry.stamp) { shortcuts = actions.menuShortcuts(entry) }
    }
    Column(
        Modifier.iconGestures(
            key = entry.key,
            onTap = { onOpen(entry, bounds) },
            onLongPress = { menu = true },
            onDragStart = { _, _ -> },
            onDrag = {},
            onDragEnd = {},
            onDragCancel = {},
            onPress = { held.pressed = it },
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIcon(
            entry,
            iconSize,
            Modifier
                .graphicsLayer {
                    scaleX = held.value
                    scaleY = held.value
                }
                .onGloballyPositioned { bounds = it.boundsInWindow() },
            dot = LocalNotificationDots.current.has(entry),
            marks = true,
        )
        Spacer(Modifier.height(LABEL_GAP))
        Text(
            entry.label,
            style = iconLabelStyle(),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(cellWidth - 8.dp),
        )
        AppMenu(expanded = menu, entry = entry, shortcuts = shortcuts, bounds = bounds, onDismiss = { menu = false })
    }
}

/**
 * Install (SPEC §14.4): `add` in the icons' shape, opening the space's app store. On `secondaryContainer`, not the
 * SPEC's `surfaceContainerHighest`: over the drawer the panel itself is `surfaceContainerHighest`, so the tile
 * would melt into it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InstallCell(iconSize: Dp, cellWidth: Dp, onInstall: () -> Unit) {
    Column(
        Modifier.clip(MaterialTheme.shapes.large).clickable(role = Role.Button, onClick = onInstall).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(iconSize).clip(iconShapePolygon.toShape()).background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(iconSize * 0.46f))
        }
        Spacer(Modifier.height(LABEL_GAP))
        Text(
            stringResource(R.string.label_install),
            style = iconLabelStyle(),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(cellWidth - 8.dp),
        )
    }
}

/** An app being installed in the space: the installer's picture with the ring, its name; a tap does nothing yet. */
@Composable
private fun InstallingCell(install: Install, iconSize: Dp, cellWidth: Dp) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        InstallingIcon(install, iconSize)
        Spacer(Modifier.height(LABEL_GAP))
        Text(
            install.label,
            style = iconLabelStyle(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(cellWidth - 8.dp),
        )
    }
}
