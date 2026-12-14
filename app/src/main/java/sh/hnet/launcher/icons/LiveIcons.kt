package sh.hnet.launcher.icons

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.util.Calendar
import sh.hnet.launcher.apps.AppEntry

/**
 * An icon that changes by itself, in Launcher3's format (its `ClockDrawableWrapper` and `IconProvider`), so the apps
 * that have one for Launcher3 show it here too: Launcher3 animates only the one clock and the one calendar its build
 * names, the launcher any app that declares one.
 */
sealed interface LiveIcon {
    /**
     * Which picture of the icon [time] calls for; the icon cache keeps one bitmap per picture. 0 is the app's plain
     * icon, so a live icon's pictures start at 1.
     */
    fun picture(time: LiveTime): Int

    data object None : LiveIcon {
        override fun picture(time: LiveTime) = 0
    }

    /**
     * A clock whose hands turn (the app's meta-data `com.android.launcher3.LEVEL_PER_TICK_ICON_ROUND`, an adaptive
     * icon whose foreground is a [LayerDrawable]; `HOUR_LAYER_INDEX` and `MINUTE_LAYER_INDEX` name its hands, drawn at
     * `DEFAULT_HOUR`:`DEFAULT_MINUTE`, by default 12:00). Seconds aren't shown: Launcher3 leaves them off too, a tick a
     * minute. [cutOut]: the hands of its monochrome layer are cut out of the face (the family's Clock,
     * `sh.hnet.launcher.CLOCK_HANDS_CUT_OUT`), not drawn over it as Launcher3 draws them.
     */
    data class Clock(
        val drawable: Int,
        val hourLayer: Int,
        val minuteLayer: Int,
        val defaultHour: Int,
        val defaultMinute: Int,
        val cutOut: Boolean,
    ) : LiveIcon {
        override fun picture(time: LiveTime) = time.minuteOfHalfDay + 1
    }

    /**
     * A calendar showing the day of the month (the launcher activity's meta-data `<package>.dynamic_icons`: an array
     * of 31 drawables, the first for the 1st).
     */
    data class Calendar(val array: Int) : LiveIcon {
        override fun picture(time: LiveTime) = time.dayOfMonth
    }

    companion object {
        private const val LAUNCHER3 = "com.android.launcher3"
        private const val CLOCK_ICON = "$LAUNCHER3.LEVEL_PER_TICK_ICON_ROUND"
        private const val HOUR_LAYER = "$LAUNCHER3.HOUR_LAYER_INDEX"
        private const val MINUTE_LAYER = "$LAUNCHER3.MINUTE_LAYER_INDEX"
        private const val DEFAULT_HOUR = "$LAUNCHER3.DEFAULT_HOUR"
        private const val DEFAULT_MINUTE = "$LAUNCHER3.DEFAULT_MINUTE"
        private const val HANDS_CUT_OUT = "sh.hnet.launcher.CLOCK_HANDS_CUT_OUT"
        private const val CALENDAR_ICONS = ".dynamic_icons"

        /**
         * What [entry] declares, read from the package as this user has it: a work app without a copy in the main
         * profile (its resources out of reach) keeps its plain icon.
         */
        fun of(context: Context, entry: AppEntry): LiveIcon = try {
            val pm = context.packageManager
            val activity = pm.getActivityInfo(entry.info.componentName, PackageManager.ComponentInfoFlags.of(PackageManager.GET_META_DATA.toLong()))
            val calendar = activity.metaData?.getInt(activity.packageName + CALENDAR_ICONS, 0) ?: 0
            if (calendar != 0) return Calendar(calendar)
            val app = pm.getApplicationInfo(activity.packageName, PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong()))
            clock(app.metaData) ?: None
        } catch (_: PackageManager.NameNotFoundException) {
            None
        } catch (_: RuntimeException) {
            // Its storage going out (an SD card taken out)
            None
        }

        private fun clock(meta: Bundle?): Clock? {
            meta ?: return null
            val drawable = meta.getInt(CLOCK_ICON, 0).takeIf { it != 0 } ?: return null
            return Clock(
                drawable = drawable,
                hourLayer = meta.getInt(HOUR_LAYER, -1),
                minuteLayer = meta.getInt(MINUTE_LAYER, -1),
                defaultHour = meta.getInt(DEFAULT_HOUR, 0),
                defaultMinute = meta.getInt(DEFAULT_MINUTE, 0),
                cutOut = meta.getBoolean(HANDS_CUT_OUT, false),
            )
        }

        /**
         * The icon's drawable for [picture], or null when it can't be had (a missing resource, a foreground that
         * isn't layers): the app's plain icon stands then.
         */
        fun drawable(context: Context, entry: AppEntry, live: LiveIcon, picture: Int, densityDpi: Int): Drawable? = try {
            val resources = context.packageManager.getResourcesForApplication(entry.info.applicationInfo)
            when (live) {
                None -> null
                is Calendar -> resources.obtainTypedArray(live.array).use { days ->
                    days.getResourceId(picture - 1, 0).takeIf { it != 0 }?.let { resources.getDrawableForDensity(it, densityDpi, null) }
                }
                is Clock -> (resources.getDrawableForDensity(live.drawable, densityDpi, null)?.mutate() as? AdaptiveIconDrawable)
                    ?.takeIf { it.foreground is LayerDrawable }
                    ?.also { icon ->
                        live.turn(icon.foreground as LayerDrawable, picture - 1)
                        (icon.monochrome as? LayerDrawable)?.let { live.turn(it, picture - 1) }
                    }
            }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: Resources.NotFoundException) {
            null
        } catch (_: RuntimeException) {
            null
        }

        /** Sets the hands' levels as Launcher3 does: [minute] of the half day, against the drawing's own time. */
        private fun Clock.turn(layers: LayerDrawable, minute: Int) {
            val hour = minute / 60
            val minuteOfHour = minute % 60
            val hours = (hour + 12 - defaultHour.mod(12)) % 12
            val minutes = (minuteOfHour + 60 - defaultMinute.mod(60)) % 60
            if (hourLayer in 0 until layers.numberOfLayers) layers.getDrawable(hourLayer).level = hours * 60 + minuteOfHour
            if (minuteLayer in 0 until layers.numberOfLayers) layers.getDrawable(minuteLayer).level = hour * 60 + minutes
        }

        /**
         * Draws a live clock's monochrome layer, already bounded, with its hands cut out of the face when the app asks
         * for it; else as it is.
         */
        fun drawMonochrome(layer: Drawable, live: LiveIcon, canvas: Canvas) {
            val layers = layer as? LayerDrawable
            if (live !is Clock || !live.cutOut || layers == null) {
                layer.draw(canvas)
                return
            }
            val hands = setOf(live.hourLayer, live.minuteLayer)
            for (i in 0 until layers.numberOfLayers) if (i !in hands) layers.getDrawable(i).draw(canvas)
            val cut = canvas.saveLayer(null, Paint().apply { blendMode = BlendMode.DST_OUT })
            for (i in hands) if (i in 0 until layers.numberOfLayers) layers.getDrawable(i).draw(canvas)
            canvas.restoreToCount(cut)
        }
    }
}

/**
 * The time live icons show: the minute of the half day for clocks, the day of the month for calendars. Watched while
 * a live icon is on a started screen (a broadcast receiver per minute, as Launcher3's tick), read at once otherwise.
 */
class LiveTime(private val context: Context) {
    var minuteOfHalfDay by mutableIntStateOf(0)
        private set
    var dayOfMonth by mutableIntStateOf(1)
        private set

    private var watchers = 0
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = update()
    }

    init {
        update()
    }

    private fun update() {
        val now = Calendar.getInstance()
        minuteOfHalfDay = now.get(Calendar.HOUR) * 60 + now.get(Calendar.MINUTE)
        dayOfMonth = now.get(Calendar.DAY_OF_MONTH)
    }

    /** Keeps the time current until the returned handle is closed; main thread only. */
    fun watch(): AutoCloseable {
        update()
        if (watchers++ == 0) {
            val changes = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_DATE_CHANGED)
            }
            // Protected broadcasts sent by the system only
            context.registerReceiver(receiver, changes, Context.RECEIVER_NOT_EXPORTED)
        }
        var closed = false
        return AutoCloseable {
            if (!closed) {
                closed = true
                if (--watchers == 0) context.unregisterReceiver(receiver)
            }
        }
    }
}
