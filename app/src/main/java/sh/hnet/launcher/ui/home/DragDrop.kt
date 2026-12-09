package sh.hnet.launcher.ui.home

import android.view.HapticFeedbackConstants
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.platform.LocalViewConfiguration
import kotlinx.coroutines.delay
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.AppEntry
import androidx.compose.ui.graphics.Color
import sh.hnet.launcher.ui.components.ShortcutIcon
import sh.hnet.launcher.apps.ShortcutEntry
import androidx.compose.material3.toShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import sh.hnet.launcher.ui.components.iconShapePolygon
import sh.hnet.launcher.apps.Profile
import sh.hnet.launcher.widgets.Span
import sh.hnet.launcher.widgets.WidgetProvider
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.staticCompositionLocalOf
import sh.hnet.launcher.layout.Item
import sh.hnet.launcher.layout.Landing
import sh.hnet.launcher.ui.components.AppIcon
import sh.hnet.launcher.ui.components.FolderIcon

/** Where a drag began (LOGIKA §11): the source decides the drop targets (no Remove from the drawer). */
enum class DragSource {
    PAGE,
    DOCK,
    DRAWER,
    FOLDER,

    /** Something new taken out of a window over the screen (a menu's shortcut, the widget picker's preview). */
    MENU,
}

/**
 * What is being dragged: [item] (null for an app from the drawer, which gets a new item when it lands), its app, its
 * source, and where the finger holds the icon ([grab], in the icon's own size). [startScale] is the icon's scale where
 * it was taken (edit mode draws pages at 80 %); [origin], its top left in the window, for going back there.
 */
class Drag(
    val item: Item?,
    /** The app; null for a folder, drawn from its [previews]. */
    val entry: AppEntry?,
    val source: DragSource,
    val grab: Offset,
    val startScale: Float = 1f,
    val origin: Offset? = null,
    val originPage: Int? = null,
    val previews: List<AppEntry> = emptyList(),
    /** From an open drawer folder: its profile (out of the panel over the drawer, the app leaves the folder). */
    val drawerFolder: Profile? = null,
    /** From the drawer's list itself (not the recent row or results): it may make drawer folders (SPEC §6.7). */
    val listed: Boolean = false,
    /** A widget: its picture as it was taken (drawn instead of an icon) and its size in cells. */
    val snapshot: ImageBitmap? = null,
    val span: Span = Span(1, 1),
    /** The name for Remove's snackbar when it isn't the app's or the folder's (a widget's, a shortcut's). */
    val label: String? = null,
    /** A pinned shortcut: drawn as its own icon with its app's badge. */
    val shortcut: ShortcutEntry? = null,
    /** A widget not on the home screen yet (from the picker): its provider, added where it is dropped. */
    val newWidget: WidgetProvider? = null,
    /** Taken out of a window inside the drawer's sheet (a menu there): the sheet stays composed for the gesture. */
    val inSheet: Boolean = false,
) {
    /** The item as the home screen knows it: none for an app from a drawer folder (dropped there, it is a new item). */
    val homeItem: Item? get() = item.takeIf { drawerFolder == null }
}

/**
 * The dragged icon after the finger lifted (SPEC §7.2, §17): from [from] at [fromScale] to its place [to] at [toScale],
 * or fading out where it is when [to] is null (dropped on a target, or its place out of view). [hidden] is the item
 * shown at its place only once the icon has arrived.
 */
class Settle(
    val entry: AppEntry?,
    val previews: List<AppEntry>,
    val from: Offset,
    val fromScale: Float,
    val to: Offset?,
    val toScale: Float,
    val hidden: Long?,
    val snapshot: ImageBitmap? = null,
    val shortcut: ShortcutEntry? = null,
)

/** The drop targets at the top of the screen (SPEC §7.2). */
enum class TargetButton(@param:DrawableRes val icon: Int, val label: Int) {
    REMOVE(R.drawable.ic_close, R.string.label_target_remove),
    INFO(R.drawable.ic_info, R.string.label_target_info),
    UNINSTALL(R.drawable.ic_delete, R.string.label_target_uninstall),
}

/** What is under the finger (LOGIKA §11, state 4). */
sealed interface DropTarget {
    data object None : DropTarget
    data class Button(val button: TargetButton) : DropTarget

    /** A cell of a page; [landing] once the finger has rested on it (state 5), null before. */
    data class Cell(val page: Int, val x: Int, val y: Int, val landing: Landing?) : DropTarget

    /** A gap in the dock before [index]; null index when the dock is full (no room). */
    data class Dock(val index: Int?) : DropTarget

    /** The strip by a page's side edge (state 6): -1 left, +1 right. */
    data class Edge(val side: Int) : DropTarget

    /**
     * The middle of the icon [target] on [page] (null: the dock): once the finger rested there ([ready], 150 ms) a drop
     * makes a folder or joins it (SPEC §8.1, LOGIKA §12.2). Before that a drop takes the icon's place as a plain
     * drop would: the cell [x], [y], or the dock index [x].
     */
    data class Merge(val target: Long, val page: Int?, val x: Int, val y: Int, val ready: Boolean) : DropTarget

    /** A place in the open folder's panel, where a drag from it reorders (SPEC §8.3). */
    data class FolderSlot(val index: Int) : DropTarget

    /**
     * The middle of a drawer cell (SPEC §6.7): a loose app ([target] its `AppKey`) or a drawer folder ([target] its id).
     * Once [ready] (the rest), a drop makes a drawer folder or joins it.
     */
    data class DrawerMerge(val target: Any, val ready: Boolean) : DropTarget

    /** Over the drawer's sheet with nothing under the finger: an app from a drawer folder dropped here is loose again. */
    data object Sheet : DropTarget
}

/** Where the drawer's cells (loose apps by `AppKey`, folders by id) have their icons' middles on screen, for drops on them. */
class DrawerTargets {
    val centers = mutableMapOf<Any, Offset>()

    /** The part of the list in view (under the field and the switch, above the bottom padding): drops only there. */
    var area = Rect.Zero

    /** The target under [finger] within [radius] of its middle, both in view. */
    fun at(finger: Offset, radius: (Any) -> Float, accept: (Any) -> Boolean): Any? {
        if (!area.contains(finger)) return null
        return centers.entries.firstOrNull { (target, center) -> accept(target) && area.contains(center) && (finger - center).getDistance() < radius(target) }?.key
    }
}

val LocalDrawerTargets = staticCompositionLocalOf { DrawerTargets() }

/** The drag in progress, the finger in window coordinates, and what is under it. */
@Stable
class DragState {
    var drag by mutableStateOf<Drag?>(null)
    var finger by mutableStateOf(Offset.Zero)
    var target by mutableStateOf<DropTarget>(DropTarget.None)

    /** The item of the last drop: it stands at its new place at once, it doesn't travel there from its old one. */
    var dropped by mutableStateOf<Long?>(null)

    /** The dragged icon on its way to its place after the drop. */
    var settle by mutableStateOf<Settle?>(null)

    /** The lifted icon's scale as last drawn, where the settling starts. */
    var liftScale = 1f

    /** The scale the pages take during a drag (spring-loaded or edit mode): a lifted widget's picture follows it. */
    var pageScale by mutableFloatStateOf(1f)

    val active: Boolean get() = drag != null

    /** Where the drop targets stand on screen, set by their layout. */
    val buttons = mutableMapOf<TargetButton, Rect>()
}

/**
 * An icon's touch (LOGIKA §11, states 1–4): a tap ([onTap]); a long press ([onLongPress], its menu); a long press
 * and a move beyond the touch slop begins a drag ([onDragStart] with where the finger went down and where it is, both
 * in the window), then every
 * move ([onDrag], the finger in the window) until the finger lifts ([onDragEnd]) or the gesture is taken away
 * ([onDragCancel]). After the long press the gesture is the icon's: no page turns and no sheet moves under it.
 */
@Composable
fun Modifier.iconGestures(
    key: Any,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDragStart: (press: Offset, finger: Offset) -> Unit,
    onDrag: (finger: Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    /** Held (true) and let go (false), for the icon's growth while held ([rememberPressScale]). */
    onPress: (Boolean) -> Unit = {},
): Modifier {
    val view = LocalView.current
    val press by rememberUpdatedState(onPress)
    val tap by rememberUpdatedState(onTap)
    val longPress by rememberUpdatedState(onLongPress)
    val start by rememberUpdatedState(onDragStart)
    val move by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onDragEnd)
    val cancel by rememberUpdatedState(onDragCancel)
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    fun window(local: Offset): Offset = coordinates[0]?.takeIf { it.isAttached }?.localToWindow(local) ?: local
    return this
        .onGloballyPositioned { coordinates[0] = it }
        .pointerInput(key) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // The touch is the icon's: the page under it starts no tap or long press of its own
                down.consume()
                press(true)
                val held = try {
                    awaitLongPressOrCancellation(down.id)
                } finally {
                    // A tap, a swipe that went to the pages, or the node gone: let go
                    if (currentEvent.changes.none { it.id == down.id && it.pressed }) press(false)
                }
                if (held == null) {
                    press(false)
                    // Lifted before the long press, without moving away: a tap
                    val up = currentEvent.changes.firstOrNull { it.id == down.id }
                    if (up != null && up.changedToUpIgnoreConsumed() && !up.isConsumed) {
                        up.consume()
                        tap()
                    }
                    return@awaitEachGesture
                }
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                longPress()
                var dragging = false
                var finished = false
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == held.id } ?: break
                        // The system took the touch (screen off, a system gesture): its up comes consumed – a cancel, not a drop
                        if (!change.pressed && change.isConsumed) break
                        if (change.changedToUpIgnoreConsumed()) {
                            change.consume()
                            finished = true
                            press(false)
                            if (dragging) end()
                            break
                        }
                        if (!dragging && (change.position - held.position).getDistance() > viewConfiguration.touchSlop) {
                            dragging = true
                            // The icon is lifted at the size it grew to (the dragged one takes over)
                            start(window(held.position), window(change.position))
                        }
                        if (dragging) move(window(change.position))
                        change.consume()
                    }
                } finally {
                    press(false)
                    if (dragging && !finished) cancel()
                }
            }
        }
}

/**
 * The drop target bar (SPEC §7.2) at the top while something is dragged: Remove (not for an app from the drawer),
 * App info, Uninstall (only when it can be). The pill under the finger turns into a rounded square in
 * `primaryContainer` (`errorContainer` for Uninstall).
 */
@Composable
fun DropTargetBar(state: DragState, modifier: Modifier = Modifier) {
    val drag = state.drag ?: return
    // A folder: only Remove (its apps stay in the drawer)
    val entry = drag.entry
    val buttons = buildList {
        // Remove takes things off the home screen: nothing from the drawer, its folders included
        if (drag.source != DragSource.DRAWER && drag.source != DragSource.MENU && drag.drawerFolder == null) add(TargetButton.REMOVE)
        // A widget from the picker is about its widget, as one on the home screen: nothing about its app
        if (entry != null && drag.newWidget == null) add(TargetButton.INFO)
        // Not for a pinned shortcut: it would take its whole app
        if (entry?.canUninstall == true && drag.shortcut == null && drag.newWidget == null) add(TargetButton.UNINSTALL)
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (button in buttons) {
            val over = (state.target as? DropTarget.Button)?.button == button
            val error = button == TargetButton.UNINSTALL
            val corner by animateDpAsState(if (over) 16.dp else 24.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "target")
            val container by animateColorAsState(
                when {
                    !over -> MaterialTheme.colorScheme.surfaceContainerHigh
                    error -> MaterialTheme.colorScheme.errorContainer
                    else -> MaterialTheme.colorScheme.primaryContainer
                },
                MaterialTheme.motionScheme.fastEffectsSpec(),
                label = "target",
            )
            val content = when {
                over && error -> MaterialTheme.colorScheme.onErrorContainer
                over -> MaterialTheme.colorScheme.onPrimaryContainer
                error -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurface
            }
            Surface(
                shape = RoundedCornerShape(corner),
                color = container,
                contentColor = content,
                shadowElevation = 1.dp,
                modifier = Modifier.height(48.dp).onGloballyPositioned { state.buttons[button] = it.boundsInWindow() },
            ) {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(button.icon), contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(button.label), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * The dragged icon, drawn over everything in window coordinates (SPEC §7.2, §17). Lifted, it grows from its size
 * where it was taken to 110 % with a static shadow and follows the finger; over a drop target it shrinks to 50 dp.
 * Dropped, it travels to its place and to the size there, and only then does the item show in it.
 */
@Composable
fun DraggedIcon(state: DragState, iconSize: Dp) {
    val drag = state.drag
    val settle = state.settle
    when {
        drag != null -> key(drag) { LiftedIcon(state, drag, iconSize) }
        settle != null -> key(settle) { SettlingIcon(state, settle, iconSize) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LiftedIcon(state: DragState, drag: Drag, iconSize: Dp) {
    // The shadow in the icons' shape (Settings › Icons)
    val iconShape = iconShapePolygon.toShape()
    val iconPx = with(LocalDensity.current) { iconSize.toPx() }
    val overButton = state.target is DropTarget.Button
    val scale = remember { Animatable(drag.startScale) }
    // Over a target it shrinks to 50 dp (a widget by its width); lifted, an icon grows more than a widget
    val width = drag.snapshot?.width?.toFloat() ?: iconPx
    val target = when {
        overButton -> with(LocalDensity.current) { 50.dp.toPx() } / width
        drag.snapshot != null -> WIDGET_LIFTED * state.pageScale
        else -> LIFTED
    }
    val spec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    LaunchedEffect(target) { scale.animateTo(target, spec) }
    Box(
        Modifier.graphicsLayer {
            val s = scale.value
            state.liftScale = s
            // The finger holds the icon where it was taken, scaled with it; read here, not in composition
            val topLeft = state.finger - drag.grab * s
            translationX = topLeft.x
            translationY = topLeft.y
            scaleX = s
            scaleY = s
            transformOrigin = TransformOrigin(0f, 0f)
            // A widget gets no shadow: a provider without a background of its own would show the shadow's outline
            // around nothing, a see-through pane with a rim
            shadowElevation = if (drag.snapshot != null) 0f else 6.dp.toPx()
            shape = iconShape
        },
    ) {
        DraggedVisual(drag.entry, drag.previews, drag.snapshot, drag.shortcut, iconSize)
    }
}

@Composable
private fun DraggedVisual(entry: AppEntry?, previews: List<AppEntry>, snapshot: ImageBitmap?, shortcut: ShortcutEntry?, iconSize: Dp) {
    when {
        shortcut != null -> ShortcutIcon(shortcut, entry, iconSize, Color.Transparent, badge = iconSize * SHORTCUT_BADGE)
        snapshot != null -> {
            val density = LocalDensity.current
            Image(snapshot, contentDescription = null, modifier = Modifier.size(with(density) { snapshot.width.toDp() }, with(density) { snapshot.height.toDp() }))
        }
        entry != null -> AppIcon(entry, iconSize)
        else -> FolderIcon(previews, iconSize)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettlingIcon(state: DragState, settle: Settle, iconSize: Dp) {
    // The shadow in the icons' shape (Settings › Icons)
    val iconShape = iconShapePolygon.toShape()
    val progress = remember { Animatable(0f) }
    val spec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    LaunchedEffect(Unit) {
        progress.animateTo(1f, spec)
        // Arrived: the item shows at its place
        if (state.settle === settle) state.settle = null
    }
    Box(
        Modifier.graphicsLayer {
            val t = progress.value
            val to = settle.to ?: settle.from
            val s = settle.fromScale + (settle.toScale - settle.fromScale) * t
            translationX = settle.from.x + (to.x - settle.from.x) * t
            translationY = settle.from.y + (to.y - settle.from.y) * t
            scaleX = s
            scaleY = s
            transformOrigin = TransformOrigin(0f, 0f)
            alpha = if (settle.to == null) (1f - t).coerceIn(0f, 1f) else 1f
            // The shadow sets down with the icon
            shadowElevation = if (settle.snapshot != null) 0f else 6.dp.toPx() * (1f - t).coerceIn(0f, 1f)
            shape = iconShape
        },
    ) {
        DraggedVisual(settle.entry, settle.previews, settle.snapshot, settle.shortcut, iconSize)
    }
}

/** The lifted icon's scale (SPEC §7.2); a held icon grows to it, so a drag starts at the size the icon has. */
const val LIFTED = 1.1f

/** A pinned shortcut's app badge against the icon (SPEC §4.1: 40 %). */
const val SHORTCUT_BADGE = 0.4f

/** A lifted widget's scale: a large picture grows less than an icon. */
private const val WIDGET_LIFTED = 1.03f

/** Before this, a touch may still be a tap or a swipe: a held icon starts growing only after it (Android's tap timeout). */
private const val TAP_TIMEOUT_MS = 100L

/**
 * A held icon's scale (the owner, 9 Dec 2026): it grows while the finger holds it, reaching [LIFTED] just as the
 * long press is recognized, and shrinks back when let go. The growth is timed by the long press itself (a tween of
 * the long-press time, not a spring): it shows how long is left. [snap] sets it back at once (the icon is lifted
 * and hidden; it shows again at its normal size).
 */
@Stable
class PressScale internal constructor(internal val animatable: Animatable<Float, AnimationVector1D>) {
    val value: Float get() = animatable.value
    var pressed by mutableStateOf(false)
    internal var snapBack = false

    fun snap() {
        snapBack = true
        pressed = false
    }
}

@Composable
fun rememberPressScale(): PressScale {
    val scale = remember { PressScale(Animatable(1f)) }
    val longPress = LocalViewConfiguration.current.longPressTimeoutMillis
    val release = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    LaunchedEffect(scale.pressed) {
        when {
            scale.pressed -> {
                delay(TAP_TIMEOUT_MS)
                scale.animatable.animateTo(LIFTED, tween((longPress - TAP_TIMEOUT_MS).toInt().coerceAtLeast(1), easing = LinearEasing))
            }
            scale.snapBack -> {
                scale.snapBack = false
                scale.animatable.snapTo(1f)
            }
            else -> scale.animatable.animateTo(1f, release)
        }
    }
    return scale
}

/** A window position as an offset for `Modifier.offset { }`. */
fun Offset.round() = IntOffset(x.roundToInt(), y.roundToInt())

/**
 * A touch in a window over the home screen (a menu, a sheet) that becomes a drag on the home screen (SPEC §10.1,
 * §11.1): held for the long-press time without moving, it is the launcher's ([onLift]: the window hides, it stays for
 * the gesture's sake); a move past the touch slop starts the drag [onStart] gives, with where the finger went down and
 * where it is in the home screen's window, and the node's bounds there. The touch reaches the window's own items
 * until then (a tap still taps).
 */
@Composable
fun Modifier.holdToDrag(key: Any, onLift: () -> Unit, onStart: (press: Offset, finger: Offset, bounds: Rect) -> Drag?, onEnd: () -> Unit): Modifier {
    val view = LocalView.current
    val dragging = LocalDragController.current
    val lift by rememberUpdatedState(onLift)
    val start by rememberUpdatedState(onStart)
    val end by rememberUpdatedState(onEnd)
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // Through the screen: this window and the home screen's needn't share an origin
    fun home(local: Offset): Offset = (coordinates[0]?.takeIf { it.isAttached }?.localToScreen(local) ?: local) - dragging.windowOrigin()
    return this
        .onGloballyPositioned { coordinates[0] = it }
        .pointerInput(key) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    var gone = false
                    while (!gone) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                        gone = change == null || !change.pressed || change.isConsumed ||
                            (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                    }
                    true
                }
                if (released != null) return@awaitEachGesture
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                // Lifted at once, from where it is (owner, 9 Dec 2026: nothing may vanish before the finger moves): the
                // drag starts at the press while the window fades out
                val pressed = home(down.position)
                val node = coordinates[0]?.takeIf { it.isAttached }
                val drag = node?.let { start(pressed, pressed, Rect(home(Offset.Zero), androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat()))) }
                if (drag == null) {
                    end()
                    return@awaitEachGesture
                }
                lift()
                dragging.start(drag, pressed)
                var moved = false
                var finished = false
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        // The system took the touch (screen off, a system gesture): its up comes consumed – a cancel, not a drop
                        if (!change.pressed && change.isConsumed) break
                        // The window's items get nothing more: no tap after the hold
                        change.consume()
                        if (change.changedToUpIgnoreConsumed()) {
                            // Let go without moving: nothing is placed (it goes back)
                            finished = moved
                            if (moved) dragging.drop()
                            break
                        }
                        // Measured on the screen: the window's content may move under a still finger
                        if (!moved && (home(change.position) - pressed).getDistance() > viewConfiguration.touchSlop) moved = true
                        dragging.move(home(change.position))
                    }
                } finally {
                    if (!finished) dragging.cancel()
                    end()
                }
            }
        }
}
