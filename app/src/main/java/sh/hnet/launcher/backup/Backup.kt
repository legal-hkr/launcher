package sh.hnet.launcher.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import sh.hnet.launcher.layout.Layout
import sh.hnet.launcher.layout.LayoutFormat
import sh.hnet.launcher.layout.UnreadableLayout

/**
 * The launcher's backup file (SPEC §15.6, LOGIKA §20.1), shaped as the family's: the settings and the layout – every
 * grid, the dock, folders with their names, widgets as placeholders, pinned shortcuts, the hidden apps and what waits
 * for its app. Not in it: anything of Private Space, widget ids, users' numbers, the Recently opened record, the app
 * language. Pure Kotlin, unit-tested.
 */
@Serializable
data class BackupFile(
    val format: String = FORMAT,
    val formatVersion: Int = FORMAT_VERSION,
    val appVersion: String,
    val appVersionCode: Long,
    /** ISO 8601, UTC. */
    val createdAt: String,
    val settings: BackupSettings = BackupSettings(),
    /** Absent: a restore leaves the layout as it is. */
    val layout: Layout? = null,
) {
    companion object {
        const val FORMAT = "sh.hnet.launcher.backup"
        const val FORMAT_VERSION = 1
    }
}

/** Every setting may be absent (a backup from before it existed): a restore then leaves the default. */
@Serializable
data class BackupSettings(
    /** "duckduckgo" or "browser". */
    val searchEngine: String? = null,
    val recentlyOpened: Boolean? = null,
    val keyboardAtOnce: Boolean? = null,
    val newAppsOnHome: Boolean? = null,
    val wallpaperScroll: Boolean? = null,
    /** "circle", "pixel_circle", "square" or "slanted". */
    val iconShape: String? = null,
    val labels: Boolean? = null,
    val twoLineLabels: Boolean? = null,
    val themedIcons: Boolean? = null,
    val themedIconsInDrawer: Boolean? = null,
    val notificationDots: Boolean? = null,
    val searchField: Boolean? = null,
    val swipeDown: Boolean? = null,
)

/** What a picked file turned out to be, before anything changes. */
sealed interface BackupCheck {
    data class Valid(val backup: BackupFile) : BackupCheck

    /** Not JSON, JSON of something else, or a layout the launcher couldn't use. */
    data class NotOurs(val details: String) : BackupCheck

    /** Made by a later version with a format this one doesn't know. */
    data class Newer(val formatVersion: Int) : BackupCheck
}

object Backup {
    /** Lenient on what it reads (unknown fields from later versions within the format), plain on what it writes; items typed as in `layout.json`. */
    val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        prettyPrintIndent = "  "
        encodeDefaults = true
        explicitNulls = false
        classDiscriminator = "type"
    }

    fun encode(backup: BackupFile): String = json.encodeToString(BackupFile.serializer(), backup)

    /** Checks [text] in order: JSON at all, our format, a version we read, the content, then the layout as `layout.json` is checked. */
    fun check(text: String): BackupCheck {
        val root = try {
            json.parseToJsonElement(text).jsonObject
        } catch (e: SerializationException) {
            return BackupCheck.NotOurs(e.message ?: "Not JSON")
        } catch (e: IllegalArgumentException) {
            return BackupCheck.NotOurs(e.message ?: "Not a JSON object")
        }
        if (root.string("format") != BackupFile.FORMAT) return BackupCheck.NotOurs("format: ${root.string("format") ?: "absent"}")
        val version = root["formatVersion"]?.jsonPrimitive?.intOrNull ?: return BackupCheck.NotOurs("formatVersion absent")
        if (version > BackupFile.FORMAT_VERSION) return BackupCheck.Newer(version)
        val backup = try {
            json.decodeFromJsonElement(BackupFile.serializer(), root)
        } catch (e: SerializationException) {
            return BackupCheck.NotOurs(e.message ?: "Malformed backup")
        } catch (e: IllegalArgumentException) {
            return BackupCheck.NotOurs(e.message ?: "Malformed backup")
        }
        backup.layout?.let { layout ->
            if (layout.formatVersion > Layout.FORMAT_VERSION) return BackupCheck.Newer(version)
            try {
                LayoutFormat.check(layout)
            } catch (e: UnreadableLayout) {
                return BackupCheck.NotOurs("layout: ${e.message}")
            } catch (e: IllegalArgumentException) {
                return BackupCheck.NotOurs("layout: ${e.message}")
            }
        }
        return BackupCheck.Valid(backup)
    }

    private fun JsonObject.string(key: String): String? = try {
        this[key]?.jsonPrimitive?.contentOrNull
    } catch (_: IllegalArgumentException) {
        null
    }
}
