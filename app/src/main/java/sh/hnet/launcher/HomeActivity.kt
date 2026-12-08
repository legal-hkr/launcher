package sh.hnet.launcher

import android.app.ActivityManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import java.util.function.Consumer
import kotlinx.coroutines.flow.MutableSharedFlow
import sh.hnet.launcher.about.WhatsNew
import sh.hnet.launcher.ui.home.HomeScreen
import sh.hnet.launcher.ui.theme.LauncherTheme

/**
 * The home screen: the activity the system starts for Home (category HOME), drawn over the wallpaper. It never
 * hosts the settings – they run in [SettingsActivity], a task of their own, so Home always comes back to this
 * screen as it was left.
 */
class HomeActivity : ComponentActivity() {
    /** For each Home press: whether this screen was in front (then it closes what is open with motion) or not (at once). */
    private val homePresses = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)

    /** Cross-window blur (SPEC §6.2): off on weak GPUs, in battery saver, by a developer option and on low-RAM devices. */
    private val blurSupported = mutableStateOf(false)
    private val blurListener = Consumer<Boolean> { enabled ->
        blurSupported.value = enabled && !getSystemService(ActivityManager::class.java).isLowRamDevice
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Transparent bars with light icons over the wallpaper until the wallpaper's own colors decide (stage 2)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) WhatsNew.recordStart(this)
        (application as LauncherApplication).apps.start()
        // Called at once with the current state, then on every change
        windowManager.addCrossWindowBlurEnabledListener(mainExecutor, blurListener)
        // Back on the home screen goes nowhere: finishing the activity would only make the system start it again
        onBackPressedDispatcher.addCallback(this) {}
        setContent {
            LauncherTheme {
                HomeScreen(
                    blurSupported = blurSupported.value,
                    homePresses = homePresses,
                    onWindowBlur = { window.setBackgroundBlurRadius(it) },
                    onSheetOver = ::setLightBars,
                    onOpenSettings = ::openSettings,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        (application as LauncherApplication).apps.onHomeResumed()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN) homePresses.tryEmit(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    override fun onDestroy() {
        windowManager.removeCrossWindowBlurEnabledListener(blurListener)
        super.onDestroy()
    }

    /** Dark bar icons while a light sheet covers the bars; light ones over the wallpaper. */
    private fun setLightBars(light: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
