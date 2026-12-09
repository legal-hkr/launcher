package sh.hnet.launcher

import android.os.Bundle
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
                CompositionLocalProvider(LocalIconShape provides shape) { SettingsApp(onClose = ::finish) }
            }
        }
    }

    override fun onStop() {
        // A grid or dock change made here is on disk before the process may go
        (application as LauncherApplication).home.flush()
        super.onStop()
    }
}
