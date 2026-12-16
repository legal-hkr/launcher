package sh.hnet.launcher.icons

import android.app.ActivityManager
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.content.pm.LauncherApps
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.core.graphics.drawable.toDrawable
import android.os.UserHandle
import java.util.Optional
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.toPath
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.ShortcutEntry

/** An icon's shadow, drawn [padding] px out of the icon's box on every side. */
class IconShadow(val image: ImageBitmap, val padding: Int)

/**
 * The apps' icons as the launcher draws them (LOGIKA §6), in memory only: nothing about the installed apps is written
 * to disk. An icon is kept without its shape – the background and foreground of the adaptive icon, cropped as the
 * system crops them – and the shape is applied when drawing, so a new shape needs no new bitmaps and a pressed icon
 * can morph. The shadow depends only on the shape and the size, so one bitmap serves every icon.
 */
class IconCache(private val context: Context) {
    /**
     * [id] is an `AppKey` or a `ShortcutKey`; [stamp] changes when the icon may have; [picture] is a live icon's
     * picture (`LiveIcon.picture`: the minute a clock shows, the date a calendar shows), 0 for the plain icon;
     * [languages] the languages a live picture was read in (a calendar's month is the app's text), empty otherwise.
     */
    private data class Key(val id: Any, val stamp: Long, val sizePx: Int, val picture: Int = 0, val languages: String = "")

    /** An app icon's key; a live picture is told apart by the languages too, which don't change the entries' stamps. */
    private fun key(entry: AppEntry, sizePx: Int, picture: Int) =
        Key(entry.key, entry.stamp, sizePx, picture, if (picture == 0) "" else context.resources.configuration.locales.toLanguageTags())

    private val dispatcher = Dispatchers.Default.limitedParallelism(2)
    private val budget = context.getSystemService(ActivityManager::class.java).memoryClass * 1024 * 1024 / 8
    private val icons = object : LruCache<Key, ImageBitmap>(budget) {
        override fun sizeOf(key: Key, value: ImageBitmap) = value.width * value.height * 4
    }
    private val shadows = HashMap<Pair<RoundedPolygon, Int>, IconShadow>()
    /** The apps' monochrome layers for themed icons (SPEC §4.2), or none when an app has none. */
    // Alpha only (the tint takes nothing else): a quarter of the colored icons' bytes, as many icons in a quarter of the budget
    private val monochromes = object : LruCache<Key, Optional<ImageBitmap>>(budget / 4) {
        override fun sizeOf(key: Key, value: Optional<ImageBitmap>) = value.map { it.width * it.height }.orElse(1)
    }
    private val badges = HashMap<Pair<UserHandle, Int>, Optional<ImageBitmap>>()
    /** What each app declares as a live icon, by its key and stamp (an update may add or drop one). */
    private val lives = LruCache<Pair<Any, Long>, LiveIcon>(512)

    /** The time live icons show, shared by every icon. */
    val liveTime by lazy { LiveTime(context) }

    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val densityDpi get() = context.resources.displayMetrics.densityDpi

    /** Whether [entry]'s icon is live, when it is known already; otherwise null and [live] reads it. */
    fun peekLive(entry: AppEntry): LiveIcon? = lives.get(entry.key to entry.stamp)

    suspend fun live(entry: AppEntry): LiveIcon {
        lives.get(entry.key to entry.stamp)?.let { return it }
        return withContext(dispatcher) {
            LiveIcon.of(context, entry).also { lives.put(entry.key to entry.stamp, it) }
        }
    }

    /** The icon if it is ready, for the first frame; otherwise null and [load] makes it. */
    fun peek(entry: AppEntry, sizePx: Int, picture: Int = 0): ImageBitmap? = icons.get(key(entry, sizePx, picture))

    /** [picture] is [LiveIcon.picture] of the app's live icon, 0 for its plain icon. */
    suspend fun load(entry: AppEntry, sizePx: Int, picture: Int = 0): ImageBitmap? =
        load(key(entry, sizePx, picture)) { appIcon(entry, picture) }

    /**
     * The app's monochrome layer for its themed icon, when it is ready: null not yet asked, empty when the app has
     * none (its colored icon stays, as in Android).
     */
    fun peekMonochrome(entry: AppEntry, sizePx: Int, picture: Int = 0): Optional<ImageBitmap>? =
        monochromes.get(key(entry, sizePx, picture))

    /** The monochrome layer's alpha at [sizePx]: tinted where it's drawn, so the theme's colors need no new bitmap. */
    suspend fun loadMonochrome(entry: AppEntry, sizePx: Int, picture: Int = 0): Optional<ImageBitmap> {
        val key = key(entry, sizePx, picture)
        monochromes.get(key)?.let { return it }
        return withContext(dispatcher) {
            // Not read now (its storage going out): nothing kept, asked again next time
            val icon = appIcon(entry, picture) ?: return@withContext Optional.empty()
            val layer = (icon as? AdaptiveIconDrawable)?.monochrome
            val result = if (layer == null) {
                Optional.empty()
            } else {
                val bitmap = createBitmap(sizePx, sizePx, android.graphics.Bitmap.Config.ALPHA_8)
                // As the other layers: a quarter larger than the icon on every side, its middle shown
                val extra = (sizePx * AdaptiveIconDrawable.getExtraInsetFraction()).roundToInt()
                layer.setBounds(-extra, -extra, sizePx + extra, sizePx + extra)
                LiveIcon.drawMonochrome(layer, lives.get(entry.key to entry.stamp) ?: LiveIcon.None, Canvas(bitmap))
                Optional.of(bitmap.asImageBitmap())
            }
            monochromes.put(key, result)
            result
        }
    }

    /**
     * The app's icon, or none when it can't be read now: its package's storage going out (an SD card taken out) makes
     * its resources fail mid-read, which must not take the launcher down. A live icon's [picture] when it has one
     * ([live] read it before), else the plain icon.
     */
    private fun appIcon(entry: AppEntry, picture: Int = 0): Drawable? = try {
        val live = lives.get(entry.key to entry.stamp)
        val moving = if (picture == 0 || live == null) null else LiveIcon.drawable(context, entry, live, picture, densityDpi)
        moving ?: entry.info.getIcon(densityDpi)
    } catch (_: RuntimeException) {
        null
    }

    fun peek(entry: ShortcutEntry, sizePx: Int): ImageBitmap? = icons.get(Key(entry.key, entry.info.lastChangedTimestamp, sizePx))

    /** A shortcut's own icon; null when it has none (the app's icon stands in, drawn by the caller). */
    suspend fun load(entry: ShortcutEntry, sizePx: Int): ImageBitmap? =
        load(Key(entry.key, entry.info.lastChangedTimestamp, sizePx)) {
            try {
                launcherApps.getShortcutIconDrawable(entry.info, densityDpi)
            } catch (_: IllegalStateException) {
                // The profile was locked meanwhile
                null
            } catch (_: SecurityException) {
                // No longer the home app
                null
            }
        }

    private suspend fun load(key: Key, drawable: () -> Drawable?): ImageBitmap? {
        icons.get(key)?.let { return it }
        return withContext(dispatcher) {
            drawable()?.let { render(it, key.sizePx) }?.also { icons.put(key, it) }
        }
    }

    private fun render(drawable: Drawable, sizePx: Int): ImageBitmap {
        val bitmap = createBitmap(sizePx, sizePx)
        val canvas = Canvas(bitmap)
        if (drawable is AdaptiveIconDrawable) {
            // The layers are a quarter larger than the icon on every side; the icon shows their middle, as the system's mask does
            val extra = (sizePx * AdaptiveIconDrawable.getExtraInsetFraction()).roundToInt()
            listOfNotNull(drawable.background, drawable.foreground).forEach { layer ->
                layer.setBounds(-extra, -extra, sizePx + extra, sizePx + extra)
                layer.draw(canvas)
            }
        } else {
            val plain = createBitmap(sizePx, sizePx)
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(Canvas(plain))
            val content = shapedContent(plain)
            if (content != null) {
                // An icon without layers that is a shape of its own (a round favicon of a web shortcut, the owner,
                // 9 Dec 2026: a white ring around it): its shape fills the launcher's, as Launcher3 does
                canvas.drawBitmap(plain, content, android.graphics.Rect(0, 0, sizePx, sizePx), Paint(Paint.FILTER_BITMAP_FLAG))
            } else {
                // An old square icon: smaller, on white, as the system shows it
                canvas.drawColor(Color.WHITE)
                val inner = (sizePx * LEGACY_SCALE).roundToInt()
                val start = (sizePx - inner) / 2
                drawable.setBounds(start, start, start + inner, start + inner)
                drawable.draw(canvas)
            }
        }
        return bitmap.asImageBitmap()
    }

    /**
     * Where an icon without layers draws, when it is a shape of its own: its corners see-through and its middle
     * opaque (a circle, a rounded square). Null for a square picture, which needs the white plate.
     */
    private fun shapedContent(bitmap: android.graphics.Bitmap): android.graphics.Rect? {
        val size = bitmap.width
        val corner = (size * 0.06f).toInt().coerceAtLeast(1)
        val corners = listOf(corner to corner, size - 1 - corner to corner, corner to size - 1 - corner, size - 1 - corner to size - 1 - corner)
        if (corners.any { (x, y) -> android.graphics.Color.alpha(bitmap[x, y]) > SEE_THROUGH }) return null
        if (android.graphics.Color.alpha(bitmap[size / 2, size / 2]) < OPAQUE) return null
        // The shape's own bounds: its solid part (a soft shadow under it, semi-transparent, doesn't count, or the shape
        // would sit high with a light crescent under it)
        var left = size
        var top = size
        var right = -1
        var bottom = -1
        val row = IntArray(size)
        for (y in 0 until size) {
            bitmap.getPixels(row, 0, size, 0, y, size, 1)
            for (x in 0 until size) {
                if (android.graphics.Color.alpha(row[x]) >= SOLID) {
                    if (x < left) left = x
                    if (x > right) right = x
                    if (y < top) top = y
                    if (y > bottom) bottom = y
                }
            }
        }
        if (right < left || bottom < top) return null
        // A square around the shape's middle, a hair inside its edge: its antialiased rim falls outside the mask
        val centerX = (left + right + 1) / 2f
        val centerY = (top + bottom + 1) / 2f
        val half = maxOf(right + 1 - left, bottom + 1 - top) / 2f * (1f - OVERSCAN)
        return android.graphics.Rect((centerX - half).roundToInt(), (centerY - half).roundToInt(), (centerX + half).roundToInt(), (centerY + half).roundToInt())
    }

    /**
     * The profile's badge (the work briefcase) for an icon of [sizePx], drawn by the system at its corner, over the
     * icon and outside its shape; null for the main profile. Made once per profile and size.
     */
    fun profileBadge(user: UserHandle, sizePx: Int): ImageBitmap? = synchronized(badges) {
        badges.getOrPut(user to sizePx) {
            // The system draws the badge on the blank bitmap itself when it can (same drawable back), else returns a new
            // one: either way the result is drawn, and a result that stayed blank means no badge for this profile
            val blank = createBitmap(sizePx, sizePx).toDrawable(context.resources)
            val badged = context.packageManager.getUserBadgedIcon(blank, user)
            val bitmap = createBitmap(sizePx, sizePx)
            badged.setBounds(0, 0, sizePx, sizePx)
            badged.draw(Canvas(bitmap))
            if (bitmap.sameAs(createBitmap(sizePx, sizePx))) Optional.empty() else Optional.of(bitmap.asImageBitmap())
        }.orElse(null)
    }

    /** The shadow under every icon of [shape] at [sizePx] (SPEC §4.2: y 1 dp, blur 1 dp, black 14 %); made once. */
    fun shadow(shape: RoundedPolygon, sizePx: Int): IconShadow = synchronized(shadows) {
        shadows.getOrPut(shape to sizePx) {
            val density = context.resources.displayMetrics.density
            val blur = SHADOW_BLUR_DP * density
            val offset = SHADOW_OFFSET_DP * density
            val padding = ceil(blur * 2 + offset).toInt()
            val bitmap = createBitmap(sizePx + 2 * padding, sizePx + 2 * padding)
            val path = shape.toPath()
            path.transform(Matrix().apply {
                setScale(sizePx.toFloat(), sizePx.toFloat())
                postTranslate(padding.toFloat(), padding + offset)
            })
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(SHADOW_ALPHA, 0, 0, 0)
                maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
            }
            Canvas(bitmap).drawPath(path, paint)
            IconShadow(bitmap.asImageBitmap(), padding)
        }
    }

    private companion object {
        const val LEGACY_SCALE = 0.7f

        /** Alpha below which a pixel counts as see-through, and above which as opaque, for [shapedContent]. */
        const val SEE_THROUGH = 24
        const val OPAQUE = 200

        /** Alpha from which a pixel belongs to the shape itself (not its shadow or antialiased rim). */
        const val SOLID = 128

        /** How much of a shaped icon's edge goes under the mask. */
        const val OVERSCAN = 0.02f
        const val SHADOW_BLUR_DP = 1f
        const val SHADOW_OFFSET_DP = 1f
        const val SHADOW_ALPHA = 36 // 14 % of 255
    }
}
