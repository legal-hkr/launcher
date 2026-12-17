@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package sh.hnet.launcher.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import sh.hnet.launcher.R
import sh.hnet.launcher.about.WhatsNew
import sh.hnet.launcher.ui.settings.AboutScreen
import sh.hnet.launcher.ui.settings.AppLicenseScreen
import sh.hnet.launcher.ui.settings.DrawerSettingsScreen
import sh.hnet.launcher.ui.settings.HomeSettingsScreen
import sh.hnet.launcher.ui.settings.HiddenAppsScreen
import sh.hnet.launcher.ui.settings.PrivateSpaceScreen
import sh.hnet.launcher.ui.settings.HideAppScreen
import sh.hnet.launcher.ui.hidden.rememberHideApp
import sh.hnet.launcher.ui.settings.IconSettingsScreen
import sh.hnet.launcher.ui.settings.LanguageScreen
import sh.hnet.launcher.ui.settings.LicensesScreen
import sh.hnet.launcher.ui.settings.BackupScreen
import sh.hnet.launcher.ui.settings.ResetScreen
import sh.hnet.launcher.ui.settings.SettingsRootScreen
import sh.hnet.launcher.ui.settings.WhatsNewScreen

/**
 * The settings' shell: one back stack with the Settings root at its bottom and the pages over it, with Back; Back
 * from the root calls [onClose], which ends the settings' activity.
 */
@Composable
fun SettingsApp(onClose: () -> Unit, start: Screen? = null) {
    val context = LocalContext.current
    val stack = if (start == null) rememberNavBackStack(Screen.Settings) else rememberNavBackStack(Screen.Settings, start)
    val snackbars = remember { SnackbarHostState() }
    // Messages that outlive the page they came from (a backup saved as the page closes)
    val messageScope = rememberCoroutineScope()
    // Hiding from Settings › Hidden apps (its confirmation and its Undo live here, over every page)
    val hideApp = rememberHideApp(snackbars)

    // After an update, once: "Updated to x.y.z" with What's new, as in the family. Shown here until the home
    // screen's design says where a launcher announces it (the home screen itself has no snackbars yet)
    val updatedTo = stringResource(R.string.whats_new_updated_snackbar)
    val whatsNew = stringResource(R.string.whats_new_title)
    val appContext = context.applicationContext
    LaunchedEffect(Unit) {
        val version = WhatsNew.takeUpdateNotice(appContext) ?: return@LaunchedEffect
        if (snackbars.showSnackbar(updatedTo.format(version), actionLabel = whatsNew, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) {
            while (stack.size > 1) stack.removeAt(stack.lastIndex)
            stack.add(Screen.SettingsAbout)
            stack.add(Screen.SettingsWhatsNew)
        }
    }

    val motion = MaterialTheme.motionScheme
    val spatial: FiniteAnimationSpec<IntOffset> = motion.defaultSpatialSpec()
    val effects: FiniteAnimationSpec<Float> = motion.defaultEffectsSpec()
    val fastEffects: FiniteAnimationSpec<Float> = motion.fastEffectsSpec()
    val shift = with(LocalDensity.current) { 30.dp.roundToPx() }

    val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) else onClose() }
    val open: (Screen) -> Unit = { stack.add(it) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(Modifier.fillMaxSize()) {
            NavDisplay(
                backStack = stack,
                onBack = back,
                // Shared axis X between the pages
                transitionSpec = {
                    (slideInHorizontally(spatial) { shift } + fadeIn(effects)) togetherWith
                        (slideOutHorizontally(spatial) { -shift } + fadeOut(fastEffects))
                },
                popTransitionSpec = {
                    (slideInHorizontally(spatial) { -shift } + fadeIn(effects)) togetherWith
                        (slideOutHorizontally(spatial) { shift } + fadeOut(fastEffects))
                },
                predictivePopTransitionSpec = {
                    (slideInHorizontally(spatial) { -shift } + fadeIn(effects)) togetherWith
                        (slideOutHorizontally(spatial) { shift } + fadeOut(fastEffects))
                },
                entryProvider = entryProvider<NavKey> {
                    entry<Screen.Settings> {
                        SettingsRootScreen(
                            onBack = onClose,
                            onOpenDrawer = { open(Screen.SettingsDrawer) },
                            onOpenHome = { open(Screen.SettingsHome) },
                            onOpenIcons = { open(Screen.SettingsIcons) },
                            onOpenHidden = { open(Screen.SettingsHidden) },
                            onOpenPrivateSpace = { open(Screen.SettingsPrivateSpace) },
                            onOpenLanguage = { open(Screen.SettingsLanguage) },
                            onOpenBackup = { open(Screen.SettingsBackup) },
                            onOpenReset = { open(Screen.SettingsReset) },
                            onOpenAbout = { open(Screen.SettingsAbout) },
                        )
                    }
                    entry<Screen.SettingsDrawer> { DrawerSettingsScreen(onBack = back) }
                    entry<Screen.SettingsHome> { HomeSettingsScreen(onBack = back) }
                    entry<Screen.SettingsIcons> { IconSettingsScreen(onBack = back) }
                    entry<Screen.SettingsHidden> { HiddenAppsScreen(onBack = back, onHideApp = { open(Screen.SettingsHideApp) }) }
                    entry<Screen.SettingsHideApp> {
                        HideAppScreen(onBack = back, onHide = { entry ->
                            hideApp(entry)
                            back()
                        })
                    }
                    entry<Screen.SettingsPrivateSpace> { PrivateSpaceScreen(onBack = back) }
                    entry<Screen.SettingsLanguage> { LanguageScreen(onBack = back) }
                    entry<Screen.SettingsBackup> { BackupScreen(onBack = back, snackbars = snackbars, messageScope = messageScope) }
                    entry<Screen.SettingsReset> { ResetScreen(onBack = back) }
                    entry<Screen.SettingsAbout> {
                        AboutScreen(
                            onBack = back,
                            onOpenWhatsNew = { open(Screen.SettingsWhatsNew) },
                            onOpenLicense = { open(Screen.SettingsLicense) },
                            onOpenLicenses = { open(Screen.SettingsLicenses) },
                        )
                    }
                    entry<Screen.SettingsWhatsNew> { WhatsNewScreen(onBack = back) }
                    entry<Screen.SettingsLicense> { AppLicenseScreen(onBack = back) }
                    entry<Screen.SettingsLicenses> { LicensesScreen(onBack = back) }
                },
            )
            // One host for every page, above the system's navigation area
            SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) { data ->
                Snackbar(data, shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.padding(horizontal = 12.dp))
            }
        }
    }
}
