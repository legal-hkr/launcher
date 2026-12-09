package sh.hnet.launcher.apps

import android.app.ActivityOptions
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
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
) {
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

/** The launcher's pinned shortcuts by key, and the profiles whose answer they are. */
class PinnedShortcuts(val found: Map<ShortcutKey, ShortcutEntry>, val answered: Set<Profile>)

/** Every profile's apps; [loaded] is false until the first load is done (the drawer shows nothing rather than an empty list). */
data class AppList(
    val loaded: Boolean = false,
    val users: Map<Profile, UserHandle> = emptyMap(),
    val apps: Map<Profile, List<AppEntry>> = emptyMap(),
    /** Profiles that are paused (quiet mode): a paused work profile, a locked Private Space. */
    val paused: Set<Profile> = emptySet(),
) {
    fun of(profile: Profile): List<AppEntry> = apps[profile].orEmpty()

    fun find(key: AppKey): AppEntry? = apps[key.profile]?.firstOrNull { it.key == key }
}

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

    private val _shortcutsChanged = MutableStateFlow(0)
    /** Grows when any app's shortcuts change: an open search asks again. */
    val shortcutsChanged: StateFlow<Int> = _shortcutsChanged.asStateFlow()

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
        if (host && !hostSeen) _shortcutsChanged.value++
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
        // Entries that were already there keep their stamp: their icons stay cached (a language change reloads only labels)
        val before = _apps.value.apps.values.flatten().associate { it.key to it.stamp }
        val apps = users.mapValues { (profile, user) -> load(null, user, profile, before) }
        val paused = users.filter { (profile, user) -> profile != Profile.MAIN && userManager.isQuietModeEnabled(user) }.keys
        _apps.value = AppList(loaded = true, users = users, apps = apps, paused = paused)
        _browser.value = resolveBrowser()
        shortcutCache = null
        _shortcutsChanged.value++
    }

    /** Whether [packageName] is installed in [profile] at all (the layout drops what isn't, LOGIKA §14.2); true when unsure. */
    suspend fun isInstalled(packageName: String, profile: Profile): Boolean = withContext(worker) {
        if (profile in guessed) return@withContext true
        val user = _apps.value.users[profile] ?: return@withContext true
        try {
            launcherApps.getApplicationInfo(packageName, 0, user)
            true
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
        val fresh = load(packageName, user, profile)
        _apps.value = current.copy(apps = current.apps + (profile to others + fresh))
        // Installing or removing a browser can change the default; the package's shortcuts may have gone with it
        _browser.value = resolveBrowser()
        shortcutCache = null
        _shortcutsChanged.value++
        event?.let { _events.emit(it(profile)) }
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

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageAdded(packageName: String, user: UserHandle) { reloadPackage(packageName, user) { PackageEvent.Installed(packageName, it) } }
        override fun onPackageChanged(packageName: String, user: UserHandle) { reloadPackage(packageName, user) { PackageEvent.Changed(packageName, it) } }
        override fun onPackageRemoved(packageName: String, user: UserHandle) { reloadPackage(packageName, user) { PackageEvent.Removed(packageName, it) } }
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
            packageNames.forEach { reloadPackage(it, user) }
        }
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
            packageNames.forEach { reloadPackage(it, user) }
        }
        override fun onShortcutsChanged(packageName: String, shortcuts: MutableList<ShortcutInfo>, user: UserHandle) { shortcutsChanged() }
    }

    private val profileReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            reloadAll()
        }
    }
}
