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

    /** Settings › Home screen › Wallpaper moves with pages (SPEC §4.1), on by default. */
    val wallpaperScroll: Flow<Boolean> = context.settings.data.map { it[WALLPAPER_SCROLL] ?: true }.distinctUntilChanged()

    /** Restore defaults (Settings › Reset): every setting of this store back to its default. */
    suspend fun restoreDefaults() = context.settings.edit { it.clear() }

    private companion object {
        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
        val RECENT = booleanPreferencesKey("recent")
        val KEYBOARD_AT_ONCE = booleanPreferencesKey("keyboard_at_once")
        val NEW_APPS = booleanPreferencesKey("new_apps")
        val WALLPAPER_SCROLL = booleanPreferencesKey("wallpaper_scroll")
    }
}
