package sh.hnet.launcher.layout

import sh.hnet.launcher.apps.AppKey
import sh.hnet.launcher.apps.Profile
import sh.hnet.launcher.layout.WaitingItem.Companion.DRAWER
import sh.hnet.launcher.layout.WaitingItem.Companion.IN_DOCK
import sh.hnet.launcher.layout.WaitingItem.Companion.IN_DRAWER_FOLDER
import sh.hnet.launcher.layout.WaitingItem.Companion.IN_FOLDER

/**
 * The layout of a backup (LOGIKA §20.1, §14.3): what goes into the file, and a restored layout whose items of apps not
 * installed yet wait aside with their places, coming back as the apps arrive. Pure Kotlin, unit-tested.
 *
 * `activities` answers for a package in a profile with its launcher activities, or null when it isn't installed.
 */
object Restore {
    /** [layout] as a backup holds it: nothing of Private Space, widgets as placeholders, widgets being added left out. */
    fun forBackup(layout: Layout): Layout {
        val without = LayoutOps.removeWhere(layout) { it.isPrivate() || (it is WidgetItem && !it.ready && !it.fromPlaceholder) }
        val grids = without.grids.mapValues { (_, grid) ->
            grid.copy(pages = grid.pages.map { page ->
                page.copy(items = page.items.map { placed ->
                    val widget = placed.item as? WidgetItem
                    if (widget == null) placed else placed.copy(item = widget.copy(appWidgetId = null, ready = true, fromPlaceholder = false))
                })
            })
        }
        return without.copy(
            grids = grids,
            drawerFolders = without.drawerFolders - Profile.PRIVATE,
            hidden = without.hidden.filter { it.profile != Profile.PRIVATE },
            waiting = without.waiting.filterNot { it.item.isPrivate() || (it.item is FolderItem && it.item.items.any { member -> member.isPrivate() }) },
        )
    }

    /**
     * A backup's [layout] made the one in use: cleaned as [forBackup], ids after the highest in it, and what isn't
     * installed set aside to wait ([park]); what waited in the file and is installed here placed ([settle]).
     */
    fun restored(layout: Layout, activities: (String, Profile) -> List<AppKey>?): Layout {
        val clean = forBackup(layout)
        val nextId = maxOf(clean.nextId, maxId(clean) + 1)
        return settle(park(clean.copy(nextId = nextId), activities), activities)
    }

    /** Every item of an app that isn't installed moved to [Layout.waiting], with its place; a folder with fewer than two apps there waits whole. */
    fun park(layout: Layout, activities: (String, Profile) -> List<AppKey>?): Layout {
        // An installed app whose launcher activity has another name here (another version, an alias) points at its first
        val retargeted = retargeted(layout, activities)
        return parkResolved(retargeted, activities)
    }

    private fun parkResolved(layout: Layout, activities: (String, Profile) -> List<AppKey>?): Layout {
        fun Item.missing(): Boolean = when (this) {
            is AppItem -> activities(app.packageName, app.profile) == null
            is ShortcutItem -> activities(shortcut.packageName, shortcut.profile) == null
            else -> false
        }
        val waiting = layout.waiting.toMutableList()

        /** [folder] with its missing apps waiting ([inFolder] their place), or null when it waits whole. */
        fun parkedFolder(folder: FolderItem, inFolder: Int, size: String): FolderItem? {
            val present = folder.items.filterNot { it.missing() }
            if (present.size < 2) return null
            folder.items.forEachIndexed { index, member ->
                if (member.missing()) waiting += WaitingItem(member, inFolder, index, folder = folder.id, size = size)
            }
            return if (present.size == folder.items.size) folder else folder.copy(items = present)
        }

        val grids = layout.grids.mapValues { (size, grid) ->
            grid.copy(pages = grid.pages.mapIndexed { pageIndex, page ->
                page.copy(items = page.items.mapNotNull { placed ->
                    val item = placed.item
                    when {
                        item is FolderItem -> parkedFolder(item, IN_FOLDER, size)?.let { placed.copy(item = it) }
                            ?: null.also { waiting += WaitingItem(item, pageIndex, placed.x, placed.y, size = size) }
                        item.missing() -> null.also { waiting += WaitingItem(item, pageIndex, placed.x, placed.y, size = size) }
                        else -> placed
                    }
                })
            })
        }
        val dock = layout.dock.mapIndexedNotNull { index, item ->
            when {
                item is FolderItem -> parkedFolder(item, IN_FOLDER, Layout.COMPACT)
                    ?: null.also { waiting += WaitingItem(item, IN_DOCK, index) }
                item.missing() -> null.also { waiting += WaitingItem(item, IN_DOCK, index) }
                else -> item
            }
        }
        val drawer = layout.drawerFolders.mapValues { (_, folders) ->
            folders.mapNotNull { folder ->
                parkedFolder(folder, IN_DRAWER_FOLDER, Layout.COMPACT) ?: null.also { waiting += WaitingItem(folder, DRAWER) }
            }
        }.filterValues { it.isNotEmpty() }
        return layout.copy(grids = grids, dock = dock, drawerFolders = drawer, waiting = waiting)
    }

    /** Every app icon whose activity isn't listed here, with its app installed, pointed at the app's first activity. */
    private fun retargeted(layout: Layout, activities: (String, Profile) -> List<AppKey>?): Layout {
        fun Item.fixed(): Item = when (this) {
            is AppItem -> activities(app.packageName, app.profile)?.let { keys -> if (app in keys || keys.isEmpty()) this else copy(app = keys.first()) } ?: this
            is FolderItem -> copy(items = items.map { it.fixed() })
            else -> this
        }
        return layout.copy(
            grids = layout.grids.mapValues { (_, grid) -> grid.copy(pages = grid.pages.map { page -> page.copy(items = page.items.map { it.copy(item = it.item.fixed()) }) }) },
            dock = layout.dock.map { it.fixed() },
            drawerFolders = layout.drawerFolders.mapValues { (_, folders) -> folders.map { it.fixed() as FolderItem } },
        )
    }

    /** What waits and whose apps are installed now put back: in its place when it is free, else in the first free cell. */
    fun settle(layout: Layout, activities: (String, Profile) -> List<AppKey>?): Layout {
        if (layout.waiting.isEmpty()) return layout
        var out = layout.copy(waiting = emptyList())
        // An app hidden meanwhile stays hidden: nothing of it comes back, not even inside a folder
        fun Item.hidden(): Boolean = when (this) {
            is AppItem -> LayoutOps.isHidden(layout, app.packageName, app.profile)
            is ShortcutItem -> LayoutOps.isHidden(layout, shortcut.packageName, shortcut.profile)
            else -> false
        }
        val still = mutableListOf<WaitingItem>()

        /** [item] pointing at an activity its app has, or null when the app has none (or isn't there). */
        fun resolved(item: Item): Item? = when (item) {
            is AppItem -> activities(item.app.packageName, item.app.profile)?.let { keys ->
                when {
                    // A paused profile lists none: the icon stays as it was
                    item.app in keys || keys.isEmpty() -> item
                    // Another version on this phone, its launcher activity renamed: the app's first one
                    else -> keys.firstOrNull()?.let { item.copy(app = it) }
                }
            }
            is ShortcutItem -> item.takeIf { activities(it.shortcut.packageName, it.shortcut.profile) != null }
            else -> item
        }

        for (waiting in layout.waiting) {
            if (waiting.item.hidden()) continue
            val item = (waiting.item as? FolderItem)?.let { folder -> folder.copy(items = folder.items.filterNot { it.hidden() }) } ?: waiting.item
            if (item is FolderItem) {
                val present = item.items.mapNotNull(::resolved)
                if (present.size < 2) {
                    still += waiting
                    continue
                }
                // The folder back with the apps that are there; the others wait inside it
                val inFolder = if (waiting.page == DRAWER) IN_DRAWER_FOLDER else IN_FOLDER
                item.items.forEachIndexed { index, member ->
                    if (resolved(member) == null) still += WaitingItem(member, inFolder, index, folder = item.id, size = waiting.size)
                }
                out = place(out, waiting, item.copy(items = present))
                continue
            }
            if (item is AppItem && activities(item.app.packageName, item.app.profile) == null ||
                item is ShortcutItem && activities(item.shortcut.packageName, item.shortcut.profile) == null
            ) {
                still += waiting
                continue
            }
            // Installed without a launcher activity: nothing to show
            val back = resolved(item) ?: continue
            out = place(out, waiting, back)
        }
        return out.copy(waiting = out.waiting + still)
    }

    /** [item] put where [waiting] says, or where it fits instead. */
    private fun place(layout: Layout, waiting: WaitingItem, item: Item): Layout {
        val size = waiting.size
        fun anywhere(): Layout = if (LayoutOps.grid(layout, size) == null) layout else LayoutOps.addToFirstFree(layout, item, size).first
        return when (waiting.page) {
            IN_DOCK -> if (layout.dock.size < LayoutOps.DOCK_CAPACITY) {
                layout.copy(dock = layout.dock.toMutableList().apply { add(waiting.x.coerceIn(0, layout.dock.size), item) })
            } else {
                anywhere()
            }
            IN_FOLDER -> intoHomeFolder(layout, waiting.folder, waiting.x, item, size) ?: anywhere()
            IN_DRAWER_FOLDER -> {
                val app = (item as? AppItem)?.app ?: return layout
                val profile = app.profile
                val folders = layout.drawerFolders[profile].orEmpty()
                // An app is in one drawer folder at most; without its folder it is loose in the drawer, as it is anyway
                if (folders.any { folder -> folder.items.any { (it as? AppItem)?.app == app } }) return layout
                val changed = folders.map { folder ->
                    if (folder.id != waiting.folder) folder
                    else folder.copy(items = folder.items.toMutableList().apply { add(waiting.x.coerceIn(0, folder.items.size), item) })
                }
                layout.copy(drawerFolders = layout.drawerFolders + (profile to changed))
            }
            DRAWER -> {
                val folder = item as? FolderItem ?: return layout
                val profile = (folder.items.first() as? AppItem)?.app?.profile ?: return layout
                val folders = layout.drawerFolders[profile].orEmpty()
                val taken = folders.flatMap { it.items }.mapNotNull { (it as? AppItem)?.app }.toSet()
                val members = folder.items.filter { (it as? AppItem)?.app !in taken }
                if (members.size < 2) layout else layout.copy(drawerFolders = layout.drawerFolders + (profile to folders + folder.copy(items = members)))
            }
            else -> {
                val grid = LayoutOps.grid(layout, size) ?: return layout
                val free = waiting.page in grid.pages.indices && waiting.x < grid.columns && waiting.y < grid.rows &&
                    LayoutOps.fits(LayoutOps.occupancy(grid, waiting.page), waiting.x, waiting.y, 1, 1)
                if (!free) return anywhere()
                val pages = grid.pages.toMutableList()
                pages[waiting.page] = pages[waiting.page].copy(items = pages[waiting.page].items + Placed(item, waiting.x, waiting.y))
                layout.copy(grids = layout.grids + (size to grid.copy(pages = pages)))
            }
        }
    }

    /** [item] put at [index] in the home screen's folder [id] (pages of [size] or the dock); null when there's no such folder. */
    private fun intoHomeFolder(layout: Layout, id: Long?, index: Int, item: Item, size: String): Layout? {
        id ?: return null
        var found = false
        fun Item.with(): Item = if (this is FolderItem && this.id == id) {
            found = true
            copy(items = items.toMutableList().apply { add(index.coerceIn(0, items.size), item) })
        } else {
            this
        }
        val dock = layout.dock.map { it.with() }
        val grid = LayoutOps.grid(layout, size)
        val pages = grid?.pages?.map { page -> page.copy(items = page.items.map { it.copy(item = it.item.with()) }) }
        if (!found) return null
        return layout.copy(dock = dock, grids = if (grid == null || pages == null) layout.grids else layout.grids + (size to grid.copy(pages = pages)))
    }

    /** Pages, dock, drawer folders, hidden apps' and waiting items: the highest id in use. */
    private fun maxId(layout: Layout): Long {
        var max = 0L
        fun Item.visit() {
            max = maxOf(max, id)
            if (this is FolderItem) items.forEach { it.visit() }
        }
        layout.grids.values.forEach { grid -> grid.pages.forEach { page -> page.items.forEach { it.item.visit() } } }
        layout.dock.forEach { it.visit() }
        layout.drawerFolders.values.forEach { folders -> folders.forEach { it.visit() } }
        layout.hidden.forEach { app -> app.taken.forEach { it.item.visit() } }
        layout.waiting.forEach { it.item.visit() }
        return max
    }

    private fun Item.isPrivate(): Boolean = when (this) {
        is AppItem -> app.profile == Profile.PRIVATE
        is ShortcutItem -> shortcut.profile == Profile.PRIVATE
        is WidgetItem -> profile == Profile.PRIVATE
        is FolderItem -> false
    }
}
