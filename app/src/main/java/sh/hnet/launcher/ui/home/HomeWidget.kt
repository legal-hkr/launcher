package sh.hnet.launcher.ui.home

import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.os.Bundle
import android.util.SizeF
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import android.graphics.Bitmap
import android.graphics.Picture
import android.os.Handler
import androidx.core.graphics.createBitmap
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import sh.hnet.launcher.LauncherApplication
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.layout.WidgetItem
import sh.hnet.launcher.ui.components.AppIcon
import sh.hnet.launcher.widgets.LauncherWidgetView
import sh.hnet.launcher.widgets.Span
import sh.hnet.launcher.widgets.WidgetSetupActivity
import sh.hnet.launcher.widgets.Widgets

/**
 * A widget on a page (SPEC §11.4): the provider's own view filling its cells, sized for the provider in dp.
 * Not shown while it is being added. When it can't show (its view failed, or its provider is gone while the app
 * stays) the launcher's frame instead: the app's icon and a line, a tap makes the view again. A long press and a move
 * drag it as any item (SPEC §7.2); taps and scrolls go to the widget itself.
 */
@Composable
fun HomeWidget(item: WidgetItem, page: Int, x: Int, y: Int, width: Dp, height: Dp, span: Span, editing: Boolean) {
    val appWidgetId = item.appWidgetId
    if (!item.ready) return
    val app = LocalContext.current.applicationContext as LauncherApplication
    // Made again by a tap on the failed frame
    var generation by remember { mutableIntStateOf(0) }
    var view by remember { mutableStateOf<LauncherWidgetView?>(null) }
    // Asked again when the apps change: loaded after the layout, or the provider's app updated
    val appList by app.apps.apps.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val info = remember(appWidgetId, generation, appList) { appWidgetId?.let(app.widgets::info) }
    // A restored widget (SPEC §11.4): its provider, when its app is here and still offers it
    val provider = remember(item.provider, item.profile, appList, appWidgetId) {
        if (appWidgetId != null) null
        else app.widgets.providers(appList.users.filterKeys { it == item.profile }).firstOrNull { it.info.provider.flattenToString() == item.provider }
    }
    val owner = remember(item.packageName, item.profile, appList) {
        appList.of(item.profile).firstOrNull { it.key.packageName == item.packageName }
    }
    val plate = MaterialTheme.colorScheme.surfaceContainerHighest.toArgb()
    val label = remember(info, provider) { (info ?: provider?.info)?.loadLabel(app.packageManager) ?: owner?.label.orEmpty() }
    val failed = appWidgetId == null || info == null || view?.failed == true
    val frame = LocalWidgetFrame.current
    // The widget as the screen shows it, copied at the long press: the drag's picture (SPEC §7.2)
    val activity = LocalActivity.current
    val copied = remember { arrayOfNulls<ImageBitmap>(1) }
    val inner = (width - Widgets.PADDING_DP.dp * 2).coerceAtLeast(0.dp)
    val innerHeight = (height - Widgets.PADDING_DP.dp * 2).coerceAtLeast(0.dp)
    Box(
        Modifier
            .size(width, height)
            .padding(Widgets.PADDING_DP.dp)
            .widgetGestures(
                key = item.id,
                onLifted = { bounds ->
                    // Held without moving: the resize frame and the menu (SPEC §10.4), not in edit mode; a move then drags
                    if (!failed && !editing) frame.open(item, page, x, y, span.x, span.y)
                    copied[0] = null
                    val shown = view?.takeIf { !failed && it.isLaidOut && it.width > 0 && it.height > 0 }
                    val window = activity?.window
                    if (shown != null && window != null) copyFromScreen(window, bounds, shown.width, shown.height) { copied[0] = it }
                },
                framed = { !editing && frame.widget?.id == item.id },
                onFramedTap = { frame.close() },
                onDragStart = { bounds, press, finger ->
                    frame.close()
                    val shown = view?.takeIf { !failed && it.isLaidOut && it.width > 0 && it.height > 0 }
                    // The screen's copy from the long press while the widget still has that size (not ready yet only when
                    // the finger moved off at once); otherwise drawn anew (a copy now would hold the frame's handles)
                    // A failed widget: a plate of its natural size (as a widget's own picture), held where the finger
                    // holds it and landing as a widget
                    val plateWidth = with(density) { inner.roundToPx() }
                    val plateHeight = with(density) { innerHeight.roundToPx() }
                    val snapshot = shown?.let { view -> copied[0]?.takeIf { it.width == view.width && it.height == view.height } ?: snapshotOf(view) }
                        ?: platePicture(plateWidth, plateHeight, plate)
                    // The picture's natural size against its size on screen (edit mode draws pages at 80 %)
                    val natural = shown?.width?.toFloat() ?: plateWidth.toFloat()
                    val scale = if (bounds.width > 0f) natural / bounds.width else 1f
                    Drag(
                        item = item,
                        entry = null,
                        source = DragSource.PAGE,
                        grab = (press - bounds.topLeft) * scale,
                        startScale = 1f / scale,
                        origin = bounds.topLeft,
                        originPage = page,
                        snapshot = snapshot,
                        span = span,
                        label = label,
                    ) to finger
                },
            ),
    ) {
        if (appWidgetId == null) {
            val context = LocalContext.current
            PlaceholderWidget(owner, label.ifEmpty { item.packageName }, onAdd = provider?.let { found ->
                {
                    app.home.addPlaceholder(item.id)?.let { newId ->
                        val (cellWidth, cellHeight) = app.home.cells
                        context.startActivity(WidgetSetupActivity.intent(context, item.id, newId, found, app.widgets.sizeOptions(span, cellWidth, cellHeight)))
                    }
                }
            })
        } else if (failed) {
            FailedWidget(owner, onReload = {
                view = null
                generation++
            })
        } else {
            key(generation) {
                AndroidView(
                    factory = { context ->
                        (app.widgets.host.createView(context, appWidgetId, info) as LauncherWidgetView).also { view = it }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
    // The provider lays out for the size it gets, in dp (LOGIKA §16); again when the grid changes it
    // While its frame's handle moves the widget only snaps on screen: the provider learns the size on release (SPEC §11.5)
    val current = view
    val resizing = frame.resizes(item.id)
    LaunchedEffect(current, inner, innerHeight, resizing) {
        if (!resizing) current?.updateAppWidgetSize(Bundle(), listOf(SizeF(inner.value, innerHeight.value)))
    }
}

/**
 * A widget restored from a backup (SPEC §11.4, §15.6): the failed frame's look, the app's icon, the widget's name and
 * Add – or, while its app (or the widget) isn't there, a line saying it waits.
 */
@Composable
private fun PlaceholderWidget(owner: AppEntry?, label: String, onAdd: (() -> Unit)?) {
    // Inset from its cells, so placeholders side by side keep their own edges
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .padding(PLACEHOLDER_INSET)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        // One cell wide: the app's icon and a "+" button; low: the name and Add, the icon goes first
        val narrow = maxWidth < 120.dp
        val roomy = maxHeight >= 160.dp
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (owner != null && (roomy || narrow)) {
                AppIcon(owner, 40.dp)
                Spacer(Modifier.height(8.dp))
            }
            if (!narrow || owner == null) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = if (roomy) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onAdd != null) {
                Spacer(Modifier.height(8.dp))
                if (narrow) {
                    FilledTonalIconButton(onClick = onAdd) {
                        Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.button_add))
                    }
                } else {
                    FilledTonalButton(onClick = onAdd, modifier = Modifier.height(40.dp)) { Text(stringResource(R.string.button_add), maxLines = 1) }
                }
            } else if (!narrow) {
                Text(
                    stringResource(R.string.msg_widget_waits_for_app),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** How far a placeholder stays inside its cells. */
private val PLACEHOLDER_INSET = 4.dp

/** The frame of a widget that can't show (SPEC §11.4): `surfaceContainer`, 24 dp corners, the app's icon and two lines. */
@Composable
private fun FailedWidget(owner: AppEntry?, onReload: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onReload)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (owner != null) {
            AppIcon(owner, 40.dp)
            Spacer(Modifier.height(8.dp))
        }
        Text(
            stringResource(R.string.msg_widget_failed, owner?.label.orEmpty()),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.msg_tap_to_reload),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * A widget's touch (LOGIKA §11, §15): it goes to the widget's view (taps, its own scrolling) and to the pages
 * (swipes) as usual; held for the long-press time without moving, it is the launcher's – the view gets a cancel and a
 * move beyond the touch slop drags the widget ([onDragStart] gives the drag from the widget's bounds in the window,
 * where the finger went down and where it is). Seen first (the initial pass), without consuming until then.
 */
@Composable
private fun Modifier.widgetGestures(
    key: Any,
    onLifted: (bounds: androidx.compose.ui.geometry.Rect) -> Unit,
    onDragStart: (bounds: androidx.compose.ui.geometry.Rect, press: Offset, finger: Offset) -> Pair<Drag, Offset>,
    /** Whether its resize frame shows: then a touch is the launcher's at once – a move drags, a tap ends the frame. */
    framed: () -> Boolean,
    onFramedTap: () -> Unit,
): Modifier {
    val view = LocalView.current
    val dragging = LocalDragController.current
    val lifted by rememberUpdatedState(onLifted)
    val start by rememberUpdatedState(onDragStart)
    val isFramed by rememberUpdatedState(framed)
    val framedTap by rememberUpdatedState(onFramedTap)
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    fun window(local: Offset): Offset = coordinates[0]?.takeIf { it.isAttached }?.localToWindow(local) ?: local
    return this
        .onGloballyPositioned { coordinates[0] = it }
        .pointerInput(key) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val framedNow = isFramed()
                // The frame shows: the widget's view gets nothing
                if (framedNow) down.consume()
                // Until the long-press time: lifted, moved away or taken by the pages, it stays the widget's
                val released = if (framedNow) null else withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    var gone = false
                    while (!gone) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                        gone = change == null || !change.pressed || change.isConsumed ||
                            (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                    }
                    true
                }
                if (released != null) return@awaitEachGesture
                if (!framedNow) {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    coordinates[0]?.takeIf { it.isAttached }?.boundsInWindow()?.let(lifted)
                }
                var started = false
                var finished = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        // The system took the touch (screen off, a system gesture): its up comes consumed – a cancel, not a drop
                        if (!change.pressed && change.isConsumed) break
                        // From here the touch is the launcher's: the widget's view gets a cancel
                        change.consume()
                        if (change.changedToUpIgnoreConsumed()) {
                            finished = true
                            if (started) dragging.drop() else if (framedNow) framedTap()
                            break
                        }
                        if (!started && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                            val bounds = coordinates[0]?.takeIf { it.isAttached }?.boundsInWindow() ?: break
                            val (drag, finger) = start(bounds, window(down.position), window(change.position))
                            dragging.start(drag, finger)
                            started = true
                        }
                        if (started) dragging.move(window(change.position))
                    }
                } finally {
                    if (started && !finished) dragging.cancel()
                }
            }
        }
}

/**
 * The widget's picture for the drag: recorded into a `Picture`, which takes hardware bitmaps a software canvas would
 * refuse; null when even that fails (the drag then shows the app's icon).
 */
internal fun snapshotOf(view: android.view.View): ImageBitmap? = try {
    val picture = Picture()
    val canvas = picture.beginRecording(view.width, view.height)
    view.draw(canvas)
    picture.endRecording()
    Bitmap.createBitmap(picture).asImageBitmap()
} catch (_: RuntimeException) {
    null
}

/**
 * The widget's pixels on screen in [bounds] (window coordinates), at its own size [width] × [height]: exactly what is
 * shown, whatever the provider draws with (lists, hardware bitmaps). [onCopied] gets it on the main thread.
 */
private fun copyFromScreen(window: android.view.Window, bounds: androidx.compose.ui.geometry.Rect, width: Int, height: Int, onCopied: (ImageBitmap) -> Unit) {
    val bitmap = createBitmap(width, height)
    val source = android.graphics.Rect(bounds.left.toInt(), bounds.top.toInt(), bounds.right.toInt(), bounds.bottom.toInt())
    if (source.isEmpty) return
    try {
        PixelCopy.request(window, source, bitmap, { result -> if (result == PixelCopy.SUCCESS) onCopied(bitmap.asImageBitmap()) }, Handler(Looper.getMainLooper()))
    } catch (_: IllegalArgumentException) {
        // The window has no surface yet (or no longer): the picture is drawn anew at the drag
    }
}
