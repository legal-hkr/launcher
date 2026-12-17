package sh.hnet.launcher.layout

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import sh.hnet.launcher.apps.AppKey
import sh.hnet.launcher.apps.Profile
import sh.hnet.launcher.apps.ShortcutKey

/**
 * The home screen's layout (LOGIKA §3): pages of a grid, the dock and the drawer's folders, as one immutable value.
 * Every change is a pure function from a layout to a new one ([LayoutOps]); the model keeps the current value and
 * a writer stores it in `layout.json`. Profiles are stored by type, never by user; Private Space never appears here.
 * Pure Kotlin, unit-tested.
 */
@Serializable
data class Layout(
    val formatVersion: Int = FORMAT_VERSION,
    /** The id the next item gets. */
    val nextId: Long = 1,
    /** One grid per window size class (`compact` always; the larger ones come with large screens, LOGIKA §20.3). */
    val grids: Map<String, Grid> = emptyMap(),
    /** The dock's items in order (SPEC §5): apps, shortcuts, folders. */
    val dock: List<Item> = emptyList(),
    /** The drawer's folders, per profile (SPEC §6.7). */
    val drawerFolders: Map<Profile, List<FolderItem>> = emptyMap(),
    /** Hidden apps (SPEC §13), package + profile, with what their hiding took off the home screen. */
    val hidden: List<HiddenApp> = emptyList(),
    /** Items of a restored backup whose apps aren't installed yet (LOGIKA §14.3), each with where it stood. */
    val waiting: List<WaitingItem> = emptyList(),
) {
    companion object {
        const val FORMAT_VERSION = 1
        const val COMPACT = "compact"
    }
}

/**
 * A hidden app (SPEC §13, LOGIKA §17): [packageName] in [profile], and its icons and pinned shortcuts the hiding took
 * off the pages and the dock ([taken]), so Show can put them back where they were when the place is free.
 */
@Serializable
data class HiddenApp(val packageName: String, val profile: Profile, val taken: List<TakenItem> = emptyList())

/** An item hiding took away: on [page] at [x], [y]; a negative page for the dock or a folder (no place to go back to). */
@Serializable
data class TakenItem(val item: Item, val page: Int, val x: Int, val y: Int)

/**
 * An item of a restored backup waiting for its app (LOGIKA §14.3, §20.1) and where it stood in the [size] grid: on
 * [page] at [x], [y]; or, by a negative [page], in the dock at index [x] ([IN_DOCK]), in folder [folder] at index [x]
 * on the home screen ([IN_FOLDER]) or in the drawer ([IN_DRAWER_FOLDER]), or a whole drawer folder ([DRAWER]). A
 * folder waits whole while fewer than two of its apps are there.
 */
@Serializable
data class WaitingItem(val item: Item, val page: Int, val x: Int = 0, val y: Int = 0, val folder: Long? = null, val size: String = Layout.COMPACT) {
    companion object {
        const val IN_DOCK = -2
        const val IN_FOLDER = -3
        const val IN_DRAWER_FOLDER = -4
        const val DRAWER = -5
    }
}

/** A grid of [columns] × [rows] cells and its pages, the first one the default page. */
@Serializable
data class Grid(val columns: Int, val rows: Int, val pages: List<Page> = listOf(Page())) {
    init {
        require(columns > 0 && rows > 0) { "grid $columns × $rows" }
    }
}

@Serializable
data class Page(val items: List<Placed> = emptyList())

/** An item on a page, its top left cell at [x], [y], spanning [spanX] × [spanY] cells (icons and folders 1 × 1). */
@Serializable
data class Placed(val item: Item, val x: Int, val y: Int, val spanX: Int = 1, val spanY: Int = 1) {
    fun covers(cx: Int, cy: Int) = cx in x until x + spanX && cy in y until y + spanY
}

/** Something on the home screen. Each has an id of its own, kept across moves (folders, Undo, animation keys). */
@Serializable
sealed interface Item {
    val id: Long
}

@Serializable
@SerialName("app")
data class AppItem(override val id: Long, val app: AppKey) : Item

/** A pinned shortcut; its label is kept, since it can't be asked for while its app is missing. */
@Serializable
@SerialName("shortcut")
data class ShortcutItem(override val id: Long, val shortcut: ShortcutKey, val label: String) : Item

/** A folder of at least two apps or shortcuts, in its own order; the name may be empty (SPEC §8). */
@Serializable
@SerialName("folder")
data class FolderItem(override val id: Long, val name: String, val items: List<Item>) : Item

/**
 * A widget (stage 3): [provider] is the provider's flattened component. Without [appWidgetId] it is a placeholder
 * waiting to be added again (after a restore). Not [ready] while being added (the system's permission and the
 * provider's configuration still to come): its cells are kept, nothing shows, and a launcher that died meanwhile
 * drops it on the next start (LOGIKA §16).
 */
@Serializable
@SerialName("widget")
data class WidgetItem(
    override val id: Long,
    val appWidgetId: Int?,
    val provider: String,
    val profile: Profile,
    val ready: Boolean = true,
    /** A placeholder being added: a refusal or a launcher that died meanwhile turns it back into the placeholder. */
    val fromPlaceholder: Boolean = false,
) : Item {
    /** Restored from a backup and not added yet (SPEC §11.4, §15.6). */
    val placeholder: Boolean get() = appWidgetId == null && ready

    val packageName: String get() = provider.substringBefore('/')
}

/** `layout.json`: [encode] and [decode], with the version check (LOGIKA §4). */
object LayoutFormat {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    fun encode(layout: Layout): String = json.encodeToString(Layout.serializer(), layout)

    /** The layout in [text]; throws [UnreadableLayout] for a broken file or one from a newer version (kept aside, never overwritten). */
    fun decode(text: String): Layout {
        val version = try {
            json.parseToJsonElement(text).jsonObject["formatVersion"]?.jsonPrimitive?.int ?: 0
        } catch (e: IllegalArgumentException) {
            throw UnreadableLayout("not a layout", e)
        }
        if (version > Layout.FORMAT_VERSION) throw UnreadableLayout("format $version is newer than ${Layout.FORMAT_VERSION}", null)
        val layout = try {
            json.decodeFromString(Layout.serializer(), text)
        } catch (e: SerializationException) {
            throw UnreadableLayout("not a layout", e)
        } catch (e: IllegalArgumentException) {
            throw UnreadableLayout("not a layout", e)
        }
        check(layout)
        return layout
    }

    /** What the operations take for granted: a compact grid with a page, every item inside it; throws [UnreadableLayout]. */
    fun check(layout: Layout) {
        val compact = layout.grids[Layout.COMPACT] ?: throw UnreadableLayout("no ${Layout.COMPACT} grid", null)
        if (compact.pages.isEmpty()) throw UnreadableLayout("no page", null)
        for ((name, grid) in layout.grids) {
            for (placed in grid.pages.flatMap { it.items }) {
                if (placed.x < 0 || placed.y < 0 || placed.spanX < 1 || placed.spanY < 1 || placed.x + placed.spanX > grid.columns || placed.y + placed.spanY > grid.rows) {
                    throw UnreadableLayout("item ${placed.item.id} outside the $name grid", null)
                }
            }
        }
    }
}

class UnreadableLayout(message: String, cause: Throwable?) : Exception(message, cause)
