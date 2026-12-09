package sh.hnet.launcher.ui.components

import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.res.colorResource
import androidx.compose.runtime.Immutable
import android.os.UserHandle
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.graphics.ColorFilter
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
import androidx.compose.runtime.key
import androidx.compose.animation.core.animateFloatAsState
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
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.PI
import androidx.compose.ui.unit.IntOffset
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

/**
 * Whether app icons here are themed (SPEC §4.2, Settings › Icons): the home screen provides its setting (with what is
 * opened from it: the widget picker, the pin sheet), the drawer its own (owner, 9 Dec 2026: themed on the home screen
 * only, or in the drawer too); off in Settings' lists.
 */
val LocalThemedIcons = staticCompositionLocalOf { false }

/** The drawer's choice (its sheet, search and folders), provided with [LocalThemedIcons] by the home screen. */
val LocalDrawerThemedIcons = staticCompositionLocalOf { false }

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
fun AppIcon(entry: AppEntry, size: Dp, modifier: Modifier = Modifier, dot: Boolean = false) {
    val icons = iconCache()
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    val badge = remember(entry.user, sizePx) { if (entry.key.profile == Profile.MAIN) null else icons.profileBadge(entry.user, sizePx) }
    val themed = LocalThemedIcons.current
    // Themed: the app's monochrome layer first, when it has one (null while being read: the colored icon isn't shown
    // first); the colored icon is read only when it's drawn
    val monochrome = if (themed) {
        produceState(icons.peekMonochrome(entry, sizePx), entry.key, entry.stamp, sizePx) {
            value = icons.loadMonochrome(entry, sizePx)
        }.value
    } else {
        null
    }
    val bitmap = if (!themed || monochrome?.isPresent == false) {
        produceState(icons.peek(entry, sizePx), entry.key, entry.stamp, sizePx) {
            value = icons.load(entry, sizePx)
        }.value
    } else {
        null
    }
    Box(modifier.size(size)) {
        when {
            !themed -> ShapedIcon(bitmap, size, sizePx)
            monochrome == null -> ShapedIcon(null, size, sizePx)
            monochrome.isPresent -> ThemedIcon(monochrome.get(), size, sizePx)
            else -> ShapedIcon(bitmap, size, sizePx)
        }
        // The work profile's badge stands over the icon, outside its shape (the shape would cut it)
        badge?.let { Image(it, contentDescription = null, modifier = Modifier.matchParentSize()) }
        NotificationDot(dot, size, ring = !(themed && monochrome?.isPresent == true))
    }
}

/**
 * The dot's color as Launcher3's (`notification_dot_color_*`, measured on the system's launcher, owner, 9 Dec 2026):
 * the tertiary accent – in the dark its light tone (`system_accent3_100`), in the light its dark tone brought up to
 * 70 % lightness (Launcher3's `DotRenderer` lifts darker colors there, for the dark ring around icons).
 */
@Composable
private fun dotColor(): Color {
    val dark = isSystemInDarkTheme()
    val base = colorResource(if (dark) android.R.color.system_accent3_100 else android.R.color.system_accent3_600)
    return remember(base) {
        val argb = base.toArgb()
        if (ColorUtils.calculateLuminance(argb) >= DOT_LIGHTNESS) {
            base
        } else {
            val lab = DoubleArray(3)
            ColorUtils.colorToLAB(argb, lab)
            Color(ColorUtils.LABToColor(100.0 * DOT_LIGHTNESS, lab[1], lab[2]))
        }
    }
}

private const val DOT_LIGHTNESS = 0.70

private const val DOT_FILL = 0.225f
private const val DOT_RING = 0.014f
private const val DIAGONAL = 0.70710677f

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

/**
 * A themed icon (SPEC §4.2): the app's monochrome layer in the system launcher's tone (accent 1 at 700, 200 in the
 * dark) on `surfaceContainerHigh`, the home screen's search field's color (owner, 9 Dec 2026: the SPEC's
 * `onPrimaryContainer` on `primaryContainer` came out inverted under the system's monochrome style, whose containers
 * are light in the dark theme and dark in the light one), in the launcher's shape, over the icons' shadow.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThemedIcon(monochrome: ImageBitmap, size: Dp, sizePx: Int) {
    val icons = iconCache()
    val polygon = iconShapePolygon
    val shape = polygon.toShape()
    // The icons' shadow as every icon (owner, 9 Dec 2026, over SPEC §4.2: themed icons in folders looked flat beside
    // the drawer's)
    val shadow = remember(polygon, sizePx) { icons.shadow(polygon, sizePx) }
    // The system launcher's own tones (iconloaderlib's themed_icon_color): softer than the theme's primary, which
    // Android 16 and later make more saturated (owner, 9 Dec 2026: too much for the eyes at high contrast)
    val tint = colorResource(if (isSystemInDarkTheme()) android.R.color.system_accent1_200 else android.R.color.system_accent1_700)
    Box(
        Modifier
            .size(size)
            .drawBehind { drawImage(shadow.image, topLeft = Offset(-shadow.padding.toFloat(), -shadow.padding.toFloat())) }
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Image(monochrome, contentDescription = null, colorFilter = ColorFilter.tint(tint), modifier = Modifier.matchParentSize())
    }
}

/**
 * The apps with a dot (SPEC §12), by package and user: equal to the last value while the same apps have
 * notifications, so a new notification of an app that has a dot already recomposes nothing.
 */
@Immutable
data class NotificationDots(private val apps: Set<Pair<String, UserHandle>> = emptySet()) {
    fun has(entry: AppEntry): Boolean = (entry.key.packageName to entry.user) in apps

    fun any(entries: List<AppEntry>): Boolean = entries.any(::has)
}

/** Provided by the home screen; none elsewhere. */
val LocalNotificationDots = compositionLocalOf { NotificationDots() }

/**
 * A notification dot, as the system's launcher draws it (owner's screenshots, 9 Dec 2026, over SPEC §4.6): [dotColor],
 * 22.5 % of the icon across, its middle on the icon's circle at the top end (45°); no count. On a colored icon a thin
 * white ring (1.4 % of the icon, outside the color, as the system's in both themes) sets it apart; a themed one needs none, its color filling the
 * same size (owner, 9 Dec 2026). Grows in and out (`fastSpatial`).
 */
@Composable
private fun BoxScope.NotificationDot(visible: Boolean, iconSize: Dp, ring: Boolean) {
    val scale by animateFloatAsState(if (visible) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "dot")
    if (scale <= 0f) return
    // The same size with or without the ring: without it, the color takes the ring's place too
    val dot = iconSize * (DOT_FILL + DOT_RING * 2)
    val fill = if (ring) iconSize * DOT_FILL else dot
    // The middle on the circle at 45°: (0.5 + 0.5 cos 45°, 0.5 − 0.5 sin 45°) of the icon
    val middle = 0.5f + 0.5f * DIAGONAL
    val color = dotColor()
    Box(
        Modifier
            .align(Alignment.TopStart)
            .offset(x = iconSize * middle - dot / 2, y = iconSize * (1f - middle) - dot / 2)
            .size(dot)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .drawBehind {
                if (ring) drawCircle(Color.White)
                drawCircle(color, radius = fill.toPx() / 2)
            },
    )
}

/**
 * A folder icon's background: `surfaceContainerHigh`, or with themed icons (whose own background that is)
 * `outlineVariant` – lighter in the dark theme, darker in the light one (owner, 9 Dec 2026: the previews melted into
 * the folder, and `surfaceContainerHighest` was too close to tell apart).
 */
@Composable
fun folderColor(): Color =
    if (LocalThemedIcons.current) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.surfaceContainerHigh

/** The previews' margin and gap in a folder's icon, as fractions of its size (SPEC §8.2). */
private const val FOLDER_MARGIN = 0.13f
private const val FOLDER_GAP = 0.05f

/** A preview's side in a folder's icon, as a fraction of the icon. */
const val FOLDER_PREVIEW = (1f - 2 * FOLDER_MARGIN - FOLDER_GAP) / 2

/**
 * Where preview [index] of [count] stands in a folder's icon, its top left as fractions of the icon (the owner,
 * 9 Dec 2026: symmetric): two side by side in the middle, three as an equilateral triangle around the middle (one
 * on top, two under it), four in a 2 × 2 grid.
 */
fun folderSlot(count: Int, index: Int): Offset {
    val near = FOLDER_MARGIN
    val far = FOLDER_MARGIN + FOLDER_PREVIEW + FOLDER_GAP
    val middle = (1f - FOLDER_PREVIEW) / 2
    return when (count.coerceIn(1, 4)) {
        1 -> Offset(middle, middle)
        2 -> Offset(if (index == 0) near else far, middle)
        // An equilateral triangle around the middle (the owner, 9 Dec 2026): its corners as far from the middle as
        // each other, the sides just wide enough for two previews and the gap
        3 -> {
            val reach = (FOLDER_PREVIEW + FOLDER_GAP) / sqrt(3f)
            // Read as the others: the top first, then the left, then the right
            val angle = floatArrayOf(-90f, 150f, 30f)[index.coerceIn(0, 2)] * PI.toFloat() / 180f
            Offset(0.5f + reach * cos(angle) - FOLDER_PREVIEW / 2, 0.5f + reach * sin(angle) - FOLDER_PREVIEW / 2)
        }
        else -> Offset(if (index % 2 == 0) near else far, if (index < 2) near else far)
    }
}

/**
 * A folder's icon (SPEC §8.2): the launcher's shape in [folderColor] over the icons' shadow, with up to four
 * of its apps as previews in a 2 × 2 grid, in the folder's order. Opaque, so it reads on any wallpaper.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FolderIcon(previews: List<AppEntry>, size: Dp, modifier: Modifier = Modifier, incoming: Float = 0f, dot: Boolean = false) {
    val icons = iconCache()
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    val polygon = iconShapePolygon
    val shape = polygon.toShape()
    val shadow = remember(polygon, sizePx) { icons.shadow(polygon, sizePx) }
    val preview = size * FOLDER_PREVIEW
    val shown = previews.take(4)
    // The dot outside the shape's clip
    Box(modifier.size(size)) {
        Box(
            Modifier
                .size(size)
                .drawBehind { drawImage(shadow.image, topLeft = Offset(-shadow.padding.toFloat(), -shadow.padding.toFloat())) }
                .clip(shape)
                .background(folderColor()),
        ) {
            // An icon about to join ([incoming] 0…1): the previews make room, moving to their places among one more; one
            // gone or added, they glide to their places among the rest
            val sizePx = with(LocalDensity.current) { size.toPx() }
            val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
            shown.forEachIndexed { index, entry ->
                key(entry.key) {
                    val place = folderSlot(shown.size, index)
                    val fromX by animateFloatAsState(place.x, spec, label = "previewX")
                    val fromY by animateFloatAsState(place.y, spec, label = "previewY")
                    val to = if (shown.size < 4) folderSlot(shown.size + 1, index) else place
                    AppIcon(
                        entry,
                        preview,
                        Modifier.offset {
                            val x = fromX + (to.x - fromX) * incoming
                            val y = fromY + (to.y - fromY) * incoming
                            IntOffset((x * sizePx).roundToInt(), (y * sizePx).roundToInt())
                        },
                    )
                }
            }
        }
        // A folder with themed icons is themed itself
        NotificationDot(dot, size, ring = !LocalThemedIcons.current)
    }
}
