package sh.hnet.launcher.apps

import android.app.ActivityOptions
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.view.View
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** One launcher activity as the drawer shows it. [stamp] changes whenever its package is loaded again, so icons cached for an older version are not used. */
class AppEntry(
    val key: AppKey,
    val label: String,
    val user: UserHandle,
    val info: LauncherActivityInfo,
    val stamp: Long,
)

/** Every profile's apps; [loaded] is false until the first load is done (the drawer shows nothing rather than an empty list). */
data class AppList(
    val loaded: Boolean = false,
    val users: Map<Profile, UserHandle> = emptyMap(),
    val apps: Map<Profile, List<AppEntry>> = emptyMap(),
) {
    fun of(profile: Profile): List<AppEntry> = apps[profile].orEmpty()

    fun find(key: AppKey): AppEntry? = apps[key.profile]?.firstOrNull { it.key == key }
}

/**
 * The only place that talks to the system about apps (LOGIKA §5): the profiles, their launcher activities and the
 * changes to them. Changes arrive by [LauncherApps.Callback] and the profile broadcasts and are applied one at a time
 * on a single worker, so [apps] always holds one consistent list.
 */
class AppRepository(private val context: Context, private val scope: CoroutineScope) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val worker = Dispatchers.Default.limitedParallelism(1)
    private val _apps = MutableStateFlow(AppList())
    val apps: StateFlow<AppList> = _apps.asStateFlow()
    private var started = false

    /** Starts loading and listening; once per process, called by the home screen. */
    fun start() {
        if (started) return
        started = true
        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
        val profileChanges = IntentFilter().apply {
            listOf(
                Intent.ACTION_PROFILE_ADDED, Intent.ACTION_PROFILE_REMOVED,
                Intent.ACTION_PROFILE_AVAILABLE, Intent.ACTION_PROFILE_UNAVAILABLE,
                Intent.ACTION_PROFILE_ACCESSIBLE, Intent.ACTION_PROFILE_INACCESSIBLE,
                Intent.ACTION_MANAGED_PROFILE_ADDED, Intent.ACTION_MANAGED_PROFILE_REMOVED,
                Intent.ACTION_MANAGED_PROFILE_AVAILABLE, Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE,
                // The apps' labels are in the phone's language: LauncherApps sends nothing when it changes
                Intent.ACTION_LOCALE_CHANGED,
            ).forEach(::addAction)
        }
        // System broadcasts only; the flag keeps every other app out
        context.registerReceiver(profileReceiver, profileChanges, Context.RECEIVER_NOT_EXPORTED)
        reloadAll()
    }

    /**
     * Opens [entry] from an icon at [bounds] (in [view]'s window): the app's window grows from the icon. Throws what
     * the system throws (the app has just gone, or its activity is disabled); the caller reports it.
     */
    fun launch(entry: AppEntry, view: View, bounds: Rect) {
        val options = ActivityOptions.makeScaleUpAnimation(view, bounds.left, bounds.top, bounds.width(), bounds.height()).toBundle()
        launcherApps.startMainActivity(entry.info.componentName, entry.user, bounds, options)
    }

    /**
     * Called when the home screen comes back: the profiles are looked at again, since what the launcher may see changes
     * with the home role (a profile's type is known only to the home app) and nothing announces that.
     */
    fun checkProfiles() = scope.launch(worker) {
        if (started && profiles() != _apps.value.users) reloadAll()
    }

    private fun reloadAll() = scope.launch(worker) {
        val users = profiles()
        // Entries that were already there keep their stamp: their icons stay cached (a language change reloads only labels)
        val before = _apps.value.apps.values.flatten().associate { it.key to it.stamp }
        val apps = users.mapValues { (profile, user) -> load(null, user, profile, before) }
        _apps.value = AppList(loaded = true, users = users, apps = apps)
    }

    private fun reloadPackage(packageName: String, user: UserHandle) = scope.launch(worker) {
        val current = _apps.value
        val profile = current.users.entries.firstOrNull { it.value == user }?.key ?: return@launch
        val others = current.of(profile).filter { it.key.packageName != packageName }
        val fresh = load(packageName, user, profile)
        _apps.value = current.copy(apps = current.apps + (profile to others + fresh))
    }

    /** The profiles the launcher shows, by type: the main user, a work profile, Private Space (only with its permission, stage 5). */
    private fun profiles(): Map<Profile, UserHandle> {
        val found = launcherApps.profiles.mapNotNull { user -> profileOf(user)?.let { it to user } }
        // One profile per type; a guessed work profile never pushes out a known one
        return found.groupBy({ it.first }, { it.second }).mapValues { (_, users) -> users.first() }
    }

    private fun profileOf(user: UserHandle): Profile? {
        if (user == Process.myUserHandle()) return Profile.MAIN
        val type = try {
            launcherApps.getLauncherUserInfo(user)?.userType
        } catch (_: SecurityException) {
            null
        }
        return when (type) {
            UserManager.USER_TYPE_PROFILE_PRIVATE -> Profile.PRIVATE
            UserManager.USER_TYPE_PROFILE_MANAGED -> Profile.WORK
            // Without the details (not the home app yet), the other profiles a launcher sees are work profiles
            null -> Profile.WORK
            // A clone profile and others: not shown (LOGIKA §3.1)
            else -> null
        }
    }

    private fun load(packageName: String?, user: UserHandle, profile: Profile, stamps: Map<AppKey, Long> = emptyMap()): List<AppEntry> {
        val activities = try {
            launcherApps.getActivityList(packageName, user)
        } catch (_: SecurityException) {
            // The profile is being removed
            emptyList()
        }
        val stamp = System.nanoTime()
        return activities.map { info ->
            val key = AppKey(info.componentName.flattenToString(), profile)
            AppEntry(
                key = key,
                label = info.label.toString().trim(),
                user = user,
                info = info,
                stamp = stamps[key] ?: stamp,
            )
        }
    }

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageAdded(packageName: String, user: UserHandle) { reloadPackage(packageName, user) }
        override fun onPackageChanged(packageName: String, user: UserHandle) { reloadPackage(packageName, user) }
        override fun onPackageRemoved(packageName: String, user: UserHandle) { reloadPackage(packageName, user) }
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
            packageNames.forEach { reloadPackage(it, user) }
        }
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
            packageNames.forEach { reloadPackage(it, user) }
        }
    }

    private val profileReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            reloadAll()
        }
    }
}
