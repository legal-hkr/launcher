package sh.hnet.launcher

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import sh.hnet.launcher.backup.BackupSettings
import sh.hnet.launcher.search.SearchEngine

// A damaged file starts over with the defaults instead of failing every read (the home screen would never start)
private val Context.settings by preferencesDataStore("settings", corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() })

/** [Preferences.wizard] once the wizard ended. */
const val WIZARD_DONE = "done"

/** [Preferences.wizard] on a new install before the wizard came up: its first step is chosen then. */
const val WIZARD_PENDING = "pending"

/** Choices the user made in the UI that outlive the process (app-private, not backed up by the system). Every stage adds its settings here. */
class Preferences(private val context: Context) {
    /** Where "Search" in the search sheet sends the text (owner, 8 Dec 2026): DuckDuckGo unless the browser's own engine is chosen. */
    val searchEngine: Flow<SearchEngine> = context.settings.data.map { SearchEngine.of(it[SEARCH_ENGINE]) }.distinctUntilChanged()

    suspend fun setSearchEngine(engine: SearchEngine) {
        context.settings.edit { it[SEARCH_ENGINE] = engine.key }
    }

    /** Settings › App drawer › Recently opened (SPEC §6.3), on by default; turning it off clears the record. */
    val recentEnabled: Flow<Boolean> = context.settings.data.map { it[RECENT] ?: true }.distinctUntilChanged()

    suspend fun setRecentEnabled(enabled: Boolean) {
        context.settings.edit { it[RECENT] = enabled }
    }

    /** Settings › App drawer › Show the keyboard at once (SPEC §9.3), when the drawer opens with a swipe; off by default. */
    val keyboardAtOnce: Flow<Boolean> = context.settings.data.map { it[KEYBOARD_AT_ONCE] ?: false }.distinctUntilChanged()

    suspend fun setKeyboardAtOnce(enabled: Boolean) {
        context.settings.edit { it[KEYBOARD_AT_ONCE] = enabled }
    }

    /** Settings › Home screen › New apps on the home screen (SPEC §4.1), on by default. */
    val newAppsOnHome: Flow<Boolean> = context.settings.data.map { it[NEW_APPS] ?: true }.distinctUntilChanged()

    suspend fun setNewAppsOnHome(enabled: Boolean) {
        context.settings.edit { it[NEW_APPS] = enabled }
    }

    /** Settings › Home screen › Wallpaper moves with pages (SPEC §4.1), on by default. */
    val wallpaperScroll: Flow<Boolean> = context.settings.data.map { it[WALLPAPER_SCROLL] ?: true }.distinctUntilChanged()

    suspend fun setWallpaperScroll(enabled: Boolean) {
        context.settings.edit { it[WALLPAPER_SCROLL] = enabled }
    }

    /** Settings › Icons › Themed icons (SPEC §4.2): off by default. */
    val themedIcons: Flow<Boolean> = context.settings.data.map { it[THEMED_ICONS] ?: false }.distinctUntilChanged()

    suspend fun setThemedIcons(enabled: Boolean) {
        context.settings.edit { it[THEMED_ICONS] = enabled }
    }

    /** Settings › Icons › Also in the app drawer (owner, 9 Dec 2026): with themed icons on, the drawer's too by default. */
    val themedIconsInDrawer: Flow<Boolean> = context.settings.data.map { it[THEMED_ICONS_IN_DRAWER] ?: true }.distinctUntilChanged()

    suspend fun setThemedIconsInDrawer(enabled: Boolean) {
        context.settings.edit { it[THEMED_ICONS_IN_DRAWER] = enabled }
    }

    /** Settings › Icons › Notification dots (SPEC §12): on by default, shown only with notification access. */
    val notificationDots: Flow<Boolean> = context.settings.data.map { it[NOTIFICATION_DOTS] ?: true }.distinctUntilChanged()

    suspend fun setNotificationDots(enabled: Boolean) {
        context.settings.edit { it[NOTIFICATION_DOTS] = enabled }
    }

    /** Settings › Icons › Shape (SPEC §4.2): the circle by default. */
    val iconShape: Flow<IconShape> = context.settings.data.map { IconShape.of(it[ICON_SHAPE]) }.distinctUntilChanged()

    suspend fun setIconShape(shape: IconShape) {
        context.settings.edit { it[ICON_SHAPE] = shape.key }
    }

    /** Settings › Home screen › Labels (SPEC §4.3): under the icons on the pages, on by default. */
    val labels: Flow<Boolean> = context.settings.data.map { it[LABELS] ?: true }.distinctUntilChanged()

    suspend fun setLabels(enabled: Boolean) {
        context.settings.edit { it[LABELS] = enabled }
    }

    /** Settings › Home screen › Two-line labels (SPEC §4.3), off by default. */
    val twoLineLabels: Flow<Boolean> = context.settings.data.map { it[TWO_LINE_LABELS] ?: false }.distinctUntilChanged()

    suspend fun setTwoLineLabels(enabled: Boolean) {
        context.settings.edit { it[TWO_LINE_LABELS] = enabled }
    }

    /** Settings › Home screen › Search field (SPEC §9.1), on by default. */
    val searchField: Flow<Boolean> = context.settings.data.map { it[SEARCH_FIELD] ?: true }.distinctUntilChanged()

    suspend fun setSearchField(enabled: Boolean) {
        context.settings.edit { it[SEARCH_FIELD] = enabled }
    }

    /** Settings › Home screen › Swipe down opens search (SPEC §4.8); off by default (owner, 9 Dec 2026: it got in the way). */
    val swipeDown: Flow<Boolean> = context.settings.data.map { it[SWIPE_DOWN] ?: false }.distinctUntilChanged()

    suspend fun setSwipeDown(enabled: Boolean) {
        context.settings.edit { it[SWIPE_DOWN] = enabled }
    }

    /** Whether a widget was ever added: the picker's note on the system's permission shows until then (SPEC §11.1). */
    val widgetBound: Flow<Boolean> = context.settings.data.map { it[WIDGET_BOUND] ?: false }.distinctUntilChanged()

    suspend fun setWidgetBound() {
        context.settings.edit { it[WIDGET_BOUND] = true }
    }

    /** The defaults as last seen: when they differ, the defaults changed (even back to earlier ones) and a card may ask again. */
    val defaultsObserved: Flow<String?> = context.settings.data.map { it[DEFAULTS_OBSERVED] }.distinctUntilChanged()

    /** A change of the defaults: [signature] is now the one seen, and no card answered for it yet. */
    suspend fun defaultsChanged(signature: String) {
        context.settings.edit {
            it[DEFAULTS_OBSERVED] = signature
            it.remove(DUPLICATES_SEEN)
        }
    }

    /** The defaults whose duplicates card got "Not now" (SPEC §13.4): silent until they change. */
    val duplicatesSeen: Flow<String?> = context.settings.data.map { it[DUPLICATES_SEEN] }.distinctUntilChanged()

    suspend fun setDuplicatesSeen(signature: String) {
        context.settings.edit { it[DUPLICATES_SEEN] = signature }
    }

    /**
     * The first-run wizard (SPEC §18, LOGIKA §20.2): null before it was ever shown, the step it is on, or [WIZARD_DONE].
     * Not a setting: Reset and a restore keep it.
     */
    val wizard: Flow<String?> = context.settings.data.map { it[WIZARD] }.distinctUntilChanged()

    suspend fun setWizard(step: String) {
        context.settings.edit { it[WIZARD] = step }
    }

    /** The wizard went on from a restored backup: its appearance, layout and duplicates steps are left out. */
    val wizardRestored: Flow<Boolean> = context.settings.data.map { it[WIZARD_RESTORED] ?: false }.distinctUntilChanged()

    suspend fun setWizardRestored() {
        context.settings.edit { it[WIZARD_RESTORED] = true }
    }

    /** Restore defaults (Settings › Reset): every setting of this store back to its default. */
    suspend fun restoreDefaults() = context.settings.edit { prefs ->
        // What the launcher keeps for itself isn't a setting: the defaults' card answered stays answered, the widget
        // note seen stays seen
        val observed = prefs[DEFAULTS_OBSERVED]
        val seen = prefs[DUPLICATES_SEEN]
        val bound = prefs[WIDGET_BOUND]
        val wizard = prefs[WIZARD]
        val restored = prefs[WIZARD_RESTORED]
        prefs.clear()
        observed?.let { prefs[DEFAULTS_OBSERVED] = it }
        seen?.let { prefs[DUPLICATES_SEEN] = it }
        bound?.let { prefs[WIDGET_BOUND] = it }
        wizard?.let { prefs[WIZARD] = it }
        restored?.let { prefs[WIZARD_RESTORED] = it }
    }

    /** The settings as a backup holds them (LOGIKA §20.1): what the user chose, as in effect now. */
    suspend fun snapshot(): BackupSettings = BackupSettings(
        searchEngine = searchEngine.first().key,
        recentlyOpened = recentEnabled.first(),
        keyboardAtOnce = keyboardAtOnce.first(),
        newAppsOnHome = newAppsOnHome.first(),
        wallpaperScroll = wallpaperScroll.first(),
        iconShape = iconShape.first().key,
        labels = labels.first(),
        twoLineLabels = twoLineLabels.first(),
        themedIcons = themedIcons.first(),
        themedIconsInDrawer = themedIconsInDrawer.first(),
        notificationDots = notificationDots.first(),
        searchField = searchField.first(),
        swipeDown = swipeDown.first(),
    )

    /**
     * A backup's settings in place of these: what it leaves out returns to its default, a value this version doesn't
     * know counts as left out. What the launcher keeps for itself stays, as with [restoreDefaults].
     */
    suspend fun replace(settings: BackupSettings) = context.settings.edit { prefs ->
        val observed = prefs[DEFAULTS_OBSERVED]
        val seen = prefs[DUPLICATES_SEEN]
        val bound = prefs[WIDGET_BOUND]
        val wizard = prefs[WIZARD]
        val restored = prefs[WIZARD_RESTORED]
        prefs.clear()
        observed?.let { prefs[DEFAULTS_OBSERVED] = it }
        seen?.let { prefs[DUPLICATES_SEEN] = it }
        bound?.let { prefs[WIDGET_BOUND] = it }
        wizard?.let { prefs[WIZARD] = it }
        restored?.let { prefs[WIZARD_RESTORED] = it }
        settings.searchEngine?.takeIf { key -> SearchEngine.entries.any { it.key == key } }?.let { prefs[SEARCH_ENGINE] = it }
        settings.recentlyOpened?.let { prefs[RECENT] = it }
        settings.keyboardAtOnce?.let { prefs[KEYBOARD_AT_ONCE] = it }
        settings.newAppsOnHome?.let { prefs[NEW_APPS] = it }
        settings.wallpaperScroll?.let { prefs[WALLPAPER_SCROLL] = it }
        settings.iconShape?.takeIf { key -> IconShape.entries.any { it.key == key } }?.let { prefs[ICON_SHAPE] = it }
        settings.labels?.let { prefs[LABELS] = it }
        settings.twoLineLabels?.let { prefs[TWO_LINE_LABELS] = it }
        settings.themedIcons?.let { prefs[THEMED_ICONS] = it }
        settings.themedIconsInDrawer?.let { prefs[THEMED_ICONS_IN_DRAWER] = it }
        settings.notificationDots?.let { prefs[NOTIFICATION_DOTS] = it }
        settings.searchField?.let { prefs[SEARCH_FIELD] = it }
        settings.swipeDown?.let { prefs[SWIPE_DOWN] = it }
    }

    private companion object {
        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
        val RECENT = booleanPreferencesKey("recent")
        val KEYBOARD_AT_ONCE = booleanPreferencesKey("keyboard_at_once")
        val NEW_APPS = booleanPreferencesKey("new_apps")
        val WALLPAPER_SCROLL = booleanPreferencesKey("wallpaper_scroll")
        val ICON_SHAPE = stringPreferencesKey("icon_shape")
        val LABELS = booleanPreferencesKey("labels")
        val TWO_LINE_LABELS = booleanPreferencesKey("two_line_labels")
        val THEMED_ICONS = booleanPreferencesKey("themed_icons")
        val NOTIFICATION_DOTS = booleanPreferencesKey("notification_dots")
        val THEMED_ICONS_IN_DRAWER = booleanPreferencesKey("themed_icons_in_drawer")
        val SEARCH_FIELD = booleanPreferencesKey("search_field")
        val SWIPE_DOWN = booleanPreferencesKey("swipe_down")
        val WIDGET_BOUND = booleanPreferencesKey("widget_bound")
        val DUPLICATES_SEEN = stringPreferencesKey("duplicates_seen")
        val DEFAULTS_OBSERVED = stringPreferencesKey("defaults_observed")
        val WIZARD = stringPreferencesKey("wizard")
        val WIZARD_RESTORED = booleanPreferencesKey("wizard_restored")
    }
}

/**
 * The grid and its icon size, one choice (owner, 9 Dec 2026: columns and rows set apart made some widgets render
 * badly, their cells too far from what they're made for): 4 × 5 with medium icons by default, 5 × 6 with small ones;
 * the icons capped by the cell. The grid lives in the layout, so the choice is read from it. Icons and labels as the
 * system's launcher shows them (owner, 9 Dec 2026, measured on the Pixel launcher's screenshots at font scale 1; Launcher3's
 * `4_by_5` 65 dp and `5_by_6` 56 dp icons, about 92 % of which is the visible shape): 60 dp icons with 12.4 sp labels,
 * 52 dp with 11.5 sp.
 */
enum class GridChoice(val columns: Int, val rows: Int, val iconDp: Int, val labelSp: Float) {
    MEDIUM(4, 5, 60, 12.4f),
    SMALL(5, 6, 52, 11.5f),
    ;

    companion object {
        /** The choice of a grid; any other grid (an older layout) counts as the nearest. */
        fun of(columns: Int, rows: Int): GridChoice = entries.firstOrNull { it.columns == columns && it.rows == rows } ?: if (columns >= SMALL.columns) SMALL else MEDIUM
    }
}

/**
 * The icon shapes (SPEC §4.2), M3 Expressive's, in the picker's order; the picker has room for more. The pixelated
 * circle in place of the SPEC's arch (owner, 9 Dec 2026), right after the circle.
 */
enum class IconShape(val key: String) {
    CIRCLE("circle"),
    PIXEL_CIRCLE("pixel_circle"),
    SQUARE("square"),
    SLANTED("slanted"),
    ;

    companion object {
        fun of(key: String?): IconShape = entries.firstOrNull { it.key == key } ?: CIRCLE
    }
}
