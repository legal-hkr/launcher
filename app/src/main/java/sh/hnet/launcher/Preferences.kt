package sh.hnet.launcher

import android.content.Context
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

    /** Restore defaults (Settings › Reset): every setting of this store back to its default. */
    suspend fun restoreDefaults() = context.settings.edit { it.clear() }

    private companion object {
        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
    }
}
