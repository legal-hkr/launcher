package sh.hnet.launcher.data

import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import sh.hnet.launcher.apps.AppKey
import sh.hnet.launcher.apps.Profile

/**
 * The launcher's own record of the last apps opened from it (SPEC §6.3 "Recently opened", LOGIKA §4, §7.3): at most
 * [MAX], newest first, never Private Space. Kept in its own file, not in the backup; turning the row off deletes it.
 * Pure Kotlin, unit-tested.
 */
object RecentList {
    const val MAX = 4

    /**
     * [list] with [key] moved to the front and without the apps [installed] no longer knows; at most [MAX] of each
     * profile, since the drawer shows the row per profile (SPEC §6.3). Unchanged for an app of Private Space.
     */
    fun pushed(list: List<AppKey>, key: AppKey, installed: (AppKey) -> Boolean = { true }): List<AppKey> =
        if (key.profile == Profile.PRIVATE) list else limited(listOf(key) + list.filter { it != key && installed(it) })

    /** The newest [MAX] of each profile, order kept. */
    private fun limited(list: List<AppKey>): List<AppKey> {
        val counts = HashMap<Profile, Int>()
        return list.filter { key -> (counts.merge(key.profile, 1, Int::plus) ?: 0) <= MAX }
    }

    @Serializable
    private data class RecentFile(val formatVersion: Int = FORMAT_VERSION, val apps: List<AppKey> = emptyList())

    private const val FORMAT_VERSION = 1
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(list: List<AppKey>): String = json.encodeToString(RecentFile.serializer(), RecentFile(apps = list.filter { it.profile != Profile.PRIVATE }))

    /** The list in [text]; empty for a file that can't be read or comes from a newer format (the record is only a convenience). */
    fun decode(text: String): List<AppKey> = try {
        json.decodeFromString(RecentFile.serializer(), text)
            .takeIf { it.formatVersion <= FORMAT_VERSION }
            ?.apps?.filter { it.profile != Profile.PRIVATE }?.let(::limited).orEmpty()
    } catch (_: SerializationException) {
        emptyList()
    } catch (_: IllegalArgumentException) {
        emptyList()
    }
}

/** [RecentList] in `recent.json` (app-private), written whole and atomically after each change, one file operation at a time in order. */
class RecentAppsStore(file: File, private val scope: CoroutineScope) {
    private val atomic = AtomicFile(file)
    private val io = Dispatchers.IO.limitedParallelism(1)
    private val _apps = MutableStateFlow<List<AppKey>>(emptyList())
    val apps: StateFlow<List<AppKey>> = _apps.asStateFlow()

    /** Set by [clear]: a file still being read must not bring the apps back. */
    private val cleared = AtomicBoolean(false)

    init {
        scope.launch(io) {
            val text = try { atomic.readFully().decodeToString() } catch (_: IOException) { return@launch }
            val read = RecentList.decode(text)
            if (cleared.get()) return@launch
            // An app opened while the file was being read stays in front; the merged list goes back to the file
            val merged = _apps.updateAndGet { current -> current.reversed().fold(read) { list, key -> RecentList.pushed(list, key) } }
            if (merged != read) write()
        }
    }

    /** [key] opened; apps [installed] no longer knows leave the list. */
    fun record(key: AppKey, installed: (AppKey) -> Boolean) {
        val before = _apps.value
        val after = _apps.updateAndGet { RecentList.pushed(it, key, installed) }
        if (after != before) scope.launch(io) { write() }
    }

    /** Forgets every app (the row turned off). */
    fun clear() {
        cleared.set(true)
        _apps.value = emptyList()
        scope.launch(io) { atomic.delete() }
    }

    /** Writes the list as it is when the write runs, so a write queued earlier never puts back an older list. */
    private fun write() {
        val text = RecentList.encode(_apps.value)
        val out = try { atomic.startWrite() } catch (_: IOException) { return }
        try {
            out.write(text.encodeToByteArray())
            atomic.finishWrite(out)
        } catch (_: IOException) {
            atomic.failWrite(out)
        }
    }
}
