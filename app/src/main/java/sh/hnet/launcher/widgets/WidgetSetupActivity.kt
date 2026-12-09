package sh.hnet.launcher.widgets

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.os.UserHandle
import sh.hnet.launcher.LauncherApplication

/**
 * Adding a widget (SPEC §11.2, LOGIKA §16), without a screen of its own: the system's permission when it is needed,
 * then the provider's configuration when it has one; the outcome goes to the home screen's model. A plain `Activity`:
 * the configuration starts only through `AppWidgetHost.startAppWidgetConfigureActivityForResult`, whose result comes
 * to `onActivityResult` – the platform's, not the deprecated one of androidx's `ComponentActivity`.
 */
class WidgetSetupActivity : Activity() {
    private val app get() = application as LauncherApplication
    private var itemId = 0L
    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var reported = false

    /** When the configuration was started: a cancel right after it is a configuration that opened in a task of its own. */
    private var configureStarted = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        itemId = intent.getLongExtra(EXTRA_ITEM, 0L)
        appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        // Come back in a new process (the launcher was killed while the configuration showed): the model is started
        // here, sparing this widget's draft, so the outcome still finds it
        app.home.addingWidget(itemId)
        app.apps.start()
        app.home.start()
        // Recreated (the configuration was shown over it): the step under way goes on, its result comes here
        if (savedInstanceState != null) {
            configureStarted = savedInstanceState.getLong(STATE_CONFIGURE_STARTED)
            return
        }
        val provider = intent.getParcelableExtra(EXTRA_PROVIDER, ComponentName::class.java)
        val user = intent.getParcelableExtra(EXTRA_USER, UserHandle::class.java)
        val options = intent.getBundleExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS)
        if (provider == null || user == null || appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return finishWith(WidgetOutcome.CANCELLED)
        val manager = app.widgets.manager
        if (manager.bindAppWidgetIdIfAllowed(appWidgetId, user, provider, options)) {
            configure()
        } else {
            // The system's dialog, once per app until "Always allow" (SPEC §11.2)
            val bind = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, user)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS, options)
            try {
                startActivityForResult(bind, REQUEST_BIND)
            } catch (_: ActivityNotFoundException) {
                finishWith(WidgetOutcome.REFUSED)
            }
        }
    }

    /** The provider's configuration, unless it has none or says it is optional. */
    private fun configure() {
        val info = app.widgets.info(appWidgetId) ?: return finishWith(WidgetOutcome.CANCELLED)
        val optional = info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        if (info.configure == null || optional) return finishWith(WidgetOutcome.ADDED)
        try {
            configureStarted = SystemClock.elapsedRealtime()
            app.widgets.host.startAppWidgetConfigureActivityForResult(this, appWidgetId, 0, REQUEST_CONFIGURE, null)
        } catch (_: ActivityNotFoundException) {
            finishWith(WidgetOutcome.CANCELLED)
        } catch (_: SecurityException) {
            finishWith(WidgetOutcome.CANCELLED)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        when (requestCode) {
            REQUEST_BIND -> if (resultCode == RESULT_OK) configure() else finishWith(WidgetOutcome.REFUSED)
            // A configuration in a task of its own (singleTask, its own affinity) answers "cancelled" at once and goes on
            // there: the widget stays, and the provider updates it once configured
            REQUEST_CONFIGURE -> {
                val atOnce = SystemClock.elapsedRealtime() - configureStarted < IMMEDIATE_CANCEL_MS
                finishWith(if (resultCode == RESULT_OK || atOnce) WidgetOutcome.ADDED else WidgetOutcome.CANCELLED)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(STATE_CONFIGURE_STARTED, configureStarted)
    }

    override fun onDestroy() {
        // Gone before an outcome (the home task cleared by Home while the configuration showed): no widget
        if (isFinishing && !reported) report(WidgetOutcome.CANCELLED)
        super.onDestroy()
    }

    private fun finishWith(outcome: WidgetOutcome) {
        report(outcome)
        finish()
    }

    private fun report(outcome: WidgetOutcome) {
        if (reported) return
        reported = true
        app.home.widgetAdded(itemId, appWidgetId, outcome)
    }

    companion object {
        private const val EXTRA_ITEM = "sh.hnet.launcher.extra.ITEM"
        private const val EXTRA_PROVIDER = "sh.hnet.launcher.extra.PROVIDER"
        private const val EXTRA_USER = "sh.hnet.launcher.extra.USER"
        private const val REQUEST_BIND = 1
        private const val REQUEST_CONFIGURE = 2
        private const val STATE_CONFIGURE_STARTED = "configure_started"
        private const val IMMEDIATE_CANCEL_MS = 1000L

        fun intent(context: Context, itemId: Long, appWidgetId: Int, provider: WidgetProvider, options: Bundle): Intent =
            Intent(context, WidgetSetupActivity::class.java)
                .putExtra(EXTRA_ITEM, itemId)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                .putExtra(EXTRA_PROVIDER, provider.component)
                .putExtra(EXTRA_USER, provider.user)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS, options)
    }
}
