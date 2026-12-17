package sh.hnet.launcher.ui.components

import sh.hnet.launcher.apps.QUEUED
import androidx.compose.ui.graphics.CompositingStrategy
import sh.hnet.launcher.apps.Install
import sh.hnet.launcher.R
import androidx.graphics.shapes.toPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.ColorMatrix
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
import androidx.graphics.shapes.Morph
import androidx.compose.material3.toPath as morphPath
import androidx.compose.material3.LoadingIndicator
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import sh.hnet.launcher.apps.PrivateState
import sh.hnet.launcher.IconShape
import sh.hnet.launcher.LauncherApplication
import androidx.compose.runtime.staticCompositionLocalOf
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.Profile
import sh.hnet.launcher.apps.ShortcutEntry
import sh.hnet.launcher.icons.IconCache
import sh.hnet.launcher.icons.LiveIcon
import androidx.lifecycle.compose.LifecycleStartEffect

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
fun AppIcon(entry: AppEntry, size: Dp, modifier: Modifier = Modifier, dot: Boolean = false, marks: Boolean = false) {
    val icons = iconCache()
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    val badge = remember(entry.user, sizePx) { if (entry.key.profile == Profile.MAIN) null else icons.profileBadge(entry.user, sizePx) }
    val themed = LocalThemedIcons.current
    // A live icon (a clock's hands, a calendar's day) shows its picture of the moment; until it's known whether the
    // icon is live, its plain icon (picture 0) stands, so other icons show at once as before
    val live = produceState(icons.peekLive(entry), entry.key, entry.stamp) { value = icons.live(entry) }.value
    val picture = live?.let { livePicture(it, icons) } ?: 0
    // Themed: the app's monochrome layer first, when it has one (null while being read: the colored icon isn't shown
    // first); the colored icon is read only when it's drawn
    val monochrome = if (themed) {
        produceState(icons.peekMonochrome(entry, sizePx, picture), entry.key, entry.stamp, sizePx, picture) {
            value = icons.loadMonochrome(entry, sizePx, picture)
        }.value
    } else {
        null
    }
    val bitmap = if (!themed || monochrome?.isPresent == false) {
        produceState(icons.peek(entry, sizePx, picture), entry.key, entry.stamp, sizePx, picture) {
            value = icons.load(entry, sizePx, picture)
        }.value
    } else {
        null
    }
    // Its state (SPEC §4.6): gray while suspended, paused or archived; faded while suspended or paused (60 %) or its
    // storage is gone (38 %). An installed app being updated keeps its look and opens as usual (as Launcher3): the
    // ring is for an app coming back from the archive (and for new ones, in the drawer)
    val states = LocalIconStates.current
    val key = entry.key.packageName to entry.user
    val restoring = entry.archived && key in states.installs
    val paused = entry.key.profile in states.paused
    val gray = entry.suspended || entry.archived || paused
    val faded = when {
        entry.unavailable -> 0.38f
        entry.suspended || paused -> 0.6f
        else -> 1f
    }
    Box(modifier.size(size)) {
        // Faded without an offscreen layer (it would cut the shadow off at the icon's edge)
        val fade = if (faded < 1f) Modifier.graphicsLayer { alpha = faded; compositingStrategy = CompositingStrategy.ModulateAlpha } else Modifier
        Box(Modifier.matchParentSize().then(fade)) {
            when {
                !themed -> ShapedIcon(bitmap, size, sizePx, gray = gray)
                monochrome == null -> ShapedIcon(null, size, sizePx)
                monochrome.isPresent -> ThemedIcon(monochrome.get(), size, sizePx, gray = gray)
                else -> ShapedIcon(bitmap, size, sizePx, gray = gray)
            }
            // The work profile's badge stands over the icon, outside its shape (the shape would cut it)
            badge?.let { Image(it, contentDescription = null, modifier = Modifier.matchParentSize()) }
        }
        // Rings and marks on the launcher's own cells only (not a menu's 24 dp icon or a folder's previews)
        if (marks) {
            val start = entry.key.profile != Profile.MAIN
            when {
                restoring -> InstallRing({ states.progress[key] ?: QUEUED }, size)
                entry.archived -> StateBadge(R.drawable.ic_cloud_download, size, start)
                entry.locked -> StateBadge(R.drawable.ic_lock, size, start)
            }
        }
        NotificationDot(dot, size, ring = !(themed && monochrome?.isPresent == true))
    }
}

/**
 * The picture a live icon shows now (`LiveIcon.picture`): the time is watched only while such an icon is on a started
 * screen, and read only here, so the minute's tick recomposes the live icons alone.
 */
@Composable
private fun livePicture(live: LiveIcon, icons: IconCache): Int {
    if (live == LiveIcon.None) return 0
    val time = icons.liveTime
    LifecycleStartEffect(time) {
        val watch = time.watch()
        onStopOrDispose { watch.close() }
    }
    return live.picture(time)
}

/**
 * What the home screen knows of apps beyond their entries (SPEC §4.6): the paused profiles and the installs under way;
 * provided by HomeActivity, none elsewhere.
 */
@Immutable
data class IconStates(
    val paused: Set<Profile> = emptySet(),
    val installs: Map<Pair<String, UserHandle>, Install> = emptyMap(),
    /** The installs' progress, read where the rings are drawn (the same map each time). */
    val progress: Map<Pair<String, UserHandle>, Float> = emptyMap(),
)

val LocalIconStates = compositionLocalOf { IconStates() }

private val GRAYSCALE = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/**
 * A mark at the icon's bottom end (SPEC §4.6, archived: `cloud_download`; owner, 9 Dec 2026: the App lock's lock the
 * same way): 42 % of the icon, a `surfaceContainerHigh` circle with the symbol in `onSurface`, a 2 dp `surface` ring.
 * At the bottom start for a work app ([start]): the end is the work badge's.
 */
@Composable
private fun BoxScope.StateBadge(icon: Int, iconSize: Dp, start: Boolean) {
    val badge = iconSize * 0.42f
    val out = iconSize * 0.04f
    Box(
        Modifier
            .align(if (start) Alignment.BottomStart else Alignment.BottomEnd)
            .offset(x = if (start) -out else out, y = out)
            .size(badge)
            .background(MaterialTheme.colorScheme.surface, CircleShape)
            .padding(2.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(badge * 0.6f))
    }
}

/**
 * An install's ring (SPEC §4.6) following the icon's shape 4 dp outside it, 4 dp wide: the track in
 * `surfaceContainerHigh`, the progress in `primary` from 12 o'clock clockwise with butt caps, so at 100 % it closes
 * evenly; empty while the install waits in the queue.
 */
@Composable
private fun BoxScope.InstallRing(progress: () -> Float, iconSize: Dp) {
    val polygon = iconShapePolygon
    val density = LocalDensity.current
    val track = MaterialTheme.colorScheme.surfaceContainerHigh.toArgb()
    val color = MaterialTheme.colorScheme.primary.toArgb()
    val ring = remember(polygon, iconSize, density) {
        with(density) { InstallPath(polygon, iconSize.toPx(), (RING_GAP + RING_WIDTH / 2).toPx(), RING_WIDTH.toPx()) }
    }
    Box(
        Modifier.matchParentSize().drawBehind {
            // Read here: a new progress redraws the ring, nothing is composed again
            val shown = progress()
            drawIntoCanvas { canvas ->
                ring.paint.color = track
                canvas.nativeCanvas.drawPath(ring.path, ring.paint)
                if (shown > 0f) {
                    ring.paint.color = color
                    canvas.nativeCanvas.drawPath(ring.segment(shown), ring.paint)
                }
            }
        },
    )
}

private val RING_GAP = 4.dp
private val RING_WIDTH = 4.dp

/** The icon's shape [outside] px larger on every side, measured from its point nearest 12 o'clock. */
private class InstallPath(polygon: RoundedPolygon, iconPx: Float, outside: Float, width: Float) {
    val path: android.graphics.Path = polygon.toPath().apply {
        transform(android.graphics.Matrix().apply {
            setScale(iconPx + 2 * outside, iconPx + 2 * outside)
            postTranslate(-outside, -outside)
        })
    }
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = width
        strokeCap = android.graphics.Paint.Cap.BUTT
    }
    private val measure = android.graphics.PathMeasure(path, true)
    private val length = measure.length
    // Where 12 o'clock is: the point at the top nearest the middle
    private val start: Float = run {
        val point = FloatArray(2)
        val middle = iconPx / 2
        var best = 0f
        var bestScore = Float.MAX_VALUE
        val steps = 360
        for (i in 0 until steps) {
            val at = length * i / steps
            measure.getPosTan(at, point, null)
            val score = kotlin.math.abs(point[0] - middle) + (point[1] + outside) * 4
            if (score < bestScore) {
                bestScore = score
                best = at
            }
        }
        best
    }
    // Which way along the path is clockwise: a little after the start the point must be to the right of the middle
    private val clockwise: Boolean = run {
        val point = FloatArray(2)
        measure.getPosTan((start + length * 0.05f) % length, point, null)
        point[0] > iconPx / 2
    }
    private val segment = android.graphics.Path()

    /** The ring from 12 o'clock clockwise to [fraction] of the way round. */
    fun segment(fraction: Float): android.graphics.Path {
        segment.reset()
        val span = length * fraction.coerceIn(0f, 1f)
        val from = if (clockwise) start else (start - span + length) % length
        val to = from + span
        if (to <= length) {
            measure.getSegment(from, to, segment, true)
        } else {
            measure.getSegment(from, length, segment, true)
            // Continuing the same line past the path's own start: no seam where two caps would meet
            measure.getSegment(0f, to - length, segment, false)
        }
        return segment
    }
}

/**
 * An app being installed that has no icon yet (SPEC §4.6, LOGIKA §14.5): the installer's picture of it, gray in the
 * launcher's shape, with the ring.
 */
@Composable
fun InstallingIcon(install: Install, size: Dp, modifier: Modifier = Modifier) {
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    val image = remember(install.icon) { install.icon?.asImageBitmap() }
    val progress = LocalIconStates.current.progress
    val key = install.packageName to install.user
    Box(modifier.size(size)) {
        ShapedIcon(image, size, sizePx, gray = true)
        InstallRing({ progress[key] ?: QUEUED }, size)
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
private fun ShapedIcon(bitmap: ImageBitmap?, size: Dp, sizePx: Int, modifier: Modifier = Modifier, gray: Boolean = false) {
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
            Image(bitmap, contentDescription = null, colorFilter = if (gray) GRAYSCALE else null, modifier = Modifier.matchParentSize().clip(shape))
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
private fun ThemedIcon(monochrome: ImageBitmap, size: Dp, sizePx: Int, gray: Boolean = false) {
    val icons = iconCache()
    val polygon = iconShapePolygon
    val shape = polygon.toShape()
    // The icons' shadow as every icon (owner, 9 Dec 2026, over SPEC §4.2: themed icons in folders looked flat beside
    // the drawer's)
    val shadow = remember(polygon, sizePx) { icons.shadow(polygon, sizePx) }
    // The system launcher's own tones (iconloaderlib's themed_icon_color): softer than the theme's primary, which
    // Android 16 and later make more saturated (owner, 9 Dec 2026: too much for the eyes at high contrast)
    val accent = colorResource(if (isSystemInDarkTheme()) android.R.color.system_accent1_200 else android.R.color.system_accent1_700)
    // Gray (SPEC §4.6): the same lightness without its hue
    val tint = if (gray) MaterialTheme.colorScheme.onSurfaceVariant else accent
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

/**
 * The private space's tile icon (SPEC §14.2–14.3, LOGIKA §18.3): a folder's plate in the launcher's shape with a lock,
 * no previews. Unlocking, the lock gives way to M3's loading indicator; unlocked, the plate turns
 * `primaryContainer` and its shape morphs into a square, with the lock open. [dot]: one of its apps has one.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PrivateSpaceIcon(state: PrivateState, size: Dp, modifier: Modifier = Modifier, dot: Boolean = false) {
    val icons = iconCache()
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    val polygon = iconShapePolygon
    val unlocked = state == PrivateState.UNLOCKED
    val morph = remember(polygon) { Morph(polygon, MaterialShapes.Square) }
    val progress by animateFloatAsState(if (unlocked) 1f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "privateShape")
    // The shadow of the shape it is nearer to
    val shadow = remember(polygon, sizePx, progress < 0.5f) { icons.shadow(if (progress < 0.5f) polygon else MaterialShapes.Square, sizePx) }
    val container by animateColorAsState(if (unlocked) MaterialTheme.colorScheme.primaryContainer else folderColor(), MaterialTheme.motionScheme.defaultEffectsSpec(), label = "privatePlate")
    val content by animateColorAsState(if (unlocked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "privateMark")
    Box(modifier.size(size)) {
        Box(
            Modifier
                .size(size)
                .drawBehind { drawImage(shadow.image, topLeft = Offset(-shadow.padding.toFloat(), -shadow.padding.toFloat())) }
                .clip(MorphShape(morph, progress))
                .background(container),
            contentAlignment = Alignment.Center,
        ) {
            Crossfade(state == PrivateState.UNLOCKING, animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(), label = "privateMark") { unlocking ->
                if (unlocking) {
                    LoadingIndicator(color = content, modifier = Modifier.size(size * PRIVATE_MARK))
                } else {
                    Icon(painterResource(if (unlocked) R.drawable.ic_lock_open else R.drawable.ic_lock), contentDescription = null, tint = content, modifier = Modifier.size(size * PRIVATE_MARK))
                }
            }
        }
        NotificationDot(dot, size, ring = !LocalThemedIcons.current)
    }
}

/** The lock's size on the private space's tile, as a fraction of the icon (SPEC §14.2: 26 dp on a 56 dp icon). */
private const val PRIVATE_MARK = 26f / 56f

/** [morph] at [progress] as a shape, scaled to the size it clips and centered in it, as M3's `RoundedPolygon.toShape`. */
private class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = morph.morphPath(progress)
        path.transform(Matrix().apply { scale(x = size.width, y = size.height) })
        path.translate(size.center - path.getBounds().center)
        return Outline.Generic(path)
    }

    override fun equals(other: Any?) = other is MorphShape && other.morph === morph && other.progress == progress

    override fun hashCode() = 31 * morph.hashCode() + progress.hashCode()
}
