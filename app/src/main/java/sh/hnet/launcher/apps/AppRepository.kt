package sh.hnet.launcher.apps

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.SnapshotStateMap
import java.util.concurrent.atomic.AtomicBoolean
import android.content.pm.PackageInstaller
import android.graphics.Bitmap
import android.os.Build
import android.app.ActivityOptions
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.LauncherUserInfo
import android.content.IntentSender
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.net.Uri
import androidx.core.net.toUri
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.view.View
import android.provider.MediaStore
import android.provider.Telephony
import android.telecom.TelecomManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.hnet.launcher.search.SearchMatch

/** One launcher activity as the drawer shows it. [stamp] changes whenever its package is loaded again, so icons cached for an older version are not used. */
class AppEntry(
    val key: AppKey,
    val label: String,
    val user: UserHandle,
    val info: LauncherActivityInfo,
    val stamp: Long,
    /** Its package is on storage that isn't there now (an SD card taken out): kept, shown faded (SPEC §4.6). */
    val unavailable: Boolean = false,
) {
    private val flags = info.applicationInfo.flags

    /** Suspended by the system or a device policy (SPEC §4.6): shown gray, a tap lets the system say why. */
    val suspended: Boolean = flags and ApplicationInfo.FLAG_SUSPENDED != 0

    /** Archived (Android 15): listed while not installed for this user; a tap brings it back (SPEC §4.6). */
    val archived: Boolean = flags and ApplicationInfo.FLAG_INSTALLED == 0

    /** Under the system's App lock (Android 17 QPR2): a lock on its icon (owner, 9 Dec 2026). */
    val locked: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA &&
        Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.CINNAMON_BUN_2 && info.applicationInfo.isAppLockEnabled

    /** The same entry with its storage gone or back. */
    fun withUnavailable(gone: Boolean) = if (gone == unavailable) this else AppEntry(key, label, user, info, stamp, gone)

    /** [label] as search compares it, made once per load rather than per keystroke. */
    val searchLabel: String = SearchMatch.normalize(label)

    /** Whether Uninstall is offered: not for a system app, unless it was updated (then the system offers to remove the updates). */
    val canUninstall: Boolean = info.applicationInfo.flags.let { flags ->
        flags and ApplicationInfo.FLAG_SYSTEM == 0 || flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0
    }
}

/** An app shortcut as search shows it (SPEC §9.4): its labels, and [app], the activity it belongs to (for the badge). */
class ShortcutEntry(
    val key: ShortcutKey,
    val shortLabel: String,
    val longLabel: String,
    val app: AppKey?,
    val info: ShortcutInfo,
) {
    /** Both labels as search compares them, made once per load. */
    val searchLabels: List<String> = listOf(SearchMatch.normalize(shortLabel), SearchMatch.normalize(longLabel))
}

/** An app installed anew or removed in a profile (LOGIKA §14.1–14.2); updates are neither. */
sealed interface PackageEvent {
    val packageName: String
    val profile: Profile

    data class Installed(override val packageName: String, override val profile: Profile) : PackageEvent
    data class Removed(override val packageName: String, override val profile: Profile) : PackageEvent

    /** Back from the archive: its icons stay where they were, pointed at its launcher activity if that was renamed. */
    data class Unarchived(override val packageName: String, override val profile: Profile) : PackageEvent

    /** Updated, enabled or disabled: its launcher activities may be others now. */
    data class Changed(override val packageName: String, override val profile: Profile) : PackageEvent
}

/** The default apps the starting layout's dock is made of (LOGIKA §14.4); null where there is none. */
data class DefaultApps(val phone: String?, val sms: String?, val browser: String?, val camera: String?)

/**
 * The default apps for calls, SMS and the web, and the system apps with a launcher icon that answer the same while
 * another app is the default (SPEC §13.4) – packages of the personal profile. [signature] names the defaults: "Not
 * now" lasts until it changes.
 */
class Duplicates(val signature: String, val defaults: List<String>, val duplicates: List<String>, val replacing: List<String>, val labels: Map<String, String> = emptyMap())

/** The default browser (SPEC §9.6): its [label] from the system, and whether it takes searches (`ACTION_WEB_SEARCH`). */
data class Browser(val packageName: String, val label: String, val searches: Boolean)

/**
 * An app being installed or brought back from the archive (SPEC §4.6): its package, user and profile, the installer's
 * label and icon, and whether it is a first install (no icon of it yet). Its progress is apart
 * ([AppRepository.installProgress]): a ring redraws, nothing else recomposes.
 */
data class Install(val packageName: String, val user: UserHandle, val profile: Profile?, val label: String, val icon: Bitmap?, val isNew: Boolean)

/** A session waiting longer than this, never started, isn't shown (its installer died without abandoning it). */
private const val STALE_SESSION_MS = 24 * 60 * 60 * 1000L

/** An install's progress while it waits in the queue (an empty ring). */
const val QUEUED = -1f

/** The launcher's pinned shortcuts by key, and the profiles whose answer they are. */
class PinnedShortcuts(val found: Map<ShortcutKey, ShortcutEntry>, val answered: Set<Profile>)

/**
 * Starts what the system handed over as an intent sender (the private space's settings and store, LOGIKA §18.4) from
 * [context], an activity in front: on Android 16+ the sender's start is allowed as the launcher is visible.
 */
fun startInFront(context: Context, sender: IntentSender) {
    val options = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
        ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE).toBundle()
    } else {
        null
    }
    context.startIntentSender(sender, null, 0, 0, 0, options)
}

/** Private Space's state as the launcher shows it (LOGIKA §18.2). */
enum class PrivateState { LOCKED, UNLOCKING, UNLOCKED }

/**
 * The private space (LOGIKA §18): [locked] while its profile is in quiet mode; [ready] once it is unlocked and its apps
 * were read with it (until then, after the system lifted the quiet mode, it is unlocking); [entryHidden] when the
 * system's "Hide private space" is on (no tile in the drawer).
 */
data class PrivateSpace(val user: UserHandle, val locked: Boolean, val ready: Boolean, val entryHidden: Boolean) {
    val state: PrivateState get() = privateStateOf(locked, ready)
}

/**
 * The state shown for a space [locked] (in quiet mode) or not, [ready] (unlocked, its apps read) or not: the system's
 * credential screen leaves it locked until the system lifts the quiet mode ([D7]), so the launcher shows no
 * unlocking while that screen is up.
 */
fun privateStateOf(locked: Boolean, ready: Boolean): PrivateState = when {
    locked -> PrivateState.LOCKED
    !ready -> PrivateState.UNLOCKING
    else -> PrivateState.UNLOCKED
}

/** Every profile's apps; [loaded] is false until the first load is done (the drawer shows nothing rather than an empty list). */
data class AppList(
    val loaded: Boolean = false,
    val users: Map<Profile, UserHandle> = emptyMap(),
    val apps: Map<Profile, List<AppEntry>> = emptyMap(),
    /** Profiles that are paused (quiet mode): a paused work profile, a locked Private Space. */
    val paused: Set<Profile> = emptySet(),
    /** The private space, null when there is none or the system doesn't show it to the launcher (LOGIKA §18.1). */
    val privateSpace: PrivateSpace? = null,
) {
    fun of(profile: Profile): List<AppEntry> = apps[profile].orEmpty()

    fun find(key: AppKey): AppEntry? = apps[key.profile]?.firstOrNull { it.key == key }
}

/** The App lock's permission (`Manifest.permission.LOCK_APPS` is only in 37.2's SDK; the string works on every version). */
private const val LOCK_APPS = "android.permission.LOCK_APPS"

/** Shortcuts in an app's menu (SPEC §10.1: the system's per-activity limit, at most 4). */
private const val MAX_MENU_SHORTCUTS = 4

/**
 * The only place that talks to the system about apps (LOGIKA §5): the profiles, their launcher activities and the
 * changes to them. Changes arrive by [LauncherApps.Callback] and the profile broadcasts and are applied one at a time
 * on a single worker, so [apps] always holds one consistent list.
 */
class AppRepository(private val context: Context, private val scope: CoroutineScope) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)
    private val worker = Dispatchers.Default.limitedParallelism(1)
    private val _apps = MutableStateFlow(AppList())
    val apps: StateFlow<AppList> = _apps.asStateFlow()
    private var started = false

    private val _browser = MutableStateFlow<Browser?>(null)
    /** The default browser, null when there is none (the system would ask each time). Looked at again on resume and on package changes. */
    val browser: StateFlow<Browser?> = _browser.asStateFlow()

    private val _events = MutableSharedFlow<PackageEvent>(extraBufferCapacity = 64)
    /** Apps installed anew and removed, after the list already holds the change. */
    val events: SharedFlow<PackageEvent> = _events.asSharedFlow()

    /** The shortcuts of every app, loaded on the first search and kept until an app's shortcuts change (worker only). */
    private var shortcutCache: List<ShortcutEntry>? = null
    /** Whether the home role was there at the last resume (shortcuts need it). */
    private var hostSeen = false

    /** Whether LOCK_APPS was held when the apps were last read (worker only). */
    private var lockInfoSeen = false

    private val _installs = MutableStateFlow<Map<Pair<String, UserHandle>, Install>>(emptyMap())
    /** Apps being installed, updated or brought back from the archive, by package and user (worker's sessions). */
    val installs: StateFlow<Map<Pair<String, UserHandle>, Install>> = _installs.asStateFlow()

    /** Each install's progress 0…1, [QUEUED] while it waits; read where the rings are drawn. */
    val installProgress: SnapshotStateMap<Pair<String, UserHandle>, Float> = mutableStateMapOf()

    /** Streamed installs' loading progress below 1 (`onPackageLoadingProgressChanged`), by package and user (worker only). */
    private val loading = HashMap<Pair<String, UserHandle>, Float>()

    private val _shortcutsChanged = MutableStateFlow(0)
    /** Grows when any app's shortcuts change: an open search asks again. */
    val shortcutsChanged: StateFlow<Int> = _shortcutsChanged.asStateFlow()

    /** Starts loading and listening; once per process, called by the home screen. */
    fun start() {
        if (started) return
        started = true
        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
        // Archived apps: the launcher draws its own mark, not the system's cloud over the icon, and a tap brings the
        // app back at once, without the system's question first (SPEC §4.6, as Launcher3)
        launcherApps.setArchiveCompatibility(
            LauncherApps.ArchiveCompatibilityParams().apply {
                setEnableIconOverlay(false)
                setEnableUnarchivalConfirmation(false)
            },
        )
        launcherApps.registerPackageInstallerSessionCallback(context.mainExecutor, sessions)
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
     * Opens [entry] from an icon at [bounds] (in [view]'s window): the app's window grows from the icon; without bounds
     * (Enter in search) the system's own opening. Throws what the system throws (the app has just gone, or its
     * activity is disabled); the caller reports it.
     */
    fun launch(entry: AppEntry, view: View, bounds: Rect?) {
        launcherApps.startMainActivity(entry.info.componentName, entry.user, bounds, scaleUp(view, bounds))
    }

    private fun scaleUp(view: View, bounds: Rect?) = bounds?.takeIf { !it.isEmpty }?.let {
        ActivityOptions.makeScaleUpAnimation(view, it.left, it.top, it.width(), it.height()).toBundle()
    }

    /**
     * Called when the home screen comes back: the profiles are looked at again, since what the launcher may see changes
     * with the home role (a profile's type is known only to the home app) and nothing announces that.
     */
    fun onHomeResumed() = scope.launch(worker) {
        if (!started) return@launch
        if (profiles() != _apps.value.users) reloadAll()
        // The home role came meanwhile: the pinned shortcuts can be asked now
        val host = try {
            launcherApps.hasShortcutHostPermission()
        } catch (_: IllegalStateException) {
            false
        }
        if (host && !hostSeen) {
            _shortcutsChanged.value++
        }
        // The App lock's state is told only to the home app holding LOCK_APPS (granted with the role, after an update
        // a moment later): read the apps again when it comes after they were read
        if (context.checkSelfPermission(LOCK_APPS) == PackageManager.PERMISSION_GRANTED && !lockInfoSeen) reloadAll()
        hostSeen = host
        _browser.value = resolveBrowser()
        // The home role may have come or gone meanwhile (shortcuts need it), and nothing announces that
        shortcutCache = null
    }

    /** The default browser asked again (Settings › Home screen shows whether Internet search works); also before [start]. */
    fun refreshBrowser() = scope.launch(worker) {
        _browser.value = resolveBrowser()
        _browserChecked.value = true
    }

    private val _browserChecked = MutableStateFlow(false)
    /** Whether [browser] was asked at least once by [refreshBrowser]: until then null means "not known yet". */
    val browserChecked: StateFlow<Boolean> = _browserChecked.asStateFlow()

    /** The sheet closed: the next search asks the system again (LOGIKA §8.3). */
    fun forgetShortcuts() = scope.launch(worker) { shortcutCache = null }

    /**
     * Pauses or resumes [profile] (SPEC §6.5): `UserManager.requestQuietModeEnabled`, allowed to the default home app.
     * Resuming may first ask for the profile's lock, then returns false and the system finishes it. The profile
     * broadcasts bring the new state. Throws SecurityException without the home role.
     */
    fun setPaused(profile: Profile, paused: Boolean) {
        val user = _apps.value.users[profile] ?: return
        userManager.requestQuietModeEnabled(paused, user)
    }

    /** The system's app info page for [entry], growing from [bounds]. */
    fun showAppInfo(entry: AppEntry, view: View, bounds: Rect?) {
        launcherApps.startAppDetailsActivity(entry.info.componentName, entry.user, bounds, scaleUp(view, bounds))
    }

    /** The system's uninstall dialog for [entry]'s app in its profile (needs REQUEST_DELETE_PACKAGES). */
    fun uninstallIntent(entry: AppEntry): Intent =
        Intent(Intent.ACTION_DELETE, Uri.fromParts("package", entry.key.packageName, null))
            .putExtra(Intent.EXTRA_USER, entry.user)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * The shortcuts of [entry]'s activity for its menu (SPEC §10.1): dynamic first, then those from the manifest, each
     * by its rank, at most [MAX_MENU_SHORTCUTS]; none without the home role.
     */
    suspend fun menuShortcuts(entry: AppEntry): List<ShortcutEntry> = withContext(worker) {
        val query = LauncherApps.ShortcutQuery()
            .setPackage(entry.key.packageName)
            .setActivity(entry.info.componentName)
            .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
        val found = try {
            if (launcherApps.hasShortcutHostPermission()) launcherApps.getShortcuts(query, entry.user).orEmpty() else emptyList()
        } catch (_: IllegalStateException) {
            emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }
        found.filter { it.isEnabled }
            .sortedWith(compareBy({ !it.isDynamic }, { it.rank }))
            .take(MAX_MENU_SHORTCUTS)
            .map { info ->
                ShortcutEntry(
                    key = ShortcutKey(info.`package`, info.id, entry.key.profile),
                    shortLabel = info.shortLabel?.toString().orEmpty().trim(),
                    longLabel = info.longLabel?.toString().orEmpty().trim(),
                    app = entry.key,
                    info = info,
                )
            }
    }

    /** The intent that searches [text] with the default browser's search engine, without a chooser, in the browser's own task. */
    fun webSearchIntent(browser: Browser, text: String): Intent =
        Intent(Intent.ACTION_WEB_SEARCH).setPackage(browser.packageName).putExtra(android.app.SearchManager.QUERY, text)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** The intent that opens the address [url] in the default browser, without a chooser, in the browser's own task. */
    fun webOpenIntent(browser: Browser, url: String): Intent =
        Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(browser.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Every app's shortcuts (dynamic and from the manifest) in [profiles]; none without the home role, which they need. */
    suspend fun shortcuts(profiles: Set<Profile>): List<ShortcutEntry> = withContext(worker) {
        // Without the home role there are none, but that is not kept: the role may come at any time
        val all = shortcutCache ?: loadShortcuts()?.also { shortcutCache = it }.orEmpty()
        all.filter { it.key.profile in profiles }
    }

    /**
     * The shortcuts pinned by this launcher (on its home screen) as the system has them now, and the profiles that
     * answered (a locked or paused one doesn't: nothing may be concluded about its shortcuts); null without the home
     * role.
     */
    suspend fun pinnedShortcuts(): PinnedShortcuts? = withContext(worker) {
        val hostAllowed = try {
            launcherApps.hasShortcutHostPermission()
        } catch (_: IllegalStateException) {
            false
        }
        if (!hostAllowed) return@withContext null
        val query = LauncherApps.ShortcutQuery().setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
        val list = _apps.value
        val answered = mutableSetOf<Profile>()
        val found = list.users.filterKeys { it != Profile.PRIVATE && it !in list.paused }.flatMap { (profile, user) ->
            try {
                launcherApps.getShortcuts(query, user).orEmpty().also { answered += profile }.map { info -> entryOf(info, profile, list) }
            } catch (_: IllegalStateException) {
                // Locked: no answer, not an empty one
                emptyList()
            } catch (_: SecurityException) {
                emptyList()
            }
        }
        PinnedShortcuts(found.associateBy { it.key }, answered)
    }

    /** [info] as an entry of [profile]: its app is its activity when listed, else its package's first launcher activity. */
    fun entryOf(info: ShortcutInfo, profile: Profile, list: AppList = _apps.value): ShortcutEntry {
        val activities = list.of(profile)
        val app = info.activity?.let { AppKey(it.flattenToString(), profile) }?.takeIf { key -> activities.any { it.key == key } }
            ?: activities.firstOrNull { it.key.packageName == info.`package` }?.key
        return ShortcutEntry(
            key = ShortcutKey(info.`package`, info.id, profile),
            shortLabel = info.shortLabel?.toString().orEmpty().trim(),
            longLabel = info.longLabel?.toString().orEmpty().trim(),
            app = app,
            info = info,
        )
    }

    /**
     * Tells the system which of [packageName]'s shortcuts in [profile] the home screen holds ([ids]; empty unpins
     * them all), so it keeps those and may drop the others (LOGIKA §16). Nothing without the home role.
     */
    suspend fun pinShortcuts(packageName: String, profile: Profile, ids: List<String>): Boolean = withContext(worker) {
        val user = _apps.value.users[profile] ?: return@withContext false
        try {
            if (!launcherApps.hasShortcutHostPermission()) return@withContext false
            launcherApps.pinShortcuts(packageName, ids, user)
            true
        } catch (_: IllegalStateException) {
            // The profile is locked: the caller tells it again later
            false
        } catch (_: SecurityException) {
            false
        }
    }

    /** Opens [entry] from its row at [bounds]; throws what the system throws (the app is gone, the shortcut disabled, the profile locked). */
    fun launch(entry: ShortcutEntry, view: View, bounds: Rect?) {
        launcherApps.startShortcut(entry.info, bounds, scaleUp(view, bounds))
    }

    /** Every app's shortcuts; null without the home role. */
    private fun loadShortcuts(): List<ShortcutEntry>? {
        val hostAllowed = try {
            launcherApps.hasShortcutHostPermission()
        } catch (_: IllegalStateException) {
            false
        }
        if (!hostAllowed) return null
        val query = LauncherApps.ShortcutQuery().setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
        val list = _apps.value
        return list.users.filterKeys { it != Profile.PRIVATE }.flatMap { (profile, user) ->
            val found = try {
                launcherApps.getShortcuts(query, user).orEmpty()
            } catch (_: IllegalStateException) {
                // The profile is locked
                emptyList()
            } catch (_: SecurityException) {
                emptyList()
            }
            // A shortcut belongs to its activity when that is in the list, otherwise to its app's first launcher activity
            found.filter { it.isEnabled }.map { info -> entryOf(info, profile, list) }
        }
    }

    private fun resolveBrowser(): Browser? {
        val pm = context.packageManager
        val view = Intent(Intent.ACTION_VIEW, "http://".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
        val flags = PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
        val activity = pm.resolveActivity(view, flags)?.activityInfo ?: return null
        // No default: the system's chooser answers instead
        if (activity.packageName == "android" || activity.name.endsWith("ResolverActivity")) return null
        val searches = pm.queryIntentActivities(Intent(Intent.ACTION_WEB_SEARCH).setPackage(activity.packageName), flags).isNotEmpty()
        return Browser(activity.packageName, activity.applicationInfo.loadLabel(pm).toString(), searches)
    }

    private fun shortcutsChanged() = scope.launch(worker) {
        shortcutCache = null
        _shortcutsChanged.value++
    }

    private fun reloadAll() = scope.launch(worker) {
        val users = profiles()
        lockInfoSeen = context.checkSelfPermission(LOCK_APPS) == PackageManager.PERMISSION_GRANTED
        // Entries that were already there keep their stamp: their icons stay cached (a language change reloads only labels)
        val before = _apps.value.apps.values.flatten().associate { it.key to it.stamp }
        // Packages whose storage is out aren't listed by the system: their entries stay, marked (SPEC §4.6)
        val kept = _apps.value.apps
        val apps = users.mapValues { (profile, user) -> withUnavailable(load(null, user, profile, before), kept[profile].orEmpty(), user) }
        val paused = users.filter { (profile, user) -> profile != Profile.MAIN && userManager.isQuietModeEnabled(user) }.keys
        val privateSpace = users[Profile.PRIVATE]?.let { user ->
            // Its apps were read just now: once the profile is unlocked, they are the ones it shows
            PrivateSpace(user, locked = Profile.PRIVATE in paused, ready = userManager.isUserUnlocked(user), entryHidden = entryHidden(user))
        }
        _apps.value = AppList(loaded = true, users = users, apps = apps, paused = paused, privateSpace = privateSpace)
        // The installs' profiles follow the profiles
        readSessions()
        _browser.value = resolveBrowser()
        shortcutCache = null
        _shortcutsChanged.value++
    }

    /**
     * Whether [packageName] in [profile] is installed on storage that is out now (an SD card taken out): the system
     * lists none of its activities until it is back, and its icons must stay in the layout meanwhile.
     */
    suspend fun onStorageOut(packageName: String, profile: Profile): Boolean = withContext(worker) {
        val user = _apps.value.users[profile] ?: return@withContext false
        try {
            val info = launcherApps.getApplicationInfo(packageName, PackageManager.MATCH_UNINSTALLED_PACKAGES, user)
            info.flags and ApplicationInfo.FLAG_EXTERNAL_STORAGE != 0 && info.flags and ApplicationInfo.FLAG_INSTALLED != 0 &&
                _apps.value.of(profile).none { it.key.packageName == packageName && !it.unavailable }
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    /** Whether [packageName] is installed in [profile] at all (the layout drops what isn't, LOGIKA §14.2); true when unsure. */
    suspend fun isInstalled(packageName: String, profile: Profile): Boolean = withContext(worker) {
        if (profile in guessed) return@withContext true
        val user = _apps.value.users[profile] ?: return@withContext true
        try {
            // Archived apps too: theirs are kept (SPEC §4.6, as Launcher3); FLAG_INSTALLED is the user's own state, also
            // with the storage out
            installedOrArchived(launcherApps.getApplicationInfo(packageName, PackageManager.MATCH_UNINSTALLED_PACKAGES, user))
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: SecurityException) {
            true
        }
    }

    /** The default apps (LOGIKA §14.4): phone and SMS from the system, the browser and the camera by what answers their intents. */
    suspend fun defaultApps(): DefaultApps = withContext(worker) {
        val pm = context.packageManager
        val flags = PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
        fun resolve(intent: Intent): String? = pm.resolveActivity(intent, flags)?.activityInfo
            ?.takeIf { it.packageName != "android" && !it.name.endsWith("ResolverActivity") }?.packageName
        DefaultApps(
            phone = context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage,
            sms = Telephony.Sms.getDefaultSmsPackage(context),
            browser = resolveBrowser()?.packageName,
            camera = resolve(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) ?: resolve(Intent(MediaStore.ACTION_IMAGE_CAPTURE)),
        )
    }

    /**
     * The default apps' duplicates (SPEC §13.4), asked anew each time (the defaults change in the system's settings).
     * A duplicate is a system app with one launcher icon in the personal profile that could hold the same role as a
     * default other than it: a dialer answers DIAL with and without a number; an SMS app answers SENDTO and takes
     * SMS_DELIVER; a browser handles every web address. Defaults (the camera too) are never duplicates.
     */
    suspend fun duplicates(): Duplicates = withContext(worker) {
        val defaults = defaultApps()
        val pm = context.packageManager
        fun activities(intent: Intent, flags: Long = 0): List<android.content.pm.ResolveInfo> =
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags))
        fun packages(intent: Intent) = activities(intent).map { it.activityInfo.packageName }.toSet()
        val dialers = packages(Intent(Intent.ACTION_DIAL, "tel:".toUri())) intersect packages(Intent(Intent.ACTION_DIAL))
        val smsReceivers = pm.queryBroadcastReceivers(Intent(Telephony.Sms.Intents.SMS_DELIVER_ACTION), PackageManager.ResolveInfoFlags.of(0))
            .map { it.activityInfo.packageName }.toSet()
        val messengers = packages(Intent(Intent.ACTION_SENDTO, "smsto:".toUri())) intersect smsReceivers
        // Every web handler, not only the default (without MATCH_ALL a default browser hides the others); a browser takes
        // any address – its filter names no host or path (an app opening only its own site's links isn't one)
        val browsers = activities(
            Intent(Intent.ACTION_VIEW, "http://".toUri()).addCategory(Intent.CATEGORY_BROWSABLE),
            (PackageManager.MATCH_ALL or PackageManager.GET_RESOLVED_FILTER).toLong(),
        ).filter { info -> info.filter?.let { it.countDataAuthorities() == 0 && it.countDataPaths() == 0 } == true }
            .map { it.activityInfo.packageName }.toSet()
        val kinds = listOf(defaults.phone to dialers, defaults.sms to messengers, defaults.browser to browsers)
        val chosen = (kinds.mapNotNull { it.first } + listOfNotNull(defaults.camera)).distinct()
        val personal = _apps.value.of(Profile.MAIN)
        // One icon only: hiding the package mustn't take another app with it (contacts sharing the dialer's package)
        fun proposable(packageName: String): Boolean {
            val icons = personal.filter { it.key.packageName == packageName }
            return icons.size == 1 && icons.single().info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
        }
        val byKind = kinds.map { (default, candidates) ->
            default to if (default == null) emptyList() else candidates.filter { it != default && it !in chosen && proposable(it) }
        }
        Duplicates(
            signature = "${defaults.phone}|${defaults.sms}|${defaults.browser}",
            defaults = kinds.mapNotNull { it.first }.distinct(),
            duplicates = byKind.flatMap { it.second }.distinct(),
            replacing = byKind.filter { it.second.isNotEmpty() }.mapNotNull { it.first }.distinct(),
            // A default without a launcher icon of its own still has a name
            labels = kinds.mapNotNull { it.first }.distinct().associateWith { name ->
                try {
                    val info = pm.getApplicationInfo(name, PackageManager.ApplicationInfoFlags.of(0))
                    pm.getApplicationLabel(info).toString()
                } catch (_: PackageManager.NameNotFoundException) {
                    name
                }
            },
        )
    }

    private fun reloadPackage(packageName: String, user: UserHandle, event: ((Profile) -> PackageEvent)? = null) = scope.launch(worker) {
        val current = _apps.value
        val profile = current.users.entries.firstOrNull { it.value == user }?.key ?: return@launch
        val others = current.of(profile).filter { it.key.packageName != packageName }
        // Brought back from the archive: the system says "added", but its icons are where they were – not a new app
        val wasArchived = current.of(profile).any { it.key.packageName == packageName && it.archived }
        val fresh = withUnavailable(load(packageName, user, profile), current.of(profile).filter { it.key.packageName == packageName }, user)
        _apps.value = current.copy(apps = current.apps + (profile to others + fresh))
        // Installing or removing a browser can change the default; the package's shortcuts may have gone with it
        _browser.value = resolveBrowser()
        shortcutCache = null
        _shortcutsChanged.value++
        event?.let { make ->
            val made = make(profile)
            _events.emit(if (wasArchived && made is PackageEvent.Installed) PackageEvent.Unarchived(packageName, profile) else made)
        }
    }

    /**
     * Whether the system's "Hide private space" is on: then the space has no tile in the drawer (LOGIKA §18.3). Told
     * to launchers from Android 16; on Android 15 the tile shows.
     */
    private fun entryHidden(user: UserHandle): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return false
        return try {
            launcherApps.getLauncherUserInfo(user)?.userConfig?.getBoolean(LauncherUserInfo.PRIVATE_SPACE_ENTRYPOINT_HIDDEN, false) == true
        } catch (_: SecurityException) {
            false
        }
    }

    /**
     * The system's page for the private space (LOGIKA §18.8), which sets one up when there is none; null when the
     * system doesn't let the launcher open it (not the default home app), and on Android 15, which has no such page
     * for launchers.
     */
    fun privateSpaceSettings(): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return null
        return try {
            launcherApps.privateSpaceSettingsIntent
        } catch (_: SecurityException) {
            null
        }
    }

    /**
     * The app store of the private space (its Install tile, LOGIKA §18.4), when there is one; with [packageName] its
     * page for that app there (Install in private space, §18.6), as Launcher3.
     */
    fun privateSpaceStore(packageName: String? = null): IntentSender? {
        val user = _apps.value.privateSpace?.user ?: return null
        return try {
            launcherApps.getAppMarketActivityIntent(packageName, user)
        } catch (_: SecurityException) {
            null
        }
    }

    /** The profiles the launcher shows, by type: the main user, a work profile, Private Space (only with its permission, stage 5). */
    private fun profiles(): Map<Profile, UserHandle> {
        val found = launcherApps.profiles.mapNotNull { user -> profileOf(user)?.let { (profile, known) -> Triple(profile, user, known) } }
        // One profile per type; a guessed work profile never pushes out a known one
        val chosen = found.sortedByDescending { it.third }.groupBy { it.first }.mapValues { (_, users) -> users.first() }
        guessed = chosen.filterValues { !it.third }.keys
        return chosen.mapValues { it.value.second }
    }

    /**
     * Profiles taken for work profiles without their type (not the home app): possibly another kind (a clone), so
     * nothing of them is concluded uninstalled.
     */
    @Volatile
    var guessed: Set<Profile> = emptySet()
        private set

    /** The user's profile type, and whether it was known rather than guessed. */
    private fun profileOf(user: UserHandle): Pair<Profile, Boolean>? {
        if (user == Process.myUserHandle()) return Profile.MAIN to true
        val type = try {
            launcherApps.getLauncherUserInfo(user)?.userType
        } catch (_: SecurityException) {
            null
        }
        return when (type) {
            UserManager.USER_TYPE_PROFILE_PRIVATE -> Profile.PRIVATE to true
            UserManager.USER_TYPE_PROFILE_MANAGED -> Profile.WORK to true
            // Without the details (not the home app yet), the other profiles a launcher sees are work profiles
            null -> Profile.WORK to false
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

    /** The installer sessions read again on a change (few, and nothing of ours to drift from the system's); one read waits at most. */
    private fun readSessions() {
        if (readPending.getAndSet(true)) return
        scope.launch(worker) {
            readPending.set(false)
            val all = try {
                launcherApps.allPackageInstallerSessions
            } catch (_: SecurityException) {
                emptyList()
            }
            val users = _apps.value.users
            // One per package and user: the running session before a waiting one, the furthest first
            // A session left waiting a day (its installer gone without abandoning it) is no install any more
            val now = System.currentTimeMillis()
            val chosen = all
                .filter { it.appPackageName != null && !it.isStaged && (it.isActive || now - it.updatedMillis < STALE_SESSION_MS) }
                .groupBy { it.appPackageName!! to it.user }
                .mapValues { (_, list) -> list.maxWith(compareBy({ it.isActive }, { it.progress })) }
            val installs = HashMap<Pair<String, UserHandle>, Install>()
            val progress = HashMap<Pair<String, UserHandle>, Float>()
            for ((key, info) in chosen) {
                val new = sessionNew.getOrPut(info.sessionId) { isNew(key.first, key.second) }
                installs[key] = Install(key.first, key.second, users.entries.firstOrNull { it.value == key.second }?.key, info.appLabel?.toString().orEmpty(), sessionIcon(info), new)
                // A session not running yet waits in the queue: an empty ring
                progress[key] = if (info.isActive) info.progress else QUEUED
            }
            for ((key, loaded) in loading) {
                if (key in installs) continue
                installs[key] = Install(key.first, key.second, users.entries.firstOrNull { it.value == key.second }?.key, "", null, isNew(key.first, key.second))
                progress[key] = loaded
            }
            val ids = all.map { it.sessionId }.toSet()
            sessionIcons.keys.retainAll(ids)
            sessionNew.keys.retainAll(ids)
            // The progress first (a new ring's first frame isn't empty), to the rings alone; a new value of the installs
            // only when they themselves change
            Snapshot.withMutableSnapshot {
                installProgress.keys.retainAll(progress.keys)
                progress.forEach { (key, value) -> if (installProgress[key] != value) installProgress[key] = value }
            }
            if (installs != _installs.value) _installs.value = installs
        }
    }

    private val readPending = AtomicBoolean(false)

    /** Whether each session installs its app for the first time, asked once per session (worker only). */
    private val sessionNew = HashMap<Int, Boolean>()

    /** The sessions' icons by id (the list of all sessions comes without them), asked once and on new badging (worker only). */
    private val sessionIcons = HashMap<Int, Bitmap?>()

    private fun sessionIcon(info: PackageInstaller.SessionInfo): Bitmap? {
        if (info.sessionId in sessionIcons) return sessionIcons[info.sessionId]
        val icon = try {
            context.packageManager.packageInstaller.getSessionInfo(info.sessionId)?.appIcon
        } catch (_: SecurityException) {
            null
        }
        sessionIcons[info.sessionId] = icon
        return icon
    }

    /** Whether [packageName] isn't installed for [user] at all yet (a first install, not an update or an app without an icon). */
    private fun isNew(packageName: String, user: UserHandle): Boolean = try {
        !installedOrArchived(launcherApps.getApplicationInfo(packageName, PackageManager.MATCH_UNINSTALLED_PACKAGES, user))
    } catch (_: PackageManager.NameNotFoundException) {
        true
    } catch (_: SecurityException) {
        false
    }

    /** Installed for its user, or archived (not an app uninstalled with its data kept). */
    private fun installedOrArchived(info: ApplicationInfo): Boolean = info.flags and ApplicationInfo.FLAG_INSTALLED != 0 || info.isArchived

    private val sessions = object : PackageInstaller.SessionCallback() {
        override fun onCreated(sessionId: Int) { readSessions() }
        override fun onBadgingChanged(sessionId: Int) {
            // Read after the change, on the worker: a read already waiting would see the old icon
            scope.launch(worker) {
                sessionIcons.remove(sessionId)
                readSessions()
            }
        }
        override fun onActiveChanged(sessionId: Int, active: Boolean) { readSessions() }
        override fun onProgressChanged(sessionId: Int, progress: Float) { readSessions() }
        override fun onFinished(sessionId: Int, success: Boolean) { readSessions() }
    }

    /** A streamed install that ended (or its package went) leaves no ring behind. */
    private fun forgetLoading(packageName: String, user: UserHandle) {
        scope.launch(worker) {
            loading.remove(packageName to user)
            unavailable.remove(packageName to user)
            readSessions()
        }
    }

    /** Packages whose storage is out (worker only), by name and user. */
    private val unavailable = HashSet<Pair<String, UserHandle>>()

    /** [fresh] with the earlier entries of packages whose storage is still out, which the system doesn't list now. */
    private fun withUnavailable(fresh: List<AppEntry>, earlier: List<AppEntry>, user: UserHandle): List<AppEntry> {
        val listed = fresh.map { it.key.packageName }.toSet()
        // Listed again: its storage is back, whatever told it
        unavailable.removeAll { it.second == user && it.first in listed }
        return fresh + earlier.filter { (it.key.packageName to user) in unavailable && it.key.packageName !in listed }.map { it.withUnavailable(true) }
    }

    /** The package's storage went (SD card) or came back: its entries stay, marked (SPEC §4.6). */
    private fun markUnavailable(packageName: String, user: UserHandle, gone: Boolean) = scope.launch(worker) {
        if (gone) unavailable += packageName to user else unavailable -= packageName to user
        val current = _apps.value
        val profile = current.users.entries.firstOrNull { it.value == user }?.key ?: return@launch
        val list = current.of(profile).map { if (it.key.packageName == packageName) it.withUnavailable(gone) else it }
        _apps.value = current.copy(apps = current.apps + (profile to list))
    }

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageAdded(packageName: String, user: UserHandle) {
            forgetLoading(packageName, user)
            reloadPackage(packageName, user) { PackageEvent.Installed(packageName, it) }
        }
        override fun onPackageChanged(packageName: String, user: UserHandle) { reloadPackage(packageName, user) { PackageEvent.Changed(packageName, it) } }
        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            forgetLoading(packageName, user)
            reloadPackage(packageName, user) { PackageEvent.Removed(packageName, it) }
        }
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
            packageNames.forEach {
                markUnavailable(it, user, gone = false)
                reloadPackage(it, user)
            }
        }
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
            // Being replaced (an update): reloaded when it is back; else its storage went – kept, faded
            packageNames.forEach { if (replacing) reloadPackage(it, user) else markUnavailable(it, user, gone = true) }
        }
        override fun onPackagesSuspended(packageNames: Array<out String>, user: UserHandle) {
            packageNames.forEach { reloadPackage(it, user) }
        }
        override fun onPackagesUnsuspended(packageNames: Array<out String>, user: UserHandle) {
            packageNames.forEach { reloadPackage(it, user) }
        }
        override fun onPackageLoadingProgressChanged(packageName: String, user: UserHandle, progress: Float) {
            // On the worker, as the sessions are read: one thread touches the map
            scope.launch(worker) {
                val key = packageName to user
                if (progress < 1f) loading[key] = progress else loading.remove(key)
                readSessions()
            }
        }
        override fun onShortcutsChanged(packageName: String, shortcuts: MutableList<ShortcutInfo>, user: UserHandle) { shortcutsChanged() }

        // The system's "Hide private space" changed (LOGIKA §18.3)
        override fun onUserConfigChanged(userInfo: LauncherUserInfo) { reloadAll() }
    }

    private val profileReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            reloadAll()
        }
    }
}
