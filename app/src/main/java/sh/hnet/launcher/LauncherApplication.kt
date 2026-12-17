package sh.hnet.launcher

import android.app.Application
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import sh.hnet.launcher.apps.AppRepository
import sh.hnet.launcher.backup.BackupManager
import sh.hnet.launcher.data.RecentAppsStore
import sh.hnet.launcher.icons.IconCache
import sh.hnet.launcher.layout.HomeModel
import sh.hnet.launcher.notifications.Notifications
import sh.hnet.launcher.widgets.Widgets

/** The launcher's state lives in the process, not in an activity (LOGIKA §1): the home screen and the settings share it. */
class LauncherApplication : Application() {
    /** Work that outlives a screen; lives as long as the process. */
    val appScope = CoroutineScope(SupervisorJob())

    val preferences: Preferences by lazy { Preferences(this) }

    val apps: AppRepository by lazy { AppRepository(this, appScope) }

    val icons: IconCache by lazy { IconCache(this) }

    val recents: RecentAppsStore by lazy { RecentAppsStore(File(filesDir, "recent.json"), appScope) }

    val widgets: Widgets by lazy { Widgets(this) }

    val home: HomeModel by lazy { HomeModel(this, appScope, apps, preferences, widgets) }

    val notifications: Notifications by lazy { Notifications(this) }

    val backup: BackupManager by lazy { BackupManager(this, getSharedPreferences("backup_stamps", MODE_PRIVATE)) }
}
