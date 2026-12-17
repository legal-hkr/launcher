package sh.hnet.launcher.backup

import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.edit
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import sh.hnet.launcher.BuildConfig
import sh.hnet.launcher.LauncherApplication
import sh.hnet.launcher.layout.Restore

/**
 * Backup and restore (SPEC §15.6, LOGIKA §20.1), as the family's: writes a file the user picked and reads one back; a
 * restore replaces the settings and the layout with the file's. Nothing is logged.
 */
class BackupManager(private val app: LauncherApplication, private val stamps: SharedPreferences) {
    private val resolver = app.contentResolver
    private val _lastBackup = MutableStateFlow(stamps.getLong(LAST_BACKUP, 0L).takeIf { it > 0 })

    /** When the last backup was saved on this phone; null before the first. Not a setting. */
    val lastBackup: StateFlow<Long?> = _lastBackup.asStateFlow()

    sealed interface Created {
        data class Saved(val fileName: String) : Created
        data class Failed(val fileName: String, val details: String) : Created
    }

    /** A picked file: checked ([check]), or not readable at all ([check] null, with [details]). */
    data class Picked(val fileName: String, val check: BackupCheck?, val details: String? = null)

    suspend fun create(uri: Uri): Created {
        val backup = snapshot()
        return withContext(Dispatchers.IO) {
            val fileName = displayName(uri) ?: uri.lastPathSegment.orEmpty()
            try {
                val text = Backup.encode(backup)
                (resolver.openOutputStream(uri, "wt") ?: throw IOException("No output")).use { it.write(text.toByteArray()) }
                val now = System.currentTimeMillis()
                stamps.edit { putLong(LAST_BACKUP, now) }
                _lastBackup.value = now
                Created.Saved(fileName)
            } catch (e: IOException) {
                Created.Failed(fileName, e.javaClass.simpleName + (e.message?.let { ": $it" } ?: ""))
            } catch (e: SecurityException) {
                Created.Failed(fileName, e.javaClass.simpleName)
            }
        }
    }

    /** Reads the picked file once and checks it; nothing changes yet. */
    suspend fun read(uri: Uri): Picked = withContext(Dispatchers.IO) {
        val fileName = displayName(uri) ?: uri.lastPathSegment.orEmpty()
        try {
            val bytes = (resolver.openInputStream(uri) ?: throw IOException("No input")).use { input ->
                val read = input.readNBytes(MAX_BYTES + 1)
                if (read.size > MAX_BYTES) return@withContext Picked(fileName, BackupCheck.NotOurs("Larger than ${MAX_BYTES / 1_048_576} MB"))
                read
            }
            Picked(fileName, Backup.check(bytes.toString(Charsets.UTF_8)))
        } catch (e: IOException) {
            Picked(fileName, null, e.javaClass.simpleName + (e.message?.let { ": $it" } ?: ""))
        } catch (e: SecurityException) {
            Picked(fileName, null, e.javaClass.simpleName)
        }
    }

    /** Replaces the settings and the layout with the backup's (main thread). A file without a layout leaves the layout. */
    suspend fun restore(backup: BackupFile) {
        app.preferences.replace(backup.settings)
        // As turning the setting off does: the record goes
        if (backup.settings.recentlyOpened == false) app.recents.clear()
        backup.layout?.let { layout ->
            app.home.start()
            app.apps.apps.first { it.loaded }
            app.home.layout.filterNotNull().first()
            app.home.restore(layout)
        }
    }

    private suspend fun snapshot(): BackupFile {
        app.home.start()
        val layout = app.home.layout.filterNotNull().first()
        return BackupFile(
            appVersion = BuildConfig.VERSION_NAME.removePrefix("v"),
            appVersionCode = BuildConfig.VERSION_CODE.toLong(),
            createdAt = Instant.now().toString(),
            settings = app.preferences.snapshot(),
            layout = Restore.forBackup(layout),
        )
    }

    /** The name the picker shows for [uri]; null when its provider doesn't say. Never logged. */
    private fun displayName(uri: Uri): String? = try {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val LAST_BACKUP = "last_backup"
        /** Far above any real backup: a layout of a few hundred items. */
        const val MAX_BYTES = 4_194_304
    }
}
