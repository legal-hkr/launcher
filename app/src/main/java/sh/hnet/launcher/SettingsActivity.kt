package sh.hnet.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
        setContent {
            LauncherTheme { SettingsApp(onClose = ::finish) }
        }
    }
}
