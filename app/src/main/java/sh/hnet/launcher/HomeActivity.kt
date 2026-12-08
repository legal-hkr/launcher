package sh.hnet.launcher

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import sh.hnet.launcher.about.WhatsNew
import sh.hnet.launcher.ui.home.HomeScreen
import sh.hnet.launcher.ui.theme.LauncherTheme

/**
 * The home screen: the activity the system starts for Home (category HOME), drawn over the wallpaper. It never
 * hosts the settings – they run in [SettingsActivity], a task of their own, so Home always comes back to this
 * screen as it was left.
 */
class HomeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Transparent bars with light icons over the wallpaper until the wallpaper's own colors decide (later stage)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) WhatsNew.recordStart(this)
        // Back on the home screen goes nowhere: finishing the activity would only make the system start it again
        onBackPressedDispatcher.addCallback(this) {}
        setContent {
            LauncherTheme { HomeScreen(onOpenSettings = ::openSettings) }
        }
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
