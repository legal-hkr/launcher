package sh.hnet.launcher.ui.pin

import sh.hnet.launcher.ui.components.LocalThemedIcons
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.pm.LauncherApps
import android.os.Bundle
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import sh.hnet.launcher.LauncherApplication
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.Profile
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.ShortcutEntry
import sh.hnet.launcher.ui.components.LocalIconShape
import sh.hnet.launcher.ui.components.ShortcutIcon
import sh.hnet.launcher.ui.home.SHORTCUT_BADGE
import sh.hnet.launcher.ui.home.WidgetPreviewContent
import sh.hnet.launcher.ui.theme.LauncherTheme
import sh.hnet.launcher.widgets.Span
import sh.hnet.launcher.widgets.WidgetProvider
import sh.hnet.launcher.widgets.Widgets
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * An app asks to put a shortcut or a widget on the home screen (SPEC §11.7, LOGIKA §16): a sheet over the app with
 * the question, what it is ("Music, widget 4 × 1" / "Music, shortcut") and its preview; Add accepts it and puts it in
 * the first free place (the home screen says where when it shows next), Cancel or a swipe away refuses it.
 */
class PinRequestActivity : ComponentActivity() {
    private val app get() = application as LauncherApplication

    private companion object {
        const val SAVED_ID = "pin_widget_id"
        const val SAVED_SPAN_X = "pin_widget_span_x"
        const val SAVED_SPAN_Y = "pin_widget_span_y"
        const val SAVED_ANSWER = "pin_widget_answer"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        app.apps.start()
        app.home.start()
        // Recreated (a rotation, a process death) while the system asked for the bind permission
        savedInstanceState?.takeIf { it.containsKey(SAVED_ID) }?.let { saved ->
            restored = Restored(saved.getInt(SAVED_ID), Span(saved.getInt(SAVED_SPAN_X), saved.getInt(SAVED_SPAN_Y)))
            if (saved.containsKey(SAVED_ANSWER)) restoredAnswer = saved.getBoolean(SAVED_ANSWER)
        }
        val request = getSystemService(LauncherApps::class.java).getPinItemRequest(intent)
        if (request == null || !request.isValid) {
            // The request gone meanwhile: the id taken for it goes too
            restored?.let { app.widgets.delete(it.appWidgetId) }
            return finish()
        }
        // The apps (whose profile it is) and the layout (where it goes) first: at a cold start they are being read
        lifecycleScope.launch {
            app.apps.apps.first { it.loaded }
            app.home.layout.filterNotNull().first()
            show(request)
        }
    }

    private fun show(request: LauncherApps.PinItemRequest) {
        restored?.let { saved ->
            restored = null
            val info = request.getAppWidgetProviderInfo(this)
            val profile = info?.let { profileOf(it.profile) }
            if (info == null || profile == null) {
                app.widgets.delete(saved.appWidgetId)
                return finish()
            }
            val pin = Pin.Widget(WidgetProvider(info, profile, info.profile), null, null, "")
            pending = Pending(request, pin, saved.span, saved.appWidgetId, ::finish)
            // The permission's answer came before the apps and the layout were read
            restoredAnswer?.let { granted -> bound(granted) }
            return
        }
        val pin = when (request.requestType) {
            LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT -> request.shortcutInfo?.let { info ->
                val profile = profileOf(info.userHandle) ?: return finish()
                val entry = app.apps.entryOf(info, profile)
                val owner = entry.app?.let { app.apps.apps.value.find(it) }
                Pin.Shortcut(entry, owner, owner?.label ?: info.`package`)
            }
            LauncherApps.PinItemRequest.REQUEST_TYPE_APPWIDGET -> request.getAppWidgetProviderInfo(this)?.let { info ->
                val profile = profileOf(info.profile) ?: return finish()
                // The app's own preview, when it sent one
                val preview = request.extras?.getParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, RemoteViews::class.java)
                val owner = app.apps.apps.value.of(profile).firstOrNull { it.key.packageName == info.provider.packageName }
                Pin.Widget(WidgetProvider(info, profile, info.profile), preview, owner, info.activityInfo.applicationInfo.loadLabel(packageManager).toString())
            }
            else -> null
        } ?: return finish()
        setContent {
            LauncherTheme {
                // Known before the sheet shows: what is added is shown as it will look on the home screen
                val shape by app.preferences.iconShape.collectAsStateWithLifecycle(null)
                val themed by app.preferences.themedIcons.collectAsStateWithLifecycle(null)
                val shapeNow = shape
                val themedNow = themed
                if (shapeNow != null && themedNow != null) {
                    CompositionLocalProvider(LocalIconShape provides shapeNow, LocalThemedIcons provides themedNow) {
                        PinSheet(pin, onAdd = { done -> add(request, pin, done) }, onCancel = ::finish)
                    }
                }
            }
        }
    }

    /**
     * The profile of [user]; none for the private space – nothing of it goes to the home screen (LOGIKA §18.6). The
     * system already sends no pin requests from it (its items are restricted on the home screen), so this only guards.
     */
    private fun profileOf(user: android.os.UserHandle): Profile? =
        app.apps.apps.value.users.entries.firstOrNull { it.value == user }?.key?.takeIf { it != Profile.PRIVATE }

    /** Add (SPEC §11.7): a shortcut is accepted at once; a widget is bound first (accepting binds nothing), then accepted. */
    private fun add(request: LauncherApps.PinItemRequest, pin: Pin, then: () -> Unit) {
        when (pin) {
            is Pin.Shortcut -> {
                if (request.isValid && request.accept()) app.home.pinnedAdded(app.home.addShortcut(pin.entry))
                then()
            }
            is Pin.Widget -> {
                val span = spanOf(pin.provider.info)
                val appWidgetId = app.widgets.allocate()
                val options = app.widgets.sizeOptions(span, app.home.cells.width, app.home.cells.height)
                pending = Pending(request, pin, span, appWidgetId, then)
                if (app.widgets.manager.bindAppWidgetIdIfAllowed(appWidgetId, pin.provider.user, pin.provider.component, options)) {
                    bound(true)
                } else {
                    // The system's permission, once per app until "Always allow" (as when adding from the picker)
                    val bind = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, pin.provider.component)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, pin.provider.user)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS, options)
                    try {
                        bindLauncher.launch(bind)
                    } catch (_: ActivityNotFoundException) {
                        bound(false)
                    }
                }
            }
        }
    }

    /** A widget being added from the request, waiting for the system's permission. */
    private class Pending(val request: LauncherApps.PinItemRequest, val pin: Pin.Widget, val span: Span, val appWidgetId: Int, val then: () -> Unit)

    private var pending: Pending? = null

    /** The widget id and span a recreated activity was waiting with, until the apps and the layout are read. */
    private class Restored(val appWidgetId: Int, val span: Span)

    private var restored: Restored? = null
    private var restoredAnswer: Boolean? = null

    private val bindLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val granted = result.resultCode == RESULT_OK
        if (pending == null && restored != null) restoredAnswer = granted else bound(granted)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        (pending?.let { Restored(it.appWidgetId, it.span) } ?: restored)?.let { waiting ->
            outState.putInt(SAVED_ID, waiting.appWidgetId)
            outState.putInt(SAVED_SPAN_X, waiting.span.x)
            outState.putInt(SAVED_SPAN_Y, waiting.span.y)
            // The answer already given, while the apps and the layout are still being read
            if (pending == null) restoredAnswer?.let { outState.putBoolean(SAVED_ANSWER, it) }
        }
    }

    private fun bound(granted: Boolean) {
        val widget = pending ?: return
        pending = null
        val accepted = granted && widget.request.isValid &&
            widget.request.accept(Bundle().apply { putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, widget.appWidgetId) })
        if (accepted) {
            app.home.pinnedAdded(app.home.addPinnedWidget(widget.pin.provider, widget.span, widget.appWidgetId))
        } else {
            app.widgets.delete(widget.appWidgetId)
        }
        widget.then()
    }

    override fun onStop() {
        // What was added is on disk before this process (in the background now) may go
        app.home.flush()
        super.onStop()
    }

    private fun spanOf(info: AppWidgetProviderInfo): Span {
        val (cellWidth, cellHeight, columns, rows) = app.home.cells
        return app.widgets.span(info, cellWidth, cellHeight, columns, rows)
    }

    /** What is asked for, with its app's icon entry (when it has one) and name, found before the sheet shows. */
    private sealed interface Pin {
        val owner: AppEntry?
        val appLabel: String

        class Shortcut(val entry: ShortcutEntry, override val owner: AppEntry?, override val appLabel: String) : Pin
        class Widget(val provider: WidgetProvider, val preview: RemoteViews?, override val owner: AppEntry?, override val appLabel: String) : Pin
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun PinSheet(pin: Pin, onAdd: (then: () -> Unit) -> Unit, onCancel: () -> Unit) {
        val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
        val scope = rememberCoroutineScope()
        fun leave(then: () -> Unit) {
            scope.launch {
                sheetState.hide()
                then()
            }
        }
        ModalBottomSheet(onDismissRequest = onCancel, sheetState = sheetState) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
                Text(stringResource(R.string.title_pin), style = MaterialTheme.typography.headlineSmall)
                val appLabel = pin.appLabel
                val supporting = when (pin) {
                    is Pin.Shortcut -> stringResource(R.string.label_pin_shortcut, appLabel)
                    is Pin.Widget -> spanOf(pin.provider.info).let { stringResource(R.string.label_pin_widget, appLabel, it.x, it.y) }
                }
                Text(supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when (pin) {
                        is Pin.Shortcut -> {
                            ShortcutIcon(pin.entry, pin.owner, 56.dp, MaterialTheme.colorScheme.surfaceContainerHighest, badge = 56.dp * SHORTCUT_BADGE)
                        }
                        is Pin.Widget -> {
                            val (cellWidth, cellHeight) = app.home.cells
                            val size = Widgets.sizeOf(spanOf(pin.provider.info), cellWidth, cellHeight)
                            val width = size.width.dp
                            val height = size.height.dp
                            val fit = minOf(1f, maxWidth / width, 200.dp / height)
                            Box(Modifier.size(width * fit, height * fit), contentAlignment = Alignment.Center) {
                                WidgetPreviewContent(pin.provider, pin.owner, width, height, fit, pin.preview)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    OutlinedButton(onClick = { leave(onCancel) }, modifier = Modifier.height(40.dp)) { Text(stringResource(R.string.button_cancel)) }
                    // Added at once (a swipe during the sheet's going mustn't refuse it), then the sheet goes
                    Button(onClick = { onAdd { leave(::finish) } }, modifier = Modifier.height(40.dp)) { Text(stringResource(R.string.button_add)) }
                }
            }
        }
    }
}
