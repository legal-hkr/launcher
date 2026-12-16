package sh.hnet.launcher.widgets

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.UserHandle
import android.util.SizeF
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import sh.hnet.launcher.apps.Profile

/** A provider of widgets in a profile (SPEC §11.1). */
class WidgetProvider(val info: AppWidgetProviderInfo, val profile: Profile, val user: UserHandle) {
    val component: ComponentName get() = info.provider
    val packageName: String get() = info.provider.packageName
}

/** A widget's size in cells (LOGIKA §16). */
data class Span(val x: Int, val y: Int)

/** How far a widget may be resized, in cells, and in which directions at all (SPEC §11.5). */
data class ResizeLimits(val minW: Int, val minH: Int, val maxW: Int, val maxH: Int, val horizontal: Boolean, val vertical: Boolean)

/** How an adding ended (SPEC §11.2–11.3). */
enum class WidgetOutcome { ADDED, REFUSED, CANCELLED }

/**
 * The launcher's widget host (LOGIKA §16): one `AppWidgetHost` for the process, listening while the home screen is
 * started; the providers of the main and work profiles; sizes in cells; ids allocated and deleted.
 */
class Widgets(private val context: Context) {
    val manager: AppWidgetManager = AppWidgetManager.getInstance(context)
    val host = LauncherWidgetHost(context)

    private val _outcomes = MutableSharedFlow<WidgetOutcome>(extraBufferCapacity = 4)
    /** Addings that ended without a widget, for the home screen's snackbar (refused: SPEC §11.3). */
    val outcomes: SharedFlow<WidgetOutcome> = _outcomes.asSharedFlow()

    fun report(outcome: WidgetOutcome) {
        _outcomes.tryEmit(outcome)
    }

    fun allocate(): Int = host.allocateAppWidgetId()

    fun delete(appWidgetId: Int) = host.deleteAppWidgetId(appWidgetId)

    /** The host's ids that no widget of [kept] uses (left by a crash or an adding cut short): deleted (LOGIKA §16). */
    fun deleteUnused(kept: Set<Int>) {
        host.appWidgetIds.filter { it !in kept }.forEach(host::deleteAppWidgetId)
    }

    /** Whether [packageName] in [user] has widgets for the home screen (its menu's Widgets, SPEC §10.1). */
    fun hasWidgets(packageName: String, user: UserHandle): Boolean = try {
        manager.getInstalledProvidersForProfile(user).any { it.provider.packageName == packageName && it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }
    } catch (_: SecurityException) {
        false
    }

    /** A bound widget's provider, or null (unbound, or its provider gone while the package stays). */
    fun info(appWidgetId: Int): AppWidgetProviderInfo? = manager.getAppWidgetInfo(appWidgetId)

    /** Every provider of [users] for the home screen. */
    fun providers(users: Map<Profile, UserHandle>): List<WidgetProvider> = users.flatMap { (profile, user) ->
        // A profile going away meanwhile
        val installed = try {
            manager.getInstalledProvidersForProfile(user)
        } catch (_: SecurityException) {
            emptyList()
        }
        installed
            .filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }
            .map { WidgetProvider(it, profile, user) }
    }

    /**
     * The provider's size in cells of [cellWidth] × [cellHeight] dp (LOGIKA §16): its target cells when it gives them,
     * else its minimum size with the padding on each side (none now); never past the grid.
     */
    fun span(info: AppWidgetProviderInfo, cellWidth: Float, cellHeight: Float, columns: Int, rows: Int): Span {
        val density = context.resources.displayMetrics.density
        fun cells(target: Int, minPx: Int, cell: Float) =
            if (target > 0) target else ceil((minPx / density + 2 * PADDING_DP) / cell).toInt()
        return Span(
            cells(info.targetCellWidth, info.minWidth, cellWidth).coerceIn(1, columns),
            cells(info.targetCellHeight, info.minHeight, cellHeight).coerceIn(1, rows),
        )
    }

    /**
     * How [info]'s widget at [span] may be resized in cells of [cellWidth] × [cellHeight] dp in a grid of [columns] ×
     * [rows] (SPEC §11.5): only in the provider's resize directions, from its minimum resize size (its minimum size
     * when it gives none) to its maximum rounded up (the grid when none); never so as to exclude the size it has.
     */
    fun limits(info: AppWidgetProviderInfo, span: Span, cellWidth: Float, cellHeight: Float, columns: Int, rows: Int): ResizeLimits {
        val density = context.resources.displayMetrics.density
        fun cells(px: Int, cell: Float) = ceil((px / density + 2 * PADDING_DP) / cell).toInt()
        // Rounded up, as Launcher3 (LauncherAppWidgetProviderInfo.initSpans): rounded down, a maximum under two cells
        // allowed one, under the provider's own target (the Now playing widget's 150 dp in rows of 113 dp: one row,
        // which it couldn't be resized out of after a grid change, owner, 16 Dec 2026)
        fun most(px: Int, cell: Float, grid: Int) = if (px > 0) ceil((px / density + 2 * PADDING_DP) / cell).toInt().coerceIn(1, grid) else grid
        val horizontal = info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0
        val vertical = info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0
        // A minimum resize size above the minimum size has no effect (AppWidgetProviderInfo's documentation)
        val minW = if (horizontal) cells(info.minResizeWidth.takeIf { it > 0 }?.coerceAtMost(info.minWidth) ?: info.minWidth, cellWidth).coerceIn(1, columns) else span.x
        val minH = if (vertical) cells(info.minResizeHeight.takeIf { it > 0 }?.coerceAtMost(info.minHeight) ?: info.minHeight, cellHeight).coerceIn(1, rows) else span.y
        val maxW = if (horizontal) most(info.maxResizeWidth, cellWidth, columns).coerceAtLeast(minW) else span.x
        val maxH = if (vertical) most(info.maxResizeHeight, cellHeight, rows).coerceAtLeast(minH) else span.y
        return ResizeLimits(minOf(minW, span.x), minOf(minH, span.y), maxOf(maxW, span.x), maxOf(maxH, span.y), horizontal, vertical)
    }

    /**
     * [span] of [info]'s widget, in cells of [fromWidth] × [fromHeight] dp, carried into cells of [cellWidth] ×
     * [cellHeight] dp in a grid of [columns] × [rows] (a grid change): in a direction it resizes, about the same size on
     * screen, kept within its resize limits – never under its minimum, which smaller cells would otherwise cut; in a
     * direction it doesn't, the span it would be added with.
     */
    fun carried(info: AppWidgetProviderInfo, span: Span, fromWidth: Float, fromHeight: Float, cellWidth: Float, cellHeight: Float, columns: Int, rows: Int): Span {
        val limits = limits(info, Span(1, 1), cellWidth, cellHeight, columns, rows)
        val added = span(info, cellWidth, cellHeight, columns, rows)
        fun axis(resizes: Boolean, cells: Int, from: Float, to: Float, min: Int, max: Int, plain: Int) =
            if (resizes) (cells * from / to).roundToInt().coerceIn(min, max) else plain
        return Span(
            axis(limits.horizontal, span.x, fromWidth, cellWidth, minW(info, cellWidth, columns), limits.maxW, added.x),
            axis(limits.vertical, span.y, fromHeight, cellHeight, minH(info, cellHeight, rows), limits.maxH, added.y),
        )
    }

    private fun minCells(minResizePx: Int, minPx: Int, cell: Float, grid: Int): Int {
        val density = context.resources.displayMetrics.density
        val px = minResizePx.takeIf { it > 0 }?.coerceAtMost(minPx) ?: minPx
        return ceil((px / density + 2 * PADDING_DP) / cell).toInt().coerceIn(1, grid)
    }

    private fun minW(info: AppWidgetProviderInfo, cell: Float, columns: Int) = minCells(info.minResizeWidth, info.minWidth, cell, columns)

    private fun minH(info: AppWidgetProviderInfo, cell: Float, rows: Int) = minCells(info.minResizeHeight, info.minHeight, cell, rows)

    /** The options telling a provider its size: [span] cells of [cellWidth] × [cellHeight] dp less the padding. */
    fun sizeOptions(span: Span, cellWidth: Float, cellHeight: Float): Bundle {
        val size = sizeOf(span, cellWidth, cellHeight)
        return Bundle().apply {
            putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(size))
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, size.width.toInt())
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, size.width.toInt())
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, size.height.toInt())
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, size.height.toInt())
        }
    }

    companion object {
        /** A widget fills its cells less this on each side: none, as Launcher3 without spacing between cells (owner, 9 Dec 2026: widgets as roomy as the system's; SPEC §11.4 had 6 dp). */
        const val PADDING_DP = 0f

        fun sizeOf(span: Span, cellWidth: Float, cellHeight: Float) =
            SizeF(span.x * cellWidth - 2 * PADDING_DP, span.y * cellHeight - 2 * PADDING_DP)
    }
}

/** The host making [LauncherWidgetView]s, so a widget that fails to show is known (SPEC §11.4). */
class LauncherWidgetHost(context: Context) : AppWidgetHost(context, HOST_ID) {
    override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView =
        LauncherWidgetView(context)

    /** The views made for an activity that is gone: the host lets go of them (and of the activity). */
    fun forgetViews() = clearViews()

    private companion object {
        /** The host's id among the launcher's (LOGIKA §16). */
        const val HOST_ID = 1024
    }
}

/** A widget's view; [failed] once its content couldn't be made (the home screen shows its own frame instead). */
/**
 * A widget's view without the framework's default 8 dp padding (`AppWidgetHostView.setAppWidget` adds it): the launcher
 * sizes widgets itself, as Launcher3 does (`NavigableAppWidgetHostView`), so a widget fills its cells (owner,
 * 9 Dec 2026: widgets as roomy as the system's).
 */
open class UnpaddedWidgetView(context: Context) : AppWidgetHostView(context) {
    private var keepPadding = false

    override fun setAppWidget(appWidgetId: Int, info: AppWidgetProviderInfo?) {
        keepPadding = true
        try {
            super.setAppWidget(appWidgetId, info)
        } finally {
            keepPadding = false
        }
    }

    override fun setPadding(left: Int, top: Int, right: Int, bottom: Int) {
        if (!keepPadding) super.setPadding(left, top, right, bottom)
    }
}

class LauncherWidgetView(context: Context) : UnpaddedWidgetView(context) {
    var failed by mutableStateOf(false)
        private set

    override fun updateAppWidget(remoteViews: android.widget.RemoteViews?) {
        failed = false
        super.updateAppWidget(remoteViews)
    }

    override fun getErrorView(): View {
        failed = true
        return super.getErrorView()
    }
}
