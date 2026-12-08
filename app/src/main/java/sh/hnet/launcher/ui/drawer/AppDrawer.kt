package sh.hnet.launcher.ui.drawer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.DrawerOrder
import sh.hnet.launcher.ui.components.AppIcon

/** The drawer's grid cell height (SPEC §6.3: icon, 6 dp, label). */
private val CELL_HEIGHT = 92.dp
private val SIDE_MARGIN = 12.dp

/** The home screen's column count until the grid becomes a setting (stage 2): 4 up to 411 dp, 5 from 412 dp (SPEC §4.1). */
fun defaultColumns(width: Dp): Int = if (width >= 412.dp) 5 else 4

/**
 * The drawer sheet's content (SPEC §6.2–6.4): the handle, "Recently opened" and every app of the profile A–Ż with
 * the fast scroller. The sheet follows [drawer]; a drag on the handle, or down from the list's top, moves it.
 * [onOpen] launches an app from its icon's bounds in the window.
 */
@Composable
fun AppDrawer(
    drawer: DrawerState,
    apps: List<AppEntry>,
    recent: List<AppEntry>,
    flingPx: Float,
    onOpen: (AppEntry, Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val order = remember(locale) { DrawerOrder(locale) }
    val sorted = remember(apps, order) { order.sorted(apps, label = { it.label }, tieBreak = { it.key.component }) }
    val sections = remember(sorted, order) { sorted.map { order.section(it.label) } }
    val gridState = rememberLazyGridState()
    var highlightedLetter by remember { mutableStateOf<String?>(null) }

    val dragState = rememberDraggableState { drawer.dragBy(it) }
    // Down from the list's top moves the sheet; a fling closes it only when the sheet already moved
    val sheetScroll = remember(drawer) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y < 0 && drawer.progress < 1f) {
                    drawer.dragBy(available.y)
                    return available
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0) {
                    drawer.dragBy(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (drawer.progress < 1f) {
                    drawer.settle(available.y, flingPx)
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns = defaultColumns(maxWidth)
        val cellWidth = (maxWidth - SIDE_MARGIN * 2) / columns
        val iconSize = min(56.dp, cellWidth - 12.dp)
        val firstApp = if (recent.isEmpty()) 0 else 2
        val letters = remember(sections, firstApp) {
            sections.mapIndexedNotNull { i, letter -> if (i == 0 || sections[i - 1] != letter) LetterStart(letter, firstApp + i) else null }
        }
        val highlightedKey = highlightedLetter?.let { letter -> sorted.getOrNull(sections.indexOf(letter))?.key }

        Column(Modifier.fillMaxSize()) {
            // The handle: dragging it moves the sheet
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .draggable(dragState, Orientation.Vertical, onDragStopped = { drawer.settle(it, flingPx) }),
                contentAlignment = Alignment.TopCenter,
            ) {
                Box(Modifier.padding(top = 10.dp).size(32.dp, 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant))
            }
            Box(Modifier.weight(1f)) {
                val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = gridState,
                    contentPadding = PaddingValues(start = SIDE_MARGIN, end = SIDE_MARGIN, bottom = bottom + 16.dp),
                    modifier = Modifier.fillMaxSize().nestedScroll(sheetScroll),
                ) {
                    if (recent.isNotEmpty()) {
                        item(key = "recent_header", span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                stringResource(R.string.label_recent),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 28.dp - SIDE_MARGIN, top = 8.dp, bottom = 4.dp),
                            )
                        }
                        // One row, exactly the grid's cells, so the list below starts on a row of its own
                        item(key = "recent_row", span = { GridItemSpan(maxLineSpan) }) {
                            Row {
                                recent.forEach { entry ->
                                    // Keyed: after the row reorders, a cell never shows the previous app's icon
                                    key(entry.key) {
                                        AppCell(entry, iconSize, highlighted = false, onOpen = onOpen, modifier = Modifier.width(cellWidth))
                                    }
                                }
                            }
                        }
                    }
                    items(sorted, key = { "app:" + it.key.component + ":" + it.key.profile }) { entry ->
                        AppCell(entry, iconSize, highlighted = entry.key == highlightedKey, onOpen = onOpen)
                    }
                }
                LetterScroller(
                    state = gridState,
                    letters = letters,
                    itemCount = firstApp + sorted.size,
                    onLetter = { highlightedLetter = it },
                    modifier = Modifier.align(Alignment.TopEnd).padding(bottom = bottom),
                )
            }
        }
    }
}

/** One app in the drawer: icon, 6 dp, its label in one line (SPEC §6.3); [highlighted] grows the icon to 115 % (fast scroller). */
@Composable
private fun AppCell(entry: AppEntry, iconSize: Dp, highlighted: Boolean, onOpen: (AppEntry, Rect) -> Unit, modifier: Modifier = Modifier) {
    var iconBounds by remember { mutableStateOf(Rect.Zero) }
    val scale by animateFloatAsState(if (highlighted) 1.15f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "letter")
    Column(
        modifier
            .height(CELL_HEIGHT)
            .clip(RoundedCornerShape(20.dp))
            .clickable { onOpen(entry, iconBounds) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AppIcon(
            entry,
            iconSize,
            Modifier
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .onGloballyPositioned { iconBounds = it.boundsInWindow() },
        )
        Spacer(Modifier.height(6.dp))
        Text(
            entry.label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        )
    }
}
