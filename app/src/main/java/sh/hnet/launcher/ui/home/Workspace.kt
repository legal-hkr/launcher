@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package sh.hnet.launcher.ui.home

import androidx.compose.ui.unit.sp
import sh.hnet.launcher.GridChoice
import sh.hnet.launcher.ui.components.LocalNotificationDots
import sh.hnet.launcher.ui.components.folderColor
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.AppKey
import sh.hnet.launcher.apps.ShortcutEntry
import sh.hnet.launcher.layout.AppItem
import sh.hnet.launcher.layout.FolderItem
import sh.hnet.launcher.layout.Layout
import sh.hnet.launcher.ui.components.folderSlot
import sh.hnet.launcher.ui.components.FOLDER_PREVIEW
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.platform.LocalContext
import sh.hnet.launcher.LauncherApplication
import sh.hnet.launcher.layout.HomeModel
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import sh.hnet.launcher.layout.ShortcutItem
import sh.hnet.launcher.widgets.Span
import sh.hnet.launcher.layout.WidgetItem
import sh.hnet.launcher.layout.Grid
import sh.hnet.launcher.layout.Item
import sh.hnet.launcher.layout.Landing
import sh.hnet.launcher.layout.Page
import sh.hnet.launcher.ui.components.AppIcon
import sh.hnet.launcher.ui.components.FolderIcon
import sh.hnet.launcher.ui.components.iconShapePolygon
import androidx.compose.material3.toShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.animation.core.animateFloatAsState
import sh.hnet.launcher.ui.components.rememberMenuState
import sh.hnet.launcher.ui.drawer.AppMenu
import sh.hnet.launcher.ui.drawer.LocalAppActions

/**
 * Text and marks on the bare wallpaper (SPEC §4.4, the owner's exception to theme roles): white with a shadow, or
 * black at 87 % without one when the wallpaper says dark text reads better on it.
 */
@Immutable
data class WallpaperText(val dark: Boolean) {
    val color: Color get() = if (dark) Color.Black.copy(alpha = 0.87f) else Color.White

    fun style(base: TextStyle, density: Float): TextStyle =
        if (dark) base.copy(color = color) else base.copy(color = color, shadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, density), blurRadius = 2f * density))
}

val LocalWallpaperText = staticCompositionLocalOf { WallpaperText(dark = false) }

/**
 * Drags on the home screen and in the drawer (LOGIKA §11): the state, and what an icon calls as its drag goes. The
 * home screen decides the target from the finger ([onMove]) and what a drop does ([onDrop]).
 */
@Stable
class DragController(val state: DragState, private val onMove: (Offset) -> Unit, private val onEnd: (dropped: Boolean) -> Settle?) {
    /** The home screen's window on the screen: a drag from another window (a menu, a sheet) is placed by it. */
    var windowOrigin: () -> Offset = { Offset.Zero }

    /** The icons' size on the home screen in px, for things that start a drag elsewhere. */
    var iconPx = 0f

    fun start(drag: Drag, finger: Offset) {
        // The bar is laid out anew for this drag (its buttons depend on what is dragged)
        state.buttons.clear()
        // The last drop's item makes room like any other now, and shows if it was still settling
        state.dropped = null
        state.settle = null
        state.drag = drag
        state.finger = finger
        onMove(finger)
    }

    // A gesture whose drag was already ended (Home cancels it under the finger) does nothing more: its lift mustn't
    // cut the drop's settling short

    fun move(finger: Offset) {
        if (state.drag == null) return
        state.finger = finger
        onMove(finger)
    }

    fun drop() {
        if (state.drag != null) end(onEnd(true))
    }

    fun cancel() {
        if (state.drag != null) end(onEnd(false))
    }

    private fun end(settle: Settle?) {
        // The item stands at its place at once (not travelling from the old one), unseen until the icon arrives
        state.dropped = settle?.hidden ?: state.drag?.item?.id
        state.settle = settle
        state.drag = null
        state.target = DropTarget.None
    }
}

val LocalDragController = staticCompositionLocalOf<DragController> { error("No DragController provided") }

/** Where the pages and the dock stand on screen, set by their layout, read by the drag. */
class HomeGeometry {
    /** The current page's box at full size (before the shrinking of a drag or edit mode). */
    var page = Rect.Zero
    var grid = Rect.Zero
    var dock = Rect.Zero

    /** An icon, the gap under it and its label, in px at full size: where an icon stands in its cell. */
    var iconPx = 0f
    var labelPx = 0f
    var gapPx = 0f

    /** One line of a label (a folder's cells always have one). */
    var linePx = 0f
}

/**
 * An item's position on its way to [target]: the others making room slide (fastSpatial, SPEC §7.2); the item just
 * dropped stands there at once – it was under the finger, not at its old place.
 */
@Composable
internal fun slideTo(target: Dp, id: Long): Dp {
    val dropped = LocalDragController.current.state.dropped == id
    val position = remember { Animatable(target, Dp.VectorConverter) }
    val spec = MaterialTheme.motionScheme.fastSpatialSpec<Dp>()
    LaunchedEffect(target) { if (dropped) position.snapTo(target) else position.animateTo(target, spec) }
    // In this very frame too, before the effect runs
    return if (dropped) target else position.value
}

/** The pages' panel (AOSP's look): its glass over the blurred wallpaper, without blur, and its edge, in the wallpaper's text color. */
private const val PANEL_GLASS = 0.16f
private const val PANEL_GLASS_SHARP = 0.28f
private const val PANEL_EDGE = 0.7f
private val PANEL_RADIUS = 28.dp
private val PANEL_SHAPE = RoundedCornerShape(PANEL_RADIUS)
private val PANEL_OVER = 8.dp

/** The gap between a shrunk page and the neighbor peeking beside it. */
private val PEEK_GAP = 8.dp

/** The gap between an icon and its label (Launcher3's 8 dp, owner, 9 Dec 2026; SPEC §4.3 had 6 dp). */
internal val LABEL_GAP = 8.dp

/** The pages' side padding (Launcher3's 8 dp for a 4 × 5 grid, owner, 9 Dec 2026; was 12 dp). */
internal val PAGE_PADDING = 8.dp

/** The labels' size by the grid choice (owner, 9 Dec 2026: as the system's launcher), provided by the home screen. */
val LocalLabelSize = staticCompositionLocalOf { GridChoice.MEDIUM.labelSp }

/** An icon's label: the theme's small body text at the grid's size, without its letter spacing (as Launcher3). */
@Composable
fun iconLabelStyle(): TextStyle = labelStyle(MaterialTheme.typography.bodySmall, LocalLabelSize.current)

fun labelStyle(base: TextStyle, sp: Float): TextStyle = base.copy(fontSize = sp.sp, lineHeight = (sp * 4f / 3f).sp, letterSpacing = 0.sp)

/**
 * The pages (SPEC §4.1): a pager of the grid's pages, each a grid of cells where items stand by their cell
 * position. While dragging, the items in the way move to the landing's places and an outline marks it. While
 * something is dragged (at [pageScale] 85 %, as Launcher3) and in edit mode (80 %, SPEC §7.1) the pages shrink toward
 * the bottom onto panels and the neighbors peek at the sides (the owner, 9 Dec 2026: a translucent panel over the
 * blurred wallpaper); after the last page an empty one with a plus takes a drop as a new page. [shrink] is how far
 * that has gone, 0 to 1. A long press on an empty place opens the empty-space menu at the finger.
 */
@Composable
fun Pages(
    grid: Grid,
    pager: PagerState,
    iconSize: Dp,
    editing: Boolean,
    pageScale: () -> Float,
    shrink: () -> Float,
    blur: Boolean,
    geometry: HomeGeometry,
    apps: (AppKey) -> AppEntry?,
    onOpen: (AppEntry, Rect) -> Unit,
    onOpenFolder: (FolderItem, Rect) -> Unit,
    onWidgets: () -> Unit,
    onWallpaper: () -> Unit,
    onEdit: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val drag = LocalDragController.current.state
    // While dragging every page stays composed: the dragged icon's own page keeps its gesture when the pages turn
    // The neighbors that peek must be composed too
    val shrinkNow by rememberUpdatedState(shrink)
    val shrunk by remember { derivedStateOf { shrinkNow() > 0f } }
    val beyond = when {
        drag.active -> grid.pages.size
        shrunk -> 1
        else -> 0
    }
    // The panel as AOSP's (the owner's screenshots, 9 Dec 2026): smoked glass in the wallpaper's text color over the
    // blurred wallpaper, edged by a line like the landing outline; the labels stay in the wallpaper's colors. Without
    // blur the glass is a little denser, the wallpaper behind being sharp
    val wallpaper = LocalWallpaperText.current
    val glass = wallpaper.color.copy(alpha = if (blur) PANEL_GLASS else PANEL_GLASS_SHARP)
    val edge = wallpaper.color.copy(alpha = PANEL_EDGE)
    HorizontalPager(pager, modifier, beyondViewportPageCount = beyond, key = { it }) { index ->
        val page = grid.pages.getOrNull(index) ?: Page()
        Box(
            Modifier
                .fillMaxSize()
                // At full size, before the layer: where the page will stand after a drop
                .onGloballyPositioned { if (index == pager.currentPage) geometry.page = it.boundsInWindow() }
                .graphicsLayer {
                    val scale = pageScale()
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0.5f, 1f)
                    // The neighbors move in by the room the shrinking leaves, less a gap: their edges peek
                    val offset = (index - pager.currentPage) - pager.currentPageOffsetFraction
                    translationX = -offset * (size.width * (1f - scale) - PEEK_GAP.toPx() * shrink())
                }
                // Drawn, not composed: the shrinking changes every frame
                .drawBehind {
                    val amount = shrink()
                    if (amount <= 0f) return@drawBehind
                    // A little taller than the page: widgets fill their cells to its top and bottom
                    val over = PANEL_OVER.toPx()
                    inset(0f, -over, 0f, -over) {
                        drawOutline(PANEL_SHAPE.createOutline(size, layoutDirection, this), glass.copy(alpha = glass.alpha * amount))
                        // As a border: the line inside the edge
                        val line = 2.dp.toPx()
                        inset(line / 2) {
                            val radius = PANEL_RADIUS.toPx() - line / 2
                            drawRoundRect(edge.copy(alpha = edge.alpha * amount), cornerRadius = CornerRadius(radius, radius), style = Stroke(line))
                        }
                    }
                },
        ) {
            if (index >= grid.pages.size) {
                // The page after the last one (edit mode, or a drag past the last page): a drop here makes it
                Icon(painterResource(R.drawable.ic_add), contentDescription = null, tint = wallpaper.color, modifier = Modifier.align(Alignment.Center).size(48.dp))
            }
            PageCells(grid, index, page, iconSize, editing, geometry, current = index == pager.currentPage, apps, onOpen, onOpenFolder, onWidgets, onWallpaper, onEdit, onSettings)
        }
    }
}

@Composable
private fun PageCells(
    grid: Grid,
    index: Int,
    page: Page,
    iconSize: Dp,
    editing: Boolean,
    geometry: HomeGeometry,
    current: Boolean,
    apps: (AppKey) -> AppEntry?,
    onOpen: (AppEntry, Rect) -> Unit,
    onOpenFolder: (FolderItem, Rect) -> Unit,
    onWidgets: () -> Unit,
    onWallpaper: () -> Unit,
    onEdit: () -> Unit,
    onSettings: () -> Unit,
) {
    val drag = LocalDragController.current.state
    val app = LocalContext.current.applicationContext as LauncherApplication
    val density = LocalDensity.current.density
    // While a widget's frame shows a long press on the page (a handle held before moving) opens no menu
    val frameOf = LocalWidgetFrame.current
    var menuAt by remember { mutableStateOf(Offset.Zero) }
    var menu by rememberMenuState()
    val target = (drag.target as? DropTarget.Cell)?.takeIf { it.page == index && drag.active }
    val landing = target?.landing as? Landing.Place
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .padding(horizontal = PAGE_PADDING)
            .onGloballyPositioned { if (current) geometry.grid = it.boundsInWindow() }
            // The cells at full size, for what is sized outside the home screen (a widget an app asks to pin)
            .onSizeChanged { size ->
                if (current && size.width > 0) {
                    app.home.cells = HomeModel.Cells(size.width / density / grid.columns, size.height / density / grid.rows, grid.columns, grid.rows)
                }
            }
            // The grid too: after a grid change a page whose items kept their cells is equal to the old one
            .pointerInput(editing, page, grid.columns, grid.rows) {
                detectTapGestures(
                    // In edit mode a tap on the page does nothing (a tap beside it leaves edit mode)
                    onTap = {},
                    onLongPress = {
                        // Only on empty space: a widget's own long press (which leaves the touch to it) isn't one
                        val cellX = (it.x / (size.width / grid.columns.toFloat())).toInt()
                        val cellY = (it.y / (size.height / grid.rows.toFloat())).toInt()
                        if (!editing && frameOf.widget == null && page.items.none { placed -> placed.covers(cellX, cellY) }) {
                            menuAt = it
                            menu = true
                        }
                    },
                )
            },
    ) {
        val cellWidth = maxWidth / grid.columns
        val cellHeight = maxHeight / grid.rows
        val wallpaper = LocalWallpaperText.current
        // Where the item lands (SPEC §7.2): an outline that follows the finger at once (under it while the rest
        // decides a taken cell), red with "No room" when there is none
        if (target != null) {
            val noRoom = target.landing is Landing.NoRoom
            val x = landing?.cell?.x ?: target.x
            val y = landing?.cell?.y ?: target.y
            val color = if (noRoom) MaterialTheme.colorScheme.error else wallpaper.color
            // As large as what is dragged (a widget's cells)
            val span = drag.drag?.span
            Box(
                Modifier
                    .offset(cellWidth * x, cellHeight * y)
                    .size(cellWidth * (span?.x ?: 1), cellHeight * (span?.y ?: 1))
                    .border(2.dp, color, RoundedCornerShape(20.dp)),
            )
            if (noRoom) NoRoomChip(Modifier.offset(cellWidth * x, cellHeight * y - 12.dp).width(cellWidth))
        }
        val dragged = drag.drag?.item?.id
        val widgetFrame = LocalWidgetFrame.current
        WidgetFrameDismiss(widgetFrame, index)
        for (placed in page.items) {
            // Keyed: an icon's state (its open menu) stays with it when another one goes
            key(placed.item.id) {
                // Out of the way of the landing (SPEC §7.2: the others move, fastSpatial)
                val moved = landing?.moves?.get(placed.item.id)
                // A widget being resized stands in the cells its frame has reached (SPEC §11.5)
                val resized = widgetFrame.resizes(placed.item.id)
                val x = slideTo(cellWidth * (if (resized) widgetFrame.x else moved?.x ?: placed.x), placed.item.id)
                val y = slideTo(cellHeight * (if (resized) widgetFrame.y else moved?.y ?: placed.y), placed.item.id)
                val spanX = if (resized) widgetFrame.w else placed.spanX
                val spanY = if (resized) widgetFrame.h else placed.spanY
                val hidden = placed.item.id == dragged || placed.item.id == drag.settle?.hidden
                Box(
                    Modifier
                        .offset { IntOffset(x.roundToPx(), y.roundToPx()) }
                        .size(cellWidth * spanX, cellHeight * spanY)
                        // The dragged item stays composed, only unseen: its own gesture carries the drag
                        .graphicsLayer { alpha = if (hidden) 0f else 1f },
                    contentAlignment = Alignment.Center,
                ) {
                    val item = placed.item
                    if (item is WidgetItem) {
                        HomeWidget(item, index, placed.x, placed.y, cellWidth * spanX, cellHeight * spanY, Span(spanX, spanY), editing)
                    } else {
                        // The label is the cell's width less 8 dp (SPEC §4.3); without labels the icon stands alone in the middle
                        val labelWidth = if (LocalLabelLines.current > 0) cellWidth - 8.dp else null
                        HomeItem(item, DragSource.PAGE, index, iconSize, labelWidth, editing, apps, onOpen, onOpenFolder)
                    }
                }
            }
        }
        // A widget's resize frame over everything on its page (SPEC §11.5)
        WidgetFrameOverlay(LocalWidgetFrame.current, grid, index, cellWidth, cellHeight)
        if (menu) {
            Box(Modifier.offset { menuAt.round() }.size(1.dp)) {
                EmptySpaceMenu(onDismiss = { menu = false }, onWidgets = onWidgets, onWallpaper = onWallpaper, onEdit = onEdit, onSettings = onSettings)
            }
        }
    }
}

@Composable
private fun NoRoomChip(modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_block), contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.label_no_room), style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

/** One item on a page or in the dock. Folders (2c), pinned shortcuts and widgets (stage 3) come with their parts. */
@Composable
private fun HomeItem(
    item: Item,
    source: DragSource,
    page: Int?,
    iconSize: Dp,
    labelWidth: Dp?,
    editing: Boolean,
    apps: (AppKey) -> AppEntry?,
    onOpen: (AppEntry, Rect) -> Unit,
    onOpenFolder: (FolderItem, Rect) -> Unit,
) {
    when (item) {
        is AppItem -> apps(item.app)?.let { HomeIcon(item, source, page, it, iconSize, labelWidth, editing, onOpen) }
        is FolderItem -> HomeFolder(item, source, page, iconSize, labelWidth, editing, apps, onOpenFolder)
        is ShortcutItem -> HomeShortcut(item, source, page, iconSize, labelWidth, editing, apps)
        else -> Unit
    }
}

/**
 * Under an icon something is dragged onto (SPEC §8.1): the future folder's background grows, in the icon shape,
 * 16 dp larger than the icon, in `primaryContainer`.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MergeHalo(id: Long, iconSize: Dp) {
    val drag = LocalDragController.current.state
    MergeHalo(drag.active && (drag.target as? DropTarget.Merge)?.let { it.target == id && it.ready } == true, iconSize)
}

/** The halo itself, [active] while a drop here would make or join a folder (also the drawer's cells). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MergeHalo(active: Boolean, iconSize: Dp) {
    val scale by animateFloatAsState(if (active) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "merge")
    if (scale > 0f) {
        // Larger than the icon by 40 % (the owner, 9 Dec 2026: it hid under the dragged icon), and taking no room of
        // its own: the label under the icon stays where it is
        val size = iconSize * HALO_SCALE
        Box(
            Modifier
                .layout { measurable, _ ->
                    val side = size.roundToPx()
                    val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(side, side))
                    layout(0, 0) { placeable.place(-side / 2, -side / 2) }
                }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(iconShapePolygon.toShape())
                .background(MaterialTheme.colorScheme.primaryContainer),
        )
    }
}

/**
 * An app icon about to take another into a new folder (SPEC §8.1, the owner, 9 Dec 2026): it shrinks to its place
 * in the folder's icon (the first of two) over the folder's background, its label fading; [active] while a drop here
 * makes the folder. Its progress 0…1.
 */
@Composable
internal fun foldingProgress(active: Boolean): Float {
    val progress by animateFloatAsState(if (active) 1f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "folding")
    return progress
}

/** The folder's background growing behind an icon that becomes a folder ([progress] 0…1). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FolderBackdrop(progress: Float, iconSize: Dp) {
    if (progress <= 0f) return
    Box(
        Modifier
            .size(iconSize)
            .graphicsLayer {
                val s = 0.6f + 0.4f * progress
                scaleX = s
                scaleY = s
                alpha = progress
            }
            .clip(iconShapePolygon.toShape())
            .background(folderColor()),
    )
}

/** The icon's way into the first place of a folder of two at [progress]: smaller, and to the left of the middle. */
internal fun GraphicsLayerScope.intoFolder(progress: Float, iconPx: Float, scale: Float = 1f) {
    val slot = folderSlot(2, 0)
    val s = scale * (1f + (FOLDER_PREVIEW - 1f) * progress)
    scaleX = s
    scaleY = s
    translationX = (slot.x + FOLDER_PREVIEW / 2 - 0.5f) * iconPx * progress
    translationY = (slot.y + FOLDER_PREVIEW / 2 - 0.5f) * iconPx * progress
}

/** The app a folder just dissolved into (its last app, left in its place): it unfolds from the folder's look. */
val LocalUnfolding = compositionLocalOf<Long?> { null }

/**
 * The app left in a folder's place when it dissolved between [before] and [after] (one app left: dragged out,
 * removed, uninstalled), or null.
 */
fun dissolvedInto(before: Layout?, after: Layout?): Long? {
    if (before == null || after == null) return null
    fun topLevel(layout: Layout): List<Item> = layout.dock + layout.grids.values.flatMap { grid -> grid.pages.flatMap { page -> page.items.map { it.item } } }
    val now = topLevel(after)
    val nowIds = now.map { it.id }.toSet()
    for (folder in topLevel(before).filterIsInstance<FolderItem>()) {
        if (folder.id in nowIds) continue
        folder.items.firstOrNull { it.id in nowIds }?.let { return it.id }
    }
    return null
}

/** The folder's background under an icon taking another, against the icon. */
private const val HALO_SCALE = 1.4f

/** How many lines the labels on the pages take (Settings › Home screen, SPEC §4.3): 0 hidden, 1, or 2. */
val LocalLabelLines = compositionLocalOf { 1 }

/**
 * A folder on the home screen (SPEC §8.2): its icon with previews, its name under it in the pages (no label when it
 * has none, the row kept). A tap opens it; it has no menu: a long press and a move drags it at once.
 */
@Composable
private fun HomeFolder(
    folder: FolderItem,
    source: DragSource,
    page: Int?,
    iconSize: Dp,
    labelWidth: Dp?,
    editing: Boolean,
    apps: (AppKey) -> AppEntry?,
    onOpenFolder: (FolderItem, Rect) -> Unit,
) {
    val dragging = LocalDragController.current
    val text = LocalWallpaperText.current
    val density = LocalDensity.current.density
    val iconPx = with(LocalDensity.current) { iconSize.toPx() }
    val held = rememberPressScale()
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val previews = folder.items.mapNotNull { (it as? AppItem)?.let { item -> apps(item.app) } }
    val description = stringResource(R.string.content_description_folder, folder.name, folder.items.size)
    Column(
        Modifier
            .iconGestures(
                key = folder.id,
                // Not in edit mode: there the pages are being arranged, as an app doesn't open there either
                onTap = { if (!editing) onOpenFolder(folder, bounds) },
                onLongPress = {},
                onDragStart = { press, finger ->
                    val scale = if (bounds.width > 0f) iconPx / bounds.width else 1f
                    val normal = bounds.width / held.value.coerceAtLeast(0.01f)
                    val origin = bounds.center - Offset(normal / 2, normal / 2)
                    held.snap()
                    dragging.start(Drag(folder, null, source, (press - bounds.topLeft) * scale, 1f / scale, origin, page, previews), finger)
                },
                onDrag = dragging::move,
                onDragEnd = dragging::drop,
                onDragCancel = dragging::cancel,
                onPress = { held.pressed = it },
            )
            // One node with the label (M3's basics): opened by accessibility actions too
            .clearAndSetSemantics {
                contentDescription = description
                onClick {
                    if (!editing) onOpenFolder(folder, bounds)
                    true
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            MergeHalo(folder.id, iconSize)
            // An icon about to join: the previews make room for it
            val drag = LocalDragController.current.state
            val incoming = foldingProgress(drag.active && (drag.target as? DropTarget.Merge)?.let { it.target == folder.id && it.ready } == true)
            FolderIcon(
                previews,
                iconSize,
                Modifier
                    .graphicsLayer {
                        scaleX = held.value
                        scaleY = held.value
                    }
                    .onGloballyPositioned { bounds = it.boundsInWindow() },
                incoming = incoming,
                dot = LocalNotificationDots.current.any(previews),
            )
        }
        if (labelWidth != null) {
            Spacer(Modifier.height(LABEL_GAP))
            Text(
                folder.name,
                style = text.style(iconLabelStyle(), density),
                // Always as many lines high as set: every icon of a row stands at the same height
                maxLines = LocalLabelLines.current,
                minLines = LocalLabelLines.current,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(labelWidth),
            )
        }
    }
}

/**
 * An app on the home screen (SPEC §4.2–4.3): its icon, and under it in the pages its label in one line in the
 * wallpaper's colors. A tap opens it (not in edit mode); a long press, its menu with Remove (SPEC §10.1); a long
 * press and a move drags it (SPEC §7.2).
 */
@Composable
private fun HomeIcon(item: AppItem, source: DragSource, page: Int?, entry: AppEntry, iconSize: Dp, labelWidth: Dp?, editing: Boolean, onOpen: (AppEntry, Rect) -> Unit) {
    val actions = LocalAppActions.current
    val dragging = LocalDragController.current
    val text = LocalWallpaperText.current
    val density = LocalDensity.current.density
    val iconPx = with(LocalDensity.current) { iconSize.toPx() }
    val held = rememberPressScale()
    var bounds by remember { mutableStateOf(Rect.Zero) }
    var menu by rememberMenuState()
    var shortcuts by remember { mutableStateOf(emptyList<ShortcutEntry>()) }
    if (menu) {
        LaunchedEffect(entry.key, entry.stamp) { shortcuts = actions.menuShortcuts(entry) }
    }
    Column(
        Modifier
            .iconGestures(
                key = item.id,
                onTap = { if (!editing) onOpen(entry, bounds) },
                onLongPress = { menu = true },
                onDragStart = { press, finger ->
                    menu = false
                    // Held where the finger took the icon itself (not the cell with its label), in the icon's own size;
                    // the bounds hold the growth while held and edit mode's smaller page, the dragged icon starts there
                    val scale = if (bounds.width > 0f) iconPx / bounds.width else 1f
                    // Its place at its normal size, for going back
                    val normal = bounds.width / held.value.coerceAtLeast(0.01f)
                    val origin = bounds.center - Offset(normal / 2, normal / 2)
                    held.snap()
                    dragging.start(Drag(item, entry, source, (press - bounds.topLeft) * scale, startScale = 1f / scale, origin = origin, originPage = page), finger)
                },
                onDrag = dragging::move,
                onDragEnd = dragging::drop,
                onDragCancel = dragging::cancel,
                onPress = { held.pressed = it },
            )
            // One node with the label (M3's basics): opened and its menu reached by accessibility actions too
            .clearAndSetSemantics {
                contentDescription = entry.label
                onClick {
                    if (!editing) onOpen(entry, bounds)
                    true
                }
                onLongClick {
                    menu = true
                    true
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val drag = LocalDragController.current.state
        // The other way too: left alone by its folder (one app left), it unfolds from its place there to a full icon
        val unfolding = LocalUnfolding.current == item.id
        val unfold = remember(item.id) { Animatable(if (unfolding) 1f else 0f) }
        val unfoldSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
        LaunchedEffect(item.id) { if (unfold.value > 0f) unfold.animateTo(0f, unfoldSpec) }
        val folding = maxOf(foldingProgress(drag.active && (drag.target as? DropTarget.Merge)?.let { it.target == item.id && it.ready } == true), unfold.value)
        Box(contentAlignment = Alignment.Center) {
            FolderBackdrop(folding, iconSize)
            AppIcon(
                entry,
                iconSize,
                Modifier
                    // Grows while held (SPEC §7.2 lift, the owner's wish of 9 Dec 2026); into a folder's place when another
                    // icon is about to join it
                    .graphicsLayer { intoFolder(folding, iconPx, held.value) }
                    .onGloballyPositioned { bounds = it.boundsInWindow() },
                dot = LocalNotificationDots.current.has(entry),
                marks = true,
            )
        }
        if (labelWidth != null) {
            Spacer(Modifier.height(LABEL_GAP))
            Text(
                entry.label,
                modifier = Modifier.width(labelWidth).graphicsLayer { alpha = 1f - folding },
                style = text.style(iconLabelStyle(), density),
                // Always as many lines high as set: every icon of a row stands at the same height
                maxLines = LocalLabelLines.current,
                minLines = LocalLabelLines.current,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
        AppMenu(
            expanded = menu,
            entry = entry,
            shortcuts = shortcuts,
            bounds = bounds,
            onDismiss = { menu = false },
            onRemove = { actions.removeFromHome(item.id, entry.label) },
        )
    }
}

/**
 * The dock (SPEC §5): its items in order, each in an equal slot of the width – three icons are three slots, not five
 * with gaps. No labels, no background. While something is dragged over it, the icons move apart for the gap and an
 * insertion mark stands there (SPEC §5.2); the dragged item's own slot closes up.
 */
@Composable
fun Dock(
    items: List<Item>,
    iconSize: Dp,
    geometry: HomeGeometry,
    apps: (AppKey) -> AppEntry?,
    onOpen: (AppEntry, Rect) -> Unit,
    onOpenFolder: (FolderItem, Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val drag = LocalDragController.current.state
    val dragged = drag.drag?.item?.id
    val gap = (drag.target as? DropTarget.Dock)?.index?.takeIf { drag.active }
    val shown = items.filter { it.id != dragged }
    val slots = shown.size + (if (gap != null) 1 else 0)
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            // The pages' own: as many icons as the grid has columns stand right under its columns
            .padding(horizontal = PAGE_PADDING)
            .height(iconSize)
            .onGloballyPositioned { geometry.dock = it.boundsInWindow() },
    ) {
        val slot = if (slots > 0) maxWidth / slots else maxWidth
        val color = LocalWallpaperText.current.color
        items.forEach { item ->
            key(item.id) {
                // The dragged item stays composed (its gesture carries the drag), unseen and out of the slots
                val hidden = item.id == dragged || item.id == drag.settle?.hidden
                val index = shown.indexOf(item).coerceAtLeast(0)
                val position = if (gap != null && index >= gap) index + 1 else index
                val x = slideTo(slot * position + (slot - iconSize) / 2, item.id)
                Box(Modifier.offset { IntOffset(x.roundToPx(), 0) }.size(iconSize).graphicsLayer { alpha = if (hidden) 0f else 1f }) {
                    HomeItem(item, DragSource.DOCK, null, iconSize, labelWidth = null, editing = false, apps, onOpen, onOpenFolder)
                }
            }
        }
        if (gap != null) {
            // The insertion mark (SPEC §5.2): 4 × 44 dp in the wallpaper's colors
            Box(
                Modifier
                    .offset(x = slot * gap + slot / 2 - 2.dp, y = (iconSize - 44.dp) / 2)
                    .size(4.dp, 44.dp)
                    .background(color, RoundedCornerShape(2.dp)),
            )
        }
    }
}

/**
 * The page indicator (SPEC §4.5): 6 dp dots, the current page a 16 dp pill, in the wallpaper's colors (other pages at
 * 55 %); shown only with more than one page.
 */
@Composable
fun PageIndicator(count: Int, current: Int, modifier: Modifier = Modifier) {
    val color = LocalWallpaperText.current.color
    val description = stringResource(R.string.content_description_page, current + 1, count)
    Row(
        modifier.height(6.dp).semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (count < 2) return@Row
        repeat(count) { index ->
            val width by animateDpAsState(if (index == current) 16.dp else 6.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "page")
            Box(Modifier.size(width, 6.dp).background(if (index == current) color else color.copy(alpha = color.alpha * 0.55f), CircleShape))
        }
    }
}

/** The menu of a long press on an empty place (SPEC §7.3): Wallpaper; Edit home screen; Settings. Widgets come with stage 3. */
@Composable
private fun EmptySpaceMenu(onDismiss: () -> Unit, onWidgets: () -> Unit, onWallpaper: () -> Unit, onEdit: () -> Unit, onSettings: () -> Unit) {
    // SPEC §7.3: Widgets and Wallpaper; Edit home screen; Settings
    val groups = listOf(
        listOf(Triple(R.string.menu_widgets, R.drawable.ic_widgets, onWidgets), Triple(R.string.menu_wallpaper, R.drawable.ic_wallpaper, onWallpaper)),
        listOf(Triple(R.string.menu_edit_home, R.drawable.ic_edit, onEdit)),
        listOf(Triple(R.string.title_settings, R.drawable.ic_settings, onSettings)),
    )
    DropdownMenuPopup(expanded = true, onDismissRequest = onDismiss) {
        groups.forEachIndexed { index, items ->
            if (index > 0) Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(index, groups.size)) {
                items.forEachIndexed { position, (label, icon, action) ->
                    DropdownMenuItem(
                        text = { Text(stringResource(label)) },
                        leadingIcon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(24.dp)) },
                        shape = MenuDefaults.itemShape(position, items.size).shape,
                        onClick = {
                            onDismiss()
                            action()
                        },
                    )
                }
            }
        }
    }
}
