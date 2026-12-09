package sh.hnet.launcher.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import sh.hnet.launcher.IconShape
import sh.hnet.launcher.LauncherApplication
import androidx.compose.runtime.staticCompositionLocalOf
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.Profile
import sh.hnet.launcher.apps.ShortcutEntry
import sh.hnet.launcher.icons.IconCache

/** The icon shape chosen in Settings › Icons, for every icon, folder and halo (SPEC §4.2); provided by each activity. */
val LocalIconShape = staticCompositionLocalOf { IconShape.CIRCLE }

/** A shape's polygon (M3 Expressive's `MaterialShapes`). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
val IconShape.polygon: RoundedPolygon
    get() = when (this) {
        IconShape.CIRCLE -> MaterialShapes.Circle
        IconShape.PIXEL_CIRCLE -> MaterialShapes.PixelCircle
        IconShape.SQUARE -> MaterialShapes.Square
        IconShape.SLANTED -> MaterialShapes.Slanted
    }

/** The polygon of the shape in use. */
val iconShapePolygon: RoundedPolygon
    @Composable get() = LocalIconShape.current.polygon

@Composable
private fun iconCache(): IconCache = (LocalContext.current.applicationContext as LauncherApplication).icons

/**
 * An app's icon in the launcher's shape, over its shadow (SPEC §4.2). Until the icon is loaded, the shape stands
 * in `surfaceContainerHigh`, so nothing jumps when it arrives.
 */
@Composable
fun AppIcon(entry: AppEntry, size: Dp, modifier: Modifier = Modifier) {
    val icons = iconCache()
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    val bitmap by produceState(icons.peek(entry, sizePx), entry.key, entry.stamp, sizePx) {
        value = icons.load(entry, sizePx)
    }
    val badge = remember(entry.user, sizePx) { if (entry.key.profile == Profile.MAIN) null else icons.profileBadge(entry.user, sizePx) }
    Box(modifier.size(size)) {
        ShapedIcon(bitmap, size, sizePx)
        // The work profile's badge stands over the icon, outside its shape (the shape would cut it)
        badge?.let { Image(it, contentDescription = null, modifier = Modifier.matchParentSize()) }
    }
}

/**
 * A shortcut's icon in the launcher's shape, with its app's icon as a badge at the bottom end, ringed in [ringColor]
 * (the row's color) (SPEC §9.4). A shortcut without an icon of its own shows its app's icon, without the badge.
 */
@Composable
fun ShortcutIcon(entry: ShortcutEntry, app: AppEntry?, size: Dp, ringColor: Color, modifier: Modifier = Modifier, showBadge: Boolean = true, badge: Dp = BADGE) {
    val icons = iconCache()
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    // Loaded or not, and the shortcut's own icon (null when it has none)
    val own by produceState(icons.peek(entry, sizePx).let { (it != null) to it }, entry.key, entry.info.lastChangedTimestamp, sizePx) {
        value = true to icons.load(entry, sizePx)
    }
    val (loaded, bitmap) = own
    Box(modifier.size(size)) {
        if (loaded && bitmap == null && app != null) {
            AppIcon(app, size)
        } else {
            ShapedIcon(bitmap, size, sizePx)
            if (app != null && showBadge) {
                Box(
                    Modifier.align(Alignment.BottomEnd).size(badge + 4.dp).clip(CircleShape).background(ringColor),
                    contentAlignment = Alignment.Center,
                ) {
                    AppIcon(app, badge)
                }
            }
        }
    }
}

private val BADGE = 18.dp

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShapedIcon(bitmap: ImageBitmap?, size: Dp, sizePx: Int, modifier: Modifier = Modifier) {
    val icons = iconCache()
    val polygon = iconShapePolygon
    val shape = polygon.toShape()
    val shadow = remember(polygon, sizePx) { icons.shadow(polygon, sizePx) }
    Box(
        modifier
            .size(size)
            .drawBehind { drawImage(shadow.image, topLeft = Offset(-shadow.padding.toFloat(), -shadow.padding.toFloat())) },
    ) {
        if (bitmap != null) {
            Image(bitmap, contentDescription = null, modifier = Modifier.matchParentSize().clip(shape))
        } else {
            Box(Modifier.matchParentSize().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh))
        }
    }
}

/** The previews' margin and gap in a folder's icon, as fractions of its size (SPEC §8.2). */
private const val FOLDER_MARGIN = 0.13f
private const val FOLDER_GAP = 0.05f

/**
 * A folder's icon (SPEC §8.2): the launcher's shape in `surfaceContainerHigh` over the icons' shadow, with up to four
 * of its apps as previews in a 2 × 2 grid, in the folder's order. Opaque, so it reads on any wallpaper.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FolderIcon(previews: List<AppEntry>, size: Dp, modifier: Modifier = Modifier) {
    val icons = iconCache()
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    val polygon = iconShapePolygon
    val shape = polygon.toShape()
    val shadow = remember(polygon, sizePx) { icons.shadow(polygon, sizePx) }
    val margin = size * FOLDER_MARGIN
    val gap = size * FOLDER_GAP
    val preview = (size - margin * 2 - gap) / 2
    Box(
        modifier
            .size(size)
            .drawBehind { drawImage(shadow.image, topLeft = Offset(-shadow.padding.toFloat(), -shadow.padding.toFloat())) }
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        previews.take(4).forEachIndexed { index, entry ->
            AppIcon(
                entry,
                preview,
                Modifier.offset(margin + (preview + gap) * (index % 2), margin + (preview + gap) * (index / 2)),
            )
        }
    }
}
