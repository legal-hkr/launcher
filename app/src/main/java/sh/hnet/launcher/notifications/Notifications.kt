package sh.hnet.launcher.notifications

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.UserHandle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import sh.hnet.launcher.LauncherApplication

/** One notification as the launcher shows it in an app's menu (SPEC §10.1). */
class NotificationInfo(
    val key: String,
    val packageName: String,
    val user: UserHandle,
    val postTime: Long,
    val groupKey: String,
    val title: CharSequence?,
    val text: CharSequence?,
    val contentIntent: PendingIntent?,
    val autoCancel: Boolean,
    val clearable: Boolean,
)

/**
 * The notifications the launcher knows of (SPEC §12, LOGIKA §19): per package and user the ones that count for a
 * dot, newest first; kept by [NotificationListener] from each post and removal while the user has granted it access,
 * empty otherwise. A new value only when something shown changed.
 */
class Notifications(private val context: Context) {
    private val _byApp = MutableStateFlow<Map<Pair<String, UserHandle>, List<NotificationInfo>>>(emptyMap())
    val byApp: StateFlow<Map<Pair<String, UserHandle>, List<NotificationInfo>>> = _byApp.asStateFlow()

    private val _access = MutableStateFlow(false)
    /** Whether the user granted notification access (asked again at every resume: it changes in the system's settings). */
    val access: StateFlow<Boolean> = _access.asStateFlow()

    /** The service while it is connected (main thread). */
    internal var listener: NotificationListener? = null

    val component = ComponentName(context, NotificationListener::class.java)

    // Main thread only (the listener's callbacks come there): the notifications that may count, by key, and which of
    // them the ranking lets show as a badge; the groups' summaries, to clear one with its last child
    private val candidates = LinkedHashMap<String, NotificationInfo>()
    private val badged = HashSet<String>()
    private val summaries = HashMap<String, String>()

    fun refreshAccess() {
        val granted = context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(component)
        _access.value = granted
        // Granted while the system hasn't bound the listener (yet, or any more): ask for it
        if (granted && listener == null) NotificationListenerService.requestRebind(component)
    }

    /** The system's page for granting the access, this listener's own where it can be (SPEC §12). */
    fun accessIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())

    fun fallbackAccessIntent(): Intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

    /** Everything again (the listener connected). */
    internal fun reset(all: List<StatusBarNotification>, ranking: NotificationListenerService.RankingMap?) {
        candidates.clear()
        badged.clear()
        summaries.clear()
        all.forEach { take(it, ranking) }
        publish()
    }

    internal fun posted(sbn: StatusBarNotification, ranking: NotificationListenerService.RankingMap?) {
        take(sbn, ranking)
        publish()
    }

    internal fun removed(sbn: StatusBarNotification) {
        candidates.remove(sbn.key)
        badged.remove(sbn.key)
        if (summaries[sbn.groupKey] == sbn.key) summaries.remove(sbn.groupKey)
        publish()
    }

    /** The user or the app changed what may show as a badge: the kept ones checked again, nothing fetched. */
    internal fun rankingChanged(ranking: NotificationListenerService.RankingMap?) {
        if (ranking == null) return
        val ranked = NotificationListenerService.Ranking()
        badged.clear()
        candidates.keys.filterTo(badged) { key -> !ranking.getRanking(key, ranked) || ranked.canShowBadge() }
        publish()
    }

    internal fun clear() {
        candidates.clear()
        badged.clear()
        summaries.clear()
        _byApp.value = emptyMap()
    }

    /**
     * Opens [info] as the shade would: its content intent, gone afterwards when it asks to be (auto-cancel). False
     * when it can't be sent.
     */
    fun open(info: NotificationInfo): Boolean {
        val intent = info.contentIntent ?: return false
        // The launcher is in front: what the notification opens may start from here (Android 16 asks the sender to say
        // so; before it, the platform's default – its mode then is deprecated)
        val options = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE).toBundle()
        } else {
            null
        }
        return try {
            intent.send(context, 0, null, null, null, null, options)
            // Before Android 16 the start may be refused without a word: the notification stays rather than vanish
            // with nothing opened
            if (info.autoCancel && options != null) dismiss(info)
            true
        } catch (_: PendingIntent.CanceledException) {
            false
        }
    }

    /**
     * Dismissed from an app's menu, as a swipe in the shade (only one that can be cleared); a group's summary goes
     * with its last child. False when it couldn't be.
     */
    fun dismiss(info: NotificationInfo): Boolean {
        val service = listener ?: return false
        if (!info.clearable) return false
        return try {
            service.cancelNotification(info.key)
            val others = candidates.values.any { it.key != info.key && it.groupKey == info.groupKey }
            if (!others) summaries[info.groupKey]?.let(service::cancelNotification)
            true
        } catch (_: SecurityException) {
            // Access taken away before the system told the listener
            false
        }
    }

    private fun take(sbn: StatusBarNotification, ranking: NotificationListenerService.RankingMap?) {
        val notification = sbn.notification
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) {
            summaries[sbn.groupKey] = sbn.key
            return
        }
        val info = if (counts(sbn)) info(sbn) else null
        if (info == null) {
            candidates.remove(sbn.key)
            badged.remove(sbn.key)
            return
        }
        // Posted again: newest first by its new time
        candidates.remove(sbn.key)
        candidates[sbn.key] = info
        val ranked = NotificationListenerService.Ranking()
        if (ranking == null || !ranking.getRanking(sbn.key, ranked) || ranked.canShowBadge()) badged += sbn.key else badged -= sbn.key
    }

    /** A new value only when an app's notifications (which, in what order) changed. */
    private fun publish() {
        val next = candidates.values
            .filter { it.key in badged }
            .sortedByDescending { it.postTime }
            .groupBy { it.packageName to it.user }
        val now = _byApp.value
        val same = next.size == now.size && next.all { (app, list) ->
            val before = now[app]
            before != null && before.size == list.size && before.indices.all { before[it] === list[it] }
        }
        if (!same) _byApp.value = next
    }

    private fun info(sbn: StatusBarNotification): NotificationInfo {
        val extras = sbn.notification.extras
        return NotificationInfo(
            key = sbn.key,
            packageName = sbn.packageName,
            user = sbn.user,
            postTime = sbn.postTime,
            groupKey = sbn.groupKey,
            title = extras.getCharSequence(Notification.EXTRA_TITLE),
            text = extras.getCharSequence(Notification.EXTRA_TEXT) ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT),
            contentIntent = sbn.notification.contentIntent,
            autoCancel = sbn.notification.flags and Notification.FLAG_AUTO_CANCEL != 0,
            clearable = sbn.isClearable,
        )
    }

    /**
     * Whether a notification may make a dot (LOGIKA §19, Launcher3's own rules): not ongoing, with something to show;
     * whether the app and the user let it show as a badge is the ranking's (`canShowBadge`, the channel's setting).
     */
    private fun counts(sbn: StatusBarNotification): Boolean {
        if (sbn.isOngoing) return false
        val extras = sbn.notification.extras
        return listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT).any { !extras.getCharSequence(it).isNullOrBlank() }
    }
}

/**
 * The launcher's notification listener (SPEC §12): bound by the system once the user grants access; tells
 * [Notifications] what is posted and removed (its callbacks come on the main thread). Losing access clears
 * everything, nothing else changes.
 */
class NotificationListener : NotificationListenerService() {
    private val notifications get() = (application as LauncherApplication).notifications

    override fun onListenerConnected() {
        notifications.listener = this
        notifications.refreshAccess()
        // The whole list once; then each post and removal
        val all = try {
            activeNotifications?.toList().orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        }
        notifications.reset(all, runCatching { currentRanking }.getOrNull())
    }

    override fun onListenerDisconnected() = letGo()

    override fun onDestroy() {
        letGo()
        super.onDestroy()
    }

    private fun letGo() {
        // A rebound instance may already be the listener: only this one's own leaving clears
        if (notifications.listener !== this) return
        notifications.listener = null
        notifications.clear()
        notifications.refreshAccess()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        if (sbn != null && notifications.listener === this) notifications.posted(sbn, rankingMap)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        if (sbn != null && notifications.listener === this) notifications.removed(sbn)
    }

    override fun onNotificationRankingUpdate(rankingMap: RankingMap?) {
        if (notifications.listener === this) notifications.rankingChanged(rankingMap)
    }
}
