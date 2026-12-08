@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package sh.hnet.launcher.ui.home

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import sh.hnet.launcher.ui.components.rememberMenuState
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
import kotlin.math.roundToInt
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.AppKey
import sh.hnet.launcher.apps.ShortcutEntry
import sh.hnet.launcher.layout.AppItem
import sh.hnet.launcher.layout.Grid
import sh.hnet.launcher.layout.Item
import sh.hnet.launcher.layout.Page
import sh.hnet.launcher.ui.components.AppIcon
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

/** The gap between an icon and its label (SPEC §4.3). */
private val LABEL_GAP = 6.dp

/**
 * The pages (SPEC §4.1): a pager of the grid's pages, each a [Grid] of cells where items stand by their cell
 * position. A long press on an empty place opens the empty-space menu at the finger.
 */
@Composable
fun Pages(
    grid: Grid,
    pager: PagerState,
    iconSize: Dp,
    apps: (AppKey) -> AppEntry?,
    onOpen: (AppEntry, Rect) -> Unit,
    onWallpaper: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HorizontalPager(pager, modifier, key = { it }) { index ->
        val page = grid.pages.getOrNull(index) ?: Page()
        PageCells(grid, page, iconSize, apps, onOpen, onWallpaper, onSettings)
    }
}

@Composable
private fun PageCells(
    grid: Grid,
    page: Page,
    iconSize: Dp,
    apps: (AppKey) -> AppEntry?,
    onOpen: (AppEntry, Rect) -> Unit,
    onWallpaper: () -> Unit,
    onSettings: () -> Unit,
) {
    var menuAt by remember { mutableStateOf(Offset.Zero) }
    var menu by rememberMenuState()
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
            .pointerInput(Unit) {
                detectTapGestures(onLongPress = {
                    menuAt = it
                    menu = true
                })
            },
    ) {
        val cellWidth = maxWidth / grid.columns
        val cellHeight = maxHeight / grid.rows
        for (placed in page.items) {
            // Keyed: an icon's state (its open menu) stays with it when another one goes
            key(placed.item.id) {
                Box(
                    Modifier
                        .offset(cellWidth * placed.x, cellHeight * placed.y)
                        .size(cellWidth * placed.spanX, cellHeight * placed.spanY),
                    contentAlignment = Alignment.Center,
                ) {
                    // The label is the cell's width less 8 dp (SPEC §4.3)
                    HomeItem(placed.item, iconSize, labelWidth = cellWidth - 8.dp, apps, onOpen)
                }
            }
        }
        if (menu) {
            Box(Modifier.offset { IntOffset(menuAt.x.roundToInt(), menuAt.y.roundToInt()) }.size(1.dp)) {
                EmptySpaceMenu(onDismiss = { menu = false }, onWallpaper = onWallpaper, onSettings = onSettings)
            }
        }
    }
}

/** One item on a page or in the dock. Folders (2c), pinned shortcuts (2b) and widgets (stage 3) come with their parts. */
@Composable
private fun HomeItem(item: Item, iconSize: Dp, labelWidth: Dp?, apps: (AppKey) -> AppEntry?, onOpen: (AppEntry, Rect) -> Unit) {
    when (item) {
        is AppItem -> apps(item.app)?.let { HomeIcon(item.id, it, iconSize, labelWidth, onOpen) }
        else -> Unit
    }
}

/**
 * An app on the home screen (SPEC §4.2–4.3): its icon, and under it in the pages its label in one line in the
 * wallpaper's colors. A tap opens it; a long press, its menu with Remove (SPEC §10.1).
 */
@Composable
private fun HomeIcon(itemId: Long, entry: AppEntry, iconSize: Dp, labelWidth: Dp?, onOpen: (AppEntry, Rect) -> Unit) {
    val actions = LocalAppActions.current
    val text = LocalWallpaperText.current
    val density = LocalDensity.current.density
    var bounds by remember { mutableStateOf(Rect.Zero) }
    var menu by rememberMenuState()
    var shortcuts by remember { mutableStateOf(emptyList<ShortcutEntry>()) }
    if (menu) {
        LaunchedEffect(entry.key, entry.stamp) { shortcuts = actions.menuShortcuts(entry) }
    }
    Column(
        Modifier
            .combinedClickable(onClick = { onOpen(entry, bounds) }, onLongClick = { menu = true })
            .semantics { contentDescription = entry.label },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIcon(entry, iconSize, Modifier.onGloballyPositioned { bounds = it.boundsInWindow() })
        if (labelWidth != null) {
            Spacer(Modifier.height(LABEL_GAP))
            Text(
                entry.label,
                style = text.style(MaterialTheme.typography.bodySmall, density),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(labelWidth),
            )
        }
        AppMenu(
            expanded = menu,
            entry = entry,
            shortcuts = shortcuts,
            bounds = bounds,
            onDismiss = { menu = false },
            onRemove = { actions.removeFromHome(itemId, entry.label) },
        )
    }
}

/**
 * The dock (SPEC §5): its items in order, each in an equal slot of the width – three icons are three slots, not five
 * with gaps. No labels, no background.
 */
@Composable
fun Dock(items: List<Item>, iconSize: Dp, apps: (AppKey) -> AppEntry?, onOpen: (AppEntry, Rect) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 12.dp).height(iconSize)) {
        items.forEach { item ->
            key(item.id) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    HomeItem(item, iconSize, labelWidth = null, apps, onOpen)
                }
            }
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

/** The menu of a long press on an empty place (SPEC §7.3): Wallpaper, Settings. Widgets and Edit home screen come with their parts. */
@Composable
private fun EmptySpaceMenu(onDismiss: () -> Unit, onWallpaper: () -> Unit, onSettings: () -> Unit) {
    DropdownMenuPopup(expanded = true, onDismissRequest = onDismiss) {
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 2)) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_wallpaper)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_wallpaper), contentDescription = null, modifier = Modifier.size(24.dp)) },
                shape = MenuDefaults.itemShape(0, 1).shape,
                onClick = {
                    onDismiss()
                    onWallpaper()
                },
            )
        }
        Spacer(Modifier.height(MenuDefaults.GroupSpacing))
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(1, 2)) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.title_settings)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_settings), contentDescription = null, modifier = Modifier.size(24.dp)) },
                shape = MenuDefaults.itemShape(0, 1).shape,
                onClick = {
                    onDismiss()
                    onSettings()
                },
            )
        }
    }
}
