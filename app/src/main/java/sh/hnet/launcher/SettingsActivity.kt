package sh.hnet.launcher

import android.os.Bundle
import sh.hnet.launcher.ui.Screen
import android.content.Intent
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import sh.hnet.launcher.ui.components.LocalIconShape
import sh.hnet.launcher.about.WhatsNew
import sh.hnet.launcher.ui.SettingsApp
import sh.hnet.launcher.ui.theme.LauncherTheme

/**
 * The launcher's settings in a task of their own (as Launcher3's), opened from the home screen or from the system's
 * app info (APPLICATION_PREFERENCES). Back from their root closes them and the home screen is there, untouched.
 */
class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) WhatsNew.recordStart(this)
        // Opened from the system's app info the home screen may not have run in this process: Settings › Home screen
        // needs the layout (the grid, Reset layout) and Icons the apps (the preview)
        val app = application as LauncherApplication
        app.apps.start()
        app.home.start()
        setContent {
            LauncherTheme {
                val shape by app.preferences.iconShape.collectAsStateWithLifecycle(IconShape.CIRCLE)
                // Opened on a page (the wizard's last step): that page over the root
                val start = when (intent?.getStringExtra(EXTRA_PAGE)) {
                    PAGE_HIDDEN -> Screen.SettingsHidden
                    PAGE_PRIVATE_SPACE -> Screen.SettingsPrivateSpace
                    else -> null
                }
                CompositionLocalProvider(LocalIconShape provides shape) { SettingsApp(onClose = ::finish, start = start) }
            }
        }
    }

    companion object {
        private const val EXTRA_PAGE = "sh.hnet.launcher.PAGE"
        const val PAGE_HIDDEN = "hidden"
        const val PAGE_PRIVATE_SPACE = "private_space"

        /** The settings, opened on [page] ([PAGE_HIDDEN], [PAGE_PRIVATE_SPACE]) or on their root. */
        fun intent(context: Context, page: String? = null): Intent =
            Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply {
                // On that page even when the settings are open elsewhere (they are singleTop: the page is read at creation)
                page?.let { putExtra(EXTRA_PAGE, it).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK) }
            }
    }

    override fun onStop() {
        // A grid or dock change made here is on disk before the process may go
        (application as LauncherApplication).home.flush()
        super.onStop()
    }
}
