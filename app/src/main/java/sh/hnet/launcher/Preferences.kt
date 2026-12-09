package sh.hnet.launcher

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import sh.hnet.launcher.search.SearchEngine

private val Context.settings by preferencesDataStore("settings")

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

    /** Settings › Home screen › Icon size (SPEC §4.2): medium by default. */
    val iconSize: Flow<IconSize> = context.settings.data.map { IconSize.of(it[ICON_SIZE]) }.distinctUntilChanged()

    suspend fun setIconSize(size: IconSize) {
        context.settings.edit { it[ICON_SIZE] = size.key }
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

    /** Restore defaults (Settings › Reset): every setting of this store back to its default. */
    suspend fun restoreDefaults() = context.settings.edit { it.clear() }

    private companion object {
        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
        val RECENT = booleanPreferencesKey("recent")
        val KEYBOARD_AT_ONCE = booleanPreferencesKey("keyboard_at_once")
        val NEW_APPS = booleanPreferencesKey("new_apps")
        val WALLPAPER_SCROLL = booleanPreferencesKey("wallpaper_scroll")
        val ICON_SIZE = stringPreferencesKey("icon_size")
        val ICON_SHAPE = stringPreferencesKey("icon_shape")
        val LABELS = booleanPreferencesKey("labels")
        val TWO_LINE_LABELS = booleanPreferencesKey("two_line_labels")
        val SEARCH_FIELD = booleanPreferencesKey("search_field")
        val SWIPE_DOWN = booleanPreferencesKey("swipe_down")
        val WIDGET_BOUND = booleanPreferencesKey("widget_bound")
        val DUPLICATES_SEEN = stringPreferencesKey("duplicates_seen")
        val DEFAULTS_OBSERVED = stringPreferencesKey("defaults_observed")
    }
}

/** The grid's choices (SPEC §15.2). */
val COLUMN_CHOICES = listOf(4, 5, 6)
val ROW_CHOICES = listOf(5, 6, 7)

/** The icon sizes (SPEC §4.2): small 48 dp, medium 56 dp, large 64 dp, each capped by the cell. */
enum class IconSize(val key: String, val dp: Int) {
    SMALL("small", 48),
    MEDIUM("medium", 56),
    LARGE("large", 64),
    ;

    companion object {
        fun of(key: String?): IconSize = entries.firstOrNull { it.key == key } ?: MEDIUM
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
