package sh.hnet.launcher.ui

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** Pages of the settings' one back stack: the Settings root and what opens over it. The home screen is not among them (it is an activity of its own). */
@Serializable
sealed interface Screen : NavKey {
    @Serializable data object Settings : Screen
    @Serializable data object SettingsDrawer : Screen
    @Serializable data object SettingsHome : Screen
    @Serializable data object SettingsIcons : Screen
    @Serializable data object SettingsHidden : Screen
    @Serializable data object SettingsHideApp : Screen
    @Serializable data object SettingsPrivateSpace : Screen
    @Serializable data object SettingsLanguage : Screen
    @Serializable data object SettingsBackup : Screen
    @Serializable data object SettingsReset : Screen
    @Serializable data object SettingsAbout : Screen
    @Serializable data object SettingsWhatsNew : Screen
    @Serializable data object SettingsLicense : Screen
    @Serializable data object SettingsLicenses : Screen
}
