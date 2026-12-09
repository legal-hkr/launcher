package sh.hnet.launcher.ui.home

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import kotlin.math.roundToInt
import sh.hnet.launcher.R
import sh.hnet.launcher.layout.Grid
import sh.hnet.launcher.layout.LayoutOps
import sh.hnet.launcher.layout.WidgetItem
import sh.hnet.launcher.widgets.ResizeLimits
import sh.hnet.launcher.widgets.Widgets

/**
 * The resize frame of one widget (SPEC §10.4, §11.5), shown after a long press without a move: where it stands now
 * (the cells it would take, snapping while a handle moves), how far it may go, and its menu. The home screen opens it
 * ([open]) and does what it asks ([actions]).
 */
@Stable
class WidgetFrame {
    var widget by mutableStateOf<WidgetItem?>(null)
        private set
    var page by mutableIntStateOf(0)
        private set
    var x by mutableIntStateOf(0)
    var y by mutableIntStateOf(0)
    var w by mutableIntStateOf(1)
    var h by mutableIntStateOf(1)
    var limits = ResizeLimits(1, 1, 1, 1, horizontal = false, vertical = false)
        private set
    var reconfigurable = false
        private set
    var label = ""
        private set

    /**
     * The side whose handle is being moved, or null. Meanwhile the frame follows the finger ([dragX], [dragY] since
     * [startX]…[startH]) and the widget takes the nearest cells it may ([x]…[h]); the provider learns its size on release.
     */
    var resizing by mutableStateOf<Side?>(null)
    var dragX by mutableFloatStateOf(0f)
    var dragY by mutableFloatStateOf(0f)
    var startX = 0
    var startY = 0
    var startW = 1
    var startH = 1

    /** The menu under the frame; it goes at a touch elsewhere, the frame stays until a tap beside it. */
    var menu by mutableStateOf(false)

    /** What the home screen supplies: the widget's limits and menu, and what the frame's gestures change. */
    var actions: Actions? = null

    class Actions(
        val describe: (WidgetItem) -> Triple<ResizeLimits, Boolean, String>?,
        val resize: (WidgetItem, Int, Int, Int, Int) -> Boolean,
        val reconfigure: (WidgetItem) -> Unit,
        val remove: (WidgetItem, String) -> Unit,
    )

    fun open(item: WidgetItem, page: Int, x: Int, y: Int, w: Int, h: Int) {
        val (limits, reconfigurable, label) = actions?.describe?.invoke(item) ?: return
        this.limits = limits
        this.reconfigurable = reconfigurable
        this.label = label
        this.page = page
        this.x = x
        this.y = y
        this.w = w
        this.h = h
        widget = item
        menu = true
    }

    fun close() {
        widget = null
        menu = false
        resizing = null
    }

    /** Whether widget [id] is being resized now: it stands in [x]…[h], not in its layout cells. */
    fun resizes(id: Long): Boolean = resizing != null && widget?.id == id
}

val LocalWidgetFrame = staticCompositionLocalOf { WidgetFrame() }

/**
 * Under the items of page [pageIndex] while a frame shows there: a tap on the page beside the items ends it (a tap on
 * the framed widget ends it too, in its own gesture; other icons open as usual).
 */
@Composable
fun WidgetFrameDismiss(frame: WidgetFrame, pageIndex: Int) {
    if (frame.widget == null || frame.page != pageIndex) return
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { frame.close() } })
}

/** The sides a handle moves. */
enum class Side { LEFT, TOP, RIGHT, BOTTOM }

/**
 * The frame over page [pageIndex] of [grid] in cells of [cellWidth] × [cellHeight] (SPEC §11.5): a 2 dp outline with
 * 28 dp corners 4 dp outside the widget and 20 dp handles on the sides it may grow or shrink to, in the wallpaper's
 * colors with a shadow; the menu under it. A tap anywhere else on the page closes it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WidgetFrameOverlay(frame: WidgetFrame, grid: Grid, pageIndex: Int, cellWidth: Dp, cellHeight: Dp) {
    val widget = frame.widget ?: return
    if (frame.page != pageIndex) return
    val color = LocalWallpaperText.current.color
    val density = LocalDensity.current
    // The widget fills its cells less its padding; the frame stands 4 dp outside the widget
    val inset = Widgets.PADDING_DP.dp - OUTSIDE
    // While a handle moves the frame follows the finger (within the provider's limits and the grid), the widget
    // snapping under it; let go, the frame settles on the widget's cells
    val side = frame.resizing
    val limits = frame.limits
    var l = cellWidth * frame.x + inset
    var t = cellHeight * frame.y + inset
    var r = cellWidth * (frame.x + frame.w) - inset
    var b = cellHeight * (frame.y + frame.h) - inset
    if (side != null) {
        val dx = with(density) { frame.dragX.toDp() }
        val dy = with(density) { frame.dragY.toDp() }
        val startLeft = cellWidth * frame.startX + inset
        val startTop = cellHeight * frame.startY + inset
        val startRight = cellWidth * (frame.startX + frame.startW) - inset
        val startBottom = cellHeight * (frame.startY + frame.startH) - inset
        l = startLeft
        t = startTop
        r = startRight
        b = startBottom
        when (side) {
            // Each range is kept non-empty (a grid made smaller meanwhile must not throw)
            Side.RIGHT -> r = (startRight + dx).coerceIn(cellWidth * (frame.startX + limits.minW) - inset, maxOf(cellWidth * (frame.startX + limits.minW), cellWidth * minOf(frame.startX + limits.maxW, grid.columns)) - inset)
            Side.LEFT -> l = (startLeft + dx).coerceIn(cellWidth * maxOf(0, frame.startX + frame.startW - limits.maxW) + inset, maxOf(cellWidth * maxOf(0, frame.startX + frame.startW - limits.maxW), cellWidth * (frame.startX + frame.startW - limits.minW)) + inset)
            Side.BOTTOM -> b = (startBottom + dy).coerceIn(cellHeight * (frame.startY + limits.minH) - inset, maxOf(cellHeight * (frame.startY + limits.minH), cellHeight * minOf(frame.startY + limits.maxH, grid.rows)) - inset)
            Side.TOP -> t = (startTop + dy).coerceIn(cellHeight * maxOf(0, frame.startY + frame.startH - limits.maxH) + inset, maxOf(cellHeight * maxOf(0, frame.startY + frame.startH - limits.maxH), cellHeight * (frame.startY + frame.startH - limits.minH)) + inset)
        }
    }
    // Handles stay on the screen: with the pages' 8 dp padding and widgets filling their cells, an outer column's frame
    // would put half a handle past the screen's edge
    val edge = HANDLE / 2 - PAGE_PADDING
    l = l.coerceAtLeast(edge)
    r = r.coerceAtMost(cellWidth * grid.columns - edge)
    val spec = if (side != null) snap() else MaterialTheme.motionScheme.fastSpatialSpec<Dp>()
    val left by animateDpAsState(l, spec, label = "frameLeft")
    val top by animateDpAsState(t, spec, label = "frameTop")
    val width by animateDpAsState(r - l, spec, label = "frameWidth")
    val height by animateDpAsState(b - t, spec, label = "frameHeight")
    Box(
        Modifier
            .offset { IntOffset(left.roundToPx(), top.roundToPx()) }
            .size(width, height)
            .border(2.dp, color, RoundedCornerShape(28.dp)),
    )
    val sides = buildList {
        if (frame.limits.horizontal) {
            add(Side.LEFT)
            add(Side.RIGHT)
        }
        if (frame.limits.vertical) {
            add(Side.TOP)
            add(Side.BOTTOM)
        }
    }
    for (side in sides) {
        val (cx, cy) = when (side) {
            Side.LEFT -> left to top + height / 2
            Side.RIGHT -> left + width to top + height / 2
            Side.TOP -> left + width / 2 to top
            Side.BOTTOM -> left + width / 2 to top + height
        }
        Handle(frame, widget, grid, side, cellWidth, cellHeight, Modifier.offset { IntOffset((cx - TOUCH / 2).roundToPx(), (cy - TOUCH / 2).roundToPx()) }, color)
    }
    // The menu under the frame (SPEC §10.4): Reconfigure when the provider allows it, Remove
    // Anchored on the whole frame and a gap around it (the owner, 9 Dec 2026: not right against the frame): with no
    // room under it the menu goes above it, never over the widget
    Box(Modifier.offset { IntOffset(left.roundToPx(), (top - MENU_GAP).roundToPx()) }.size(width, height + MENU_GAP * 2)) {
        DropdownMenuPopup(
            expanded = frame.menu,
            onDismissRequest = { frame.menu = false },
            // The handles stay usable while it shows: a touch elsewhere only closes it
            properties = PopupProperties(focusable = false),
        ) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                val items: List<Triple<Int, Int, () -> Unit>> = buildList {
                    if (frame.reconfigurable) add(Triple(R.string.menu_reconfigure, R.drawable.ic_tune) { frame.actions?.reconfigure?.invoke(widget) })
                    add(Triple(R.string.menu_remove_widget, R.drawable.ic_close) { frame.actions?.remove?.invoke(widget, frame.label) })
                }
                items.forEachIndexed { index, (label, icon, action) ->
                    DropdownMenuItem(
                        text = { Text(stringResource(label)) },
                        leadingIcon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(24.dp)) },
                        shape = MenuDefaults.itemShape(index, items.size).shape,
                        onClick = {
                            frame.close()
                            action()
                        },
                    )
                }
            }
        }
    }
}

/**
 * One handle: a 20 dp circle in a 48 dp touch area. Moving it changes the widget's cells on its side, snapping per
 * cell, within the provider's limits and the grid, into free cells only; on release the widget takes them.
 */
@Composable
private fun Handle(frame: WidgetFrame, widget: WidgetItem, grid: Grid, side: Side, cellWidth: Dp, cellHeight: Dp, modifier: Modifier, color: androidx.compose.ui.graphics.Color) {
    val currentGrid by rememberUpdatedState(grid)
    val start = remember { IntArray(4) }
    // Taken away (Home, Back), or the cells refused: the widget keeps the cells it had
    fun cancel() {
        frame.resizing = null
        frame.x = start[0]
        frame.y = start[1]
        frame.w = start[2]
        frame.h = start[3]
    }
    fun finish() {
        if (frame.x == start[0] && frame.y == start[1] && frame.w == start[2] && frame.h == start[3]) {
            frame.resizing = null
            return
        }
        if (frame.actions?.resize?.invoke(widget, frame.x, frame.y, frame.w, frame.h) == true) frame.resizing = null else cancel()
    }
    Box(
        modifier
            .size(TOUCH)
            // By the screen's sides the system's back gesture would take the touch first
            .systemGestureExclusion()
            .pointerInput(widget.id, side) {
                detectDragGestures(
                    onDragStart = {
                        start[0] = frame.x
                        start[1] = frame.y
                        start[2] = frame.w
                        start[3] = frame.h
                        frame.startX = frame.x
                        frame.startY = frame.y
                        frame.startW = frame.w
                        frame.startH = frame.h
                        frame.dragX = 0f
                        frame.dragY = 0f
                        frame.resizing = side
                        frame.menu = false
                    },
                    onDragEnd = { finish() },
                    onDragCancel = { cancel() },
                    onDrag = { change, amount ->
                        change.consume()
                        frame.dragX += amount.x
                        frame.dragY += amount.y
                        val cellsX = (frame.dragX / cellWidth.toPx()).roundToInt()
                        val cellsY = (frame.dragY / cellHeight.toPx()).roundToInt()
                        val limits = frame.limits
                        var x = start[0]
                        var y = start[1]
                        var w = start[2]
                        var h = start[3]
                        when (side) {
                            Side.RIGHT -> w = (start[2] + cellsX).coerceIn(limits.minW, minOf(limits.maxW, currentGrid.columns - x))
                            Side.LEFT -> {
                                w = (start[2] - cellsX).coerceIn(limits.minW, minOf(limits.maxW, start[0] + start[2]))
                                x = start[0] + start[2] - w
                            }
                            Side.BOTTOM -> h = (start[3] + cellsY).coerceIn(limits.minH, minOf(limits.maxH, currentGrid.rows - y))
                            Side.TOP -> {
                                h = (start[3] - cellsY).coerceIn(limits.minH, minOf(limits.maxH, start[1] + start[3]))
                                y = start[1] + start[3] - h
                            }
                        }
                        // Only into free cells: from the size asked for back toward the one it started with, the first that fits
                        // (a fast move past another item still takes the free cells before it)
                        val taken = LayoutOps.occupancy(currentGrid, frame.page, widget.id)
                        while (!LayoutOps.fits(taken, x, y, w, h) && (w != start[2] || h != start[3])) {
                            when (side) {
                                Side.RIGHT -> w += if (w > start[2]) -1 else 1
                                Side.BOTTOM -> h += if (h > start[3]) -1 else 1
                                Side.LEFT -> {
                                    w += if (w > start[2]) -1 else 1
                                    x = start[0] + start[2] - w
                                }
                                Side.TOP -> {
                                    h += if (h > start[3]) -1 else 1
                                    y = start[1] + start[3] - h
                                }
                            }
                        }
                        if (LayoutOps.fits(taken, x, y, w, h)) {
                            frame.x = x
                            frame.y = y
                            frame.w = w
                            frame.h = h
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Spacer(Modifier.size(HANDLE).shadow(2.dp, CircleShape).background(color, CircleShape))
    }
}

/** The frame stands this far outside the widget's cells. */
private val OUTSIDE = 4.dp
private val HANDLE = 20.dp
private val TOUCH = 48.dp

/** Between the frame and its menu: the handles' half outside the frame and some air. */
private val MENU_GAP = 16.dp
