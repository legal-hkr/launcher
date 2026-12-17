package sh.hnet.launcher

import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import sh.hnet.launcher.ui.components.LocalIconStates
import sh.hnet.launcher.ui.components.IconStates
import androidx.compose.runtime.remember
import sh.hnet.launcher.ui.components.LocalNotificationDots
import sh.hnet.launcher.ui.components.NotificationDots
import sh.hnet.launcher.ui.components.LocalDrawerThemedIcons
import sh.hnet.launcher.ui.components.LocalThemedIcons
import android.app.ActivityManager
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.os.Handler
import android.os.Looper
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.compose.setContent

import sh.hnet.launcher.ui.welcome.wizardAt
import sh.hnet.launcher.ui.welcome.WizardStep
import sh.hnet.launcher.ui.welcome.WizardScreen
import sh.hnet.launcher.ui.settings.HomeRole
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import sh.hnet.launcher.ui.components.LocalIconShape
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

    /** The wallpaper says dark text reads better on it (SPEC §4.4); followed while the screen lives. */
    private val darkText = mutableStateOf(false)
    private val wallpaperColors = WallpaperManager.OnColorsChangedListener { colors, which ->
        if (which and WallpaperManager.FLAG_SYSTEM != 0) darkText.value = colors.supportsDarkText()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Transparent bars with light icons over the wallpaper until the wallpaper's own colors decide (stage 2)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) WhatsNew.recordStart(this)
        val app = application as LauncherApplication
        app.apps.start()
        app.home.start()
        val wallpapers = WallpaperManager.getInstance(this)
        // Off the main thread: the system may extract the colors for this call
        lifecycleScope.launch(Dispatchers.IO) {
            val dark = wallpapers.getWallpaperColors(WallpaperManager.FLAG_SYSTEM).supportsDarkText()
            withContext(Dispatchers.Main) { darkText.value = dark }
        }
        wallpapers.addOnColorsChangedListener(wallpaperColors, Handler(Looper.getMainLooper()))
        // Called at once with the current state, then on every change
        windowManager.addCrossWindowBlurEnabledListener(mainExecutor, blurListener)
        // Back on the home screen goes nowhere: finishing the activity would only make the system start it again
        onBackPressedDispatcher.addCallback(this) {}
        setContent {
            LauncherTheme {
                // The shape is known before the first icon is drawn: nothing changes shape at a cold start
                val shape by app.preferences.iconShape.collectAsStateWithLifecycle(null)
                // As the shape: themed icons known before the first icon is drawn (no colored icons first)
                val themed by app.preferences.themedIcons.collectAsStateWithLifecycle(null)
                val themedInDrawer by app.preferences.themedIconsInDrawer.collectAsStateWithLifecycle(null)
                // Notifications (SPEC §12): dots with the setting and access, the menu's notification with access
                val notified by app.notifications.byApp.collectAsStateWithLifecycle()
                val access by app.notifications.access.collectAsStateWithLifecycle()
                val dotsOn by app.preferences.notificationDots.collectAsStateWithLifecycle(true)
                val dots = remember(notified, access, dotsOn) { NotificationDots(if (access && dotsOn) notified.keys else emptySet()) }
                // Icon states (SPEC §4.6): paused profiles and installs under way
                // Only the paused profiles of the app list: not every package change at the root
                val paused by remember { app.apps.apps.map { it.paused }.distinctUntilChanged() }.collectAsStateWithLifecycle(emptySet())
                val installs by app.apps.installs.collectAsStateWithLifecycle()
                val states = remember(paused, installs) { IconStates(paused, installs, app.apps.installProgress) }
                val current = shape
                val home = themed
                val drawer = themedInDrawer
                // The first run (SPEC §18, LOGIKA §20.2): the wizard in the home screen's place until Done; only on a new
                // install – an update (a layout already there) never shows it ([D13])
                val wizard by remember { app.preferences.wizard.map { it.orEmpty() } }.collectAsStateWithLifecycle(null)
                val fresh by app.home.fresh.collectAsStateWithLifecycle()
                val wizardNow = wizard
                LaunchedEffect(wizardNow, fresh) {
                    val first = if (HomeRole.isHeld(this@HomeActivity) && app.notifications.access.value) WizardStep.BACKUP else WizardStep.ACCESS
                    when {
                        wizardNow == WIZARD_PENDING -> app.wizardAt(first)
                        wizardNow != "" -> Unit
                        fresh == false -> app.preferences.setWizard(WIZARD_DONE)
                        fresh == true -> app.wizardAt(first)
                    }
                }
                val step = wizardNow?.let { name -> WizardStep.entries.firstOrNull { it.name == name } }
                // A step this version doesn't know (a downgrade): the wizard counts as done, the home screen shows
                LaunchedEffect(wizardNow, step) {
                    if (wizardNow != null && wizardNow != "" && wizardNow != WIZARD_DONE && wizardNow != WIZARD_PENDING && step == null) app.preferences.setWizard(WIZARD_DONE)
                }
                val dark = isSystemInDarkTheme()
                LaunchedEffect(step != null, dark) { setLightBars(step != null && !dark) }
                if (current != null && home != null && drawer != null && step != null) {
                    CompositionLocalProvider(LocalIconShape provides current, LocalThemedIcons provides home, LocalDrawerThemedIcons provides (home && drawer), LocalNotificationDots provides dots, LocalIconStates provides states) {
                        WizardScreen(step, onStep = { next -> lifecycleScope.launch { app.wizardAt(next) } })
                    }
                } else if (current != null && home != null && drawer != null && wizardNow == WIZARD_DONE) {
                    CompositionLocalProvider(LocalIconShape provides current, LocalThemedIcons provides home, LocalDrawerThemedIcons provides (home && drawer), LocalNotificationDots provides dots, LocalIconStates provides states) {
                        HomeScreen(
                            blurSupported = blurSupported.value,
                            darkText = darkText.value,
                            homePresses = homePresses,
                            onWindowBlur = { window.setBackgroundBlurRadius(it) },
                            onSheetOver = ::setLightBars,
                            onOpenSettings = ::openSettings,
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        (application as LauncherApplication).apps.onHomeResumed()
        // Notification access is granted and taken away in the system's settings
        (application as LauncherApplication).notifications.refreshAccess()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN) homePresses.tryEmit(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    override fun onStart() {
        super.onStart()
        // The widgets get their updates while the home screen is started (LOGIKA §16)
        (application as LauncherApplication).widgets.host.startListening()
    }

    override fun onStop() {
        (application as LauncherApplication).widgets.host.stopListening()
        // What changed on the home screen is on disk before the process may go
        (application as LauncherApplication).home.flush()
        super.onStop()
    }

    override fun onDestroy() {
        // The process-wide host holds the widgets' views, made with this activity
        (application as LauncherApplication).widgets.host.forgetViews()
        WallpaperManager.getInstance(this).removeOnColorsChangedListener(wallpaperColors)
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

private fun WallpaperColors?.supportsDarkText(): Boolean = this != null && colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
