package sh.hnet.launcher.ui.home

import sh.hnet.launcher.ui.components.LocalNotificationDots
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import kotlin.math.ceil
import kotlin.math.roundToInt
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.AppKey
import sh.hnet.launcher.apps.Profile
import sh.hnet.launcher.apps.ShortcutEntry
import sh.hnet.launcher.layout.AppItem
import sh.hnet.launcher.layout.FolderItem
import sh.hnet.launcher.ui.components.AppIcon
import sh.hnet.launcher.ui.components.rememberMenuState
import sh.hnet.launcher.ui.drawer.AppMenu
import sh.hnet.launcher.ui.drawer.LocalAppActions

/**
 * An open folder: which one, its icon's bounds (the panel grows from them), whether it stands in the dock, and for a
 * drawer folder its profile. The private space's panel is one too, over the drawer ([privateSpace], LOGIKA §18.4).
 */
class OpenFolder(val id: Long, val icon: Rect, val docked: Boolean, val drawer: Profile? = null) {
    val privateSpace: Boolean get() = drawer == Profile.PRIVATE

    companion object {
        /** The private space's panel: no folder has this id (theirs count up from 1). */
        const val PRIVATE_SPACE_ID = -1L

        fun privateSpace(icon: Rect) = OpenFolder(PRIVATE_SPACE_ID, icon, docked = false, drawer = Profile.PRIVATE)
    }
}

/**
 * Where the open folder's panel and its grid stand on screen, for a drag from it (reordering, SPEC §8.3): the grid's
 * top left (moving with its scroll) and its cell size, fixed while the cells themselves slide.
 */
class FolderGeometry {
    var panel = Rect.Zero
    var grid = Offset.Zero
    var cellWidth = 0f
    var cellHeight = 0f

    /** The place in the grid under [finger] among [count] places. */
    fun slotAt(finger: Offset, count: Int): Int {
        if (cellWidth <= 0f || cellHeight <= 0f) return count
        val column = ((finger.x - grid.x) / cellWidth).toInt().coerceIn(0, COLUMNS - 1)
        val row = ((finger.y - grid.y) / cellHeight).toInt().coerceAtLeast(0)
        return (row * COLUMNS + column).coerceIn(0, count)
    }

    /** The top left of place [index] in the window. */
    fun cellAt(index: Int): Rect {
        val left = grid.x + cellWidth * (index % COLUMNS)
        val top = grid.y + cellHeight * (index / COLUMNS)
        return Rect(left, top, left + cellWidth, top + cellHeight)
    }
}

/** The panel's grid (SPEC §8.3): 4 columns, cells fitting icon, gap and label (shorter than the drawer's rows), 4 rows in view and the rest scrolled. */
internal const val COLUMNS = 4
internal const val ROWS_IN_VIEW = 4
internal val MIN_CELL_HEIGHT = 92.dp
/** The header holds the name or the field that edits it, both in the same height: the grid under it never moves. */
internal val HEADER_HEIGHT = 72.dp

/**
 * The open folder (SPEC §8.3): a panel of the screen's width less 32 dp (at most 360 dp), 28 dp corners, `surfaceContainerHigh` at
 * 80 % over the blurred screen (opaque, over the 32 % scrim, without blur). It grows from the
 * folder's icon with [progress] (0 closed, 1 open) and shrinks toward it with [back] (Predictive Back). The name on
 * top: a tap edits it. A tap outside closes it.
 */
@Composable
fun FolderPanel(
    folder: FolderItem,
    open: OpenFolder,
    progress: () -> Float,
    back: Float,
    blur: Boolean,
    iconSize: Dp,
    bottomLimit: Float,
    geometry: FolderGeometry,
    apps: (AppKey) -> AppEntry?,
    onOpen: (AppEntry, Rect) -> Unit,
    onRename: (String) -> Unit,
    onClose: () -> Unit,
) {
    val density = LocalDensity.current
    val drag = LocalDragController.current.state
    var editing by remember(folder.id) { mutableStateOf(false) }
    var name by remember(folder.id) { mutableStateOf(folder.name) }
    val save by rememberUpdatedState {
        if (editing) {
            editing = false
            onRename(name)
        }
    }
    // However the panel goes (Back, Home, an app opened from it), a typed name is kept (SPEC §8.4)
    DisposableEffect(folder.id) { onDispose { save() } }
    // A cell fits the icon, its gap and one line at any icon size and font scale
    val lineHeight = with(density) { iconLabelStyle().lineHeight.toDp() }
    val cellHeight = maxOf(MIN_CELL_HEIGHT, iconSize + LABEL_GAP + lineHeight + 16.dp)
    val rows = ceil(folder.items.size / COLUMNS.toFloat()).toInt().coerceAtLeast(1)
    val height = HEADER_HEIGHT + 8.dp + cellHeight * minOf(rows, ROWS_IN_VIEW) + 16.dp
    PanelFrame(
        icon = open.icon,
        docked = open.docked,
        // Over the drawer's sheet (which is surfaceContainerHigh) one level above it, or the panel would melt into it
        overSheet = open.drawer != null,
        progress = progress,
        back = back,
        blur = blur,
        bottomLimit = bottomLimit,
        // A tap outside the panel saves the name and closes; taps inside stay inside
        onOutsideTap = {
            save()
            onClose()
        },
        onInsideTap = { save() },
        onPlaced = { geometry.panel = it },
    ) { width ->
        Column(Modifier.fillMaxWidth().height(height)) {
            FolderName(folder.name, editing, name, onEdit = { editing = true }, onName = { name = it }, onDone = { save() })
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(cellHeight * minOf(rows, ROWS_IN_VIEW))
                    .verticalScroll(rememberScrollState()),
            ) {
                val cellWidth = width / COLUMNS
                // While an item of this folder is dragged over the panel, the others make room for it (SPEC §8.3)
                val dragged = drag.drag?.item?.id?.takeIf { drag.drag?.source == DragSource.FOLDER }
                val slot = (drag.target as? DropTarget.FolderSlot)?.index?.takeIf { drag.active }
                val shown = folder.items.filter { it.id != dragged }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(cellHeight * ceil((folder.items.size) / COLUMNS.toFloat()).toInt().coerceAtLeast(1))
                        .onGloballyPositioned {
                            geometry.grid = it.boundsInWindow().topLeft
                            geometry.cellWidth = it.size.width / COLUMNS.toFloat()
                            geometry.cellHeight = with(density) { cellHeight.toPx() }
                        },
                ) {
                    folder.items.forEach { item ->
                        key(item.id) {
                            val hidden = item.id == dragged || item.id == drag.settle?.hidden
                            val index = shown.indexOf(item).let { if (it < 0) folder.items.indexOf(item) else it }
                            val position = if (slot != null && index >= slot && item.id != dragged) index + 1 else index
                            val x = slideTo(cellWidth * (position % COLUMNS), item.id)
                            val y = slideTo(cellHeight * (position / COLUMNS), item.id)
                            val entry = (item as? AppItem)?.let { apps(it.app) }
                            if (entry != null) {
                                Box(
                                    Modifier
                                        .offset { IntOffset(x.roundToPx(), y.roundToPx()) }
                                        .size(cellWidth, cellHeight)
                                        .graphicsLayer { alpha = if (hidden) 0f else 1f },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    FolderCell(item, entry, iconSize, cellWidth, open.drawer, onOpen)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Where a panel stands once measured: its middle, which it grows from its icon toward. */
private class PanelPlace {
    var center = Offset.Zero
}

/**
 * A panel over the screen, shared by folders and the private space (SPEC §8.3, §14.4): the screen's width less 32 dp
 * (at most 360 dp), as tall as its [content], 28 dp corners, `surfaceContainerHigh` (`surfaceContainerHighest`
 * [overSheet]) at 80 % over the blurred screen (opaque, over the 32 % scrim, without blur). It stands over its [icon]
 * (above the dock when [docked]), clear of the status bar and of [bottomLimit], grows from the icon with [progress]
 * (0 closed, 1 open) and shrinks toward it with [back] (Predictive Back).
 */
@Composable
internal fun PanelFrame(
    icon: Rect,
    docked: Boolean,
    overSheet: Boolean,
    progress: () -> Float,
    back: Float,
    blur: Boolean,
    bottomLimit: Float,
    onOutsideTap: () -> Unit,
    onInsideTap: () -> Unit,
    onPlaced: (Rect) -> Unit = {},
    content: @Composable (width: Dp) -> Unit,
) {
    val density = LocalDensity.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val scrim = MaterialTheme.colorScheme.scrim
    val place = remember { PanelPlace() }
    // The taps' handlers are kept for the gesture's whole life: the latest ones answer
    val outside by rememberUpdatedState(onOutsideTap)
    val inside by rememberUpdatedState(onInsideTap)
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .imePadding()
            // Without blur the screen behind dims (the 32 % scrim)
            // Drawn, not composed: the progress changes every frame
            .drawBehind { if (!blur) drawRect(scrim.copy(alpha = SCRIM * progress().coerceIn(0f, 1f))) }
            .pointerInput(Unit) { detectTapGestures { outside() } },
    ) {
        val width = min(maxWidth - 32.dp, 360.dp)
        val widthPx = with(density) { width.toPx() }
        val maxPx = with(density) { maxHeight.toPx() }
        val topPx = with(density) { (top + 16.dp).toPx() }
        val left = (with(density) { maxWidth.toPx() } - widthPx) / 2
        // 16 dp clear of the dock, the keyboard (the space above it while a name is edited) and the screen's bottom
        val clearPx = with(density) { 16.dp.toPx() }
        // surfaceContainerHigh as the folder's icon it grows from (the owner, 9 Dec 2026), translucent over the blur
        val base = if (overSheet) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerHigh
        val fill = base.let { if (blur) it.copy(alpha = PANEL_OPACITY) else it }
        Box(
            Modifier
                // Measured first, then placed by its height: over its icon, from the dock above the dock (SPEC §5.1)
                .layout { measurable, constraints ->
                    val panelWidth = widthPx.roundToInt()
                    val placeable = measurable.measure(Constraints(minWidth = panelWidth, maxWidth = panelWidth, maxHeight = constraints.maxHeight))
                    val heightPx = placeable.height.toFloat()
                    val wanted = if (docked) icon.top - clearPx - heightPx else icon.center.y - heightPx / 2
                    val panelTop = wanted.coerceIn(topPx, (minOf(bottomLimit, maxPx - clearPx) - heightPx).coerceAtLeast(topPx))
                    place.center = Offset(left + widthPx / 2, panelTop + heightPx / 2)
                    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(left.roundToInt(), panelTop.roundToInt()) }
                }
                .onGloballyPositioned { onPlaced(it.boundsInWindow()) }
                .graphicsLayer {
                    // Grows from its icon (SPEC §8.3, §17), shrinks toward it with Back
                    val now = progress()
                    val p = now.coerceIn(0f, 1f)
                    val from = icon.width / widthPx
                    val s = (from + (1f - from) * now) * (1f - 0.1f * back)
                    scaleX = s
                    scaleY = s
                    val shift = (icon.center - place.center) * (1f - now)
                    translationX = shift.x
                    translationY = shift.y
                    alpha = p
                    shape = RoundedCornerShape(28.dp)
                    clip = true
                }
                .background(fill)
                .pointerInput(Unit) { detectTapGestures { inside() } },
        ) {
            content(width)
        }
    }
}

/** The 32 % scrim behind a dialog-like surface without blur (the design system's `opacity-scrim`). */
private const val SCRIM = 0.32f

/** The design system's translucency for the launcher's sheets (`opacity-drawer`). */
private const val PANEL_OPACITY = 0.8f

/**
 * The folder's name (SPEC §8.4): `titleLarge`, or the hint "Name folder" with a pen when it has none; a tap turns it
 * into an outlined field, Done or a tap elsewhere saves (empty allowed).
 */
@Composable
private fun FolderName(saved: String, editing: Boolean, name: String, onEdit: () -> Unit, onName: (String) -> Unit, onDone: () -> Unit) {
    if (editing) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        // The cursor after the name (the owner, 9 Dec 2026), and Clear once there is something to clear
        var value by remember { mutableStateOf(TextFieldValue(name, TextRange(name.length))) }
        Box(Modifier.fillMaxWidth().height(HEADER_HEIGHT).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            OutlinedTextField(
                value = value,
                onValueChange = {
                    value = it
                    onName(it.text)
                },
                label = { Text(stringResource(R.string.label_folder_name)) },
                trailingIcon = if (value.text.isNotEmpty()) {
                    {
                        IconButton(onClick = {
                            value = TextFieldValue("")
                            onName("")
                        }) {
                            Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.content_description_clear))
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onDone() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }
    } else {
        Row(
            Modifier
                .fillMaxWidth()
                .height(HEADER_HEIGHT)
                .clickable(onClick = onEdit)
                .padding(start = 24.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (saved.isNotEmpty()) {
                Text(saved, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Text(stringResource(R.string.hint_folder_name), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(painterResource(R.drawable.ic_edit), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/**
 * An app in the open folder: icon and label in the theme's colors, as in the drawer. A tap opens it; a long press,
 * its menu (Remove takes it off the home screen); a long press and a move drags it, to reorder or out of the folder.
 */
@Composable
private fun FolderCell(item: AppItem, entry: AppEntry, iconSize: Dp, cellWidth: Dp, drawer: Profile?, onOpen: (AppEntry, Rect) -> Unit) {
    val actions = LocalAppActions.current
    val dragging = LocalDragController.current
    val iconPx = with(LocalDensity.current) { iconSize.toPx() }
    val held = rememberPressScale()
    var bounds by remember { mutableStateOf(Rect.Zero) }
    var menu by rememberMenuState()
    var shortcuts by remember { mutableStateOf(emptyList<ShortcutEntry>()) }
    if (menu) {
        LaunchedEffect(entry.key, entry.stamp) { shortcuts = actions.menuShortcuts(entry) }
    }
    Column(
        Modifier.iconGestures(
            key = item.id,
            onTap = { onOpen(entry, bounds) },
            onLongPress = { menu = true },
            onDragStart = { press, finger ->
                menu = false
                val scale = if (bounds.width > 0f) iconPx / bounds.width else 1f
                val normal = bounds.width / held.value.coerceAtLeast(0.01f)
                val origin = bounds.center - Offset(normal / 2, normal / 2)
                held.snap()
                dragging.start(Drag(item, entry, DragSource.FOLDER, (press - bounds.topLeft) * scale, 1f / scale, origin, drawerFolder = drawer), finger)
            },
            onDrag = dragging::move,
            onDragEnd = dragging::drop,
            onDragCancel = dragging::cancel,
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
        AppMenu(
            expanded = menu,
            entry = entry,
            shortcuts = shortcuts,
            bounds = bounds,
            onDismiss = { menu = false },
            // In a drawer folder the menu is the drawer's (Add to home screen), on the home screen it has Remove
            onRemove = if (drawer == null) ({ actions.removeFromHome(item.id, entry.label) }) else null,
        )
    }
}
