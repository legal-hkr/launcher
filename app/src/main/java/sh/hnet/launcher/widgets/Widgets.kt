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

    /** A bound widget's provider, or null (unbound, or its provider gone while the package stays). */
    fun info(appWidgetId: Int): AppWidgetProviderInfo? = manager.getAppWidgetInfo(appWidgetId)

    /** Every provider of [users] for the home screen. */
    fun providers(users: Map<Profile, UserHandle>): List<WidgetProvider> = users.flatMap { (profile, user) ->
        manager.getInstalledProvidersForProfile(user)
            .filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }
            .map { WidgetProvider(it, profile, user) }
    }

    /**
     * The provider's size in cells of [cellWidth] × [cellHeight] dp (LOGIKA §16): its target cells when it gives them,
     * else its minimum size with the 6 dp padding on each side; never past the grid.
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
        /** A widget fills its cells less this on each side (SPEC §11.4). */
        const val PADDING_DP = 6f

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
class LauncherWidgetView(context: Context) : AppWidgetHostView(context) {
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
