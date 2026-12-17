package sh.hnet.launcher.layout

import sh.hnet.launcher.apps.AppKey
import sh.hnet.launcher.apps.Profile

/** A cell on a page. */
data class Cell(val page: Int, val x: Int, val y: Int)

/** Where a removed item stood, for Undo (LOGIKA §12.4). */
sealed interface Where {
    data class OnPage(val page: Int, val x: Int, val y: Int, val spanX: Int, val spanY: Int) : Where
    data class InDock(val index: Int) : Where

    /**
     * Inside the folder [folder] (named [name]) at [index]; [dissolvedInto] is the item the folder became when the
     * removal left it with one, so Undo can make the folder again in its place.
     */
    data class InFolder(val folder: Long, val index: Int, val name: String = "", val dissolvedInto: Long? = null) : Where
}

/** A layout after a drop, and where a page index of before the drop is now (empty pages went). */
class Dropped(val layout: Layout, val pageAfter: (Int) -> Int)

/** An item taken off the home screen, and where it was. */
data class Removed(val item: Item, val where: Where)

/**
 * The layout's operations (LOGIKA §3, §12–§14), each a pure function from a layout to a new one. Grids are looked at
 * per page as a matrix of taken cells; "first free" goes page by page, row by row. Pure Kotlin, unit-tested.
 */
object LayoutOps {
    /** The cells of [page] taken by items other than [except]: `taken[x][y]`. */
    fun occupancy(grid: Grid, page: Int, except: Long? = null): Array<BooleanArray> {
        val taken = Array(grid.columns) { BooleanArray(grid.rows) }
        grid.pages.getOrNull(page)?.items?.forEach { placed ->
            if (placed.item.id == except) return@forEach
            for (x in placed.x until minOf(placed.x + placed.spanX, grid.columns)) {
                for (y in placed.y until minOf(placed.y + placed.spanY, grid.rows)) taken[x][y] = true
            }
        }
        return taken
    }

    fun fits(taken: Array<BooleanArray>, x: Int, y: Int, w: Int, h: Int): Boolean {
        val columns = taken.size
        val rows = taken.firstOrNull()?.size ?: 0
        if (x < 0 || y < 0 || x + w > columns || y + h > rows) return false
        for (cx in x until x + w) for (cy in y until y + h) if (taken[cx][cy]) return false
        return true
    }

    /** The first free place for a [w] × [h] item from [fromPage] on, row by row; null when every page is full. */
    fun firstFree(grid: Grid, w: Int = 1, h: Int = 1, fromPage: Int = 0): Cell? {
        for (page in fromPage until grid.pages.size) {
            val taken = occupancy(grid, page)
            for (y in 0..grid.rows - h) for (x in 0..grid.columns - w) if (fits(taken, x, y, w, h)) return Cell(page, x, y)
        }
        return null
    }

    /** The free place for a [w] × [h] item on [page] nearest to [x], [y] (centers; ties row by row); null when the page has none. */
    fun nearestFree(grid: Grid, page: Int, w: Int, h: Int, x: Int, y: Int, except: Long? = null): Cell? {
        val taken = occupancy(grid, page, except)
        var best: Cell? = null
        var bestDistance = Int.MAX_VALUE
        for (cy in 0..grid.rows - h) for (cx in 0..grid.columns - w) {
            if (!fits(taken, cx, cy, w, h)) continue
            val distance = (cx - x) * (cx - x) + (cy - y) * (cy - y)
            if (distance < bestDistance) {
                bestDistance = distance
                best = Cell(page, cx, cy)
            }
        }
        return best
    }

    /** A new item id and the layout that counts it. */
    fun newId(layout: Layout): Pair<Layout, Long> = layout.copy(nextId = layout.nextId + 1) to layout.nextId

    fun grid(layout: Layout, size: String = Layout.COMPACT): Grid? = layout.grids[size]

    private fun withGrid(layout: Layout, size: String, grid: Grid) = layout.copy(grids = layout.grids + (size to grid))

    /** [item] in the first free cell (SPEC §10.2 Add to home screen, §4.1 new apps), on a new last page when all are full. */
    fun addToFirstFree(layout: Layout, item: Item, size: String = Layout.COMPACT, w: Int = 1, h: Int = 1): Pair<Layout, Cell> {
        val grid = grid(layout, size) ?: error("no $size grid")
        val spanX = w.coerceIn(1, grid.columns)
        val spanY = h.coerceIn(1, grid.rows)
        val cell = firstFree(grid, spanX, spanY) ?: Cell(grid.pages.size, 0, 0)
        val pages = if (cell.page < grid.pages.size) grid.pages else grid.pages + Page()
        val page = pages[cell.page]
        val placed = pages.toMutableList().apply { this[cell.page] = page.copy(items = page.items + Placed(item, cell.x, cell.y, spanX, spanY)) }
        return withGrid(layout, size, grid.copy(pages = placed)) to cell
    }

    /** [id] taken off a page or the dock, with where it was; the layout unchanged and null when it isn't there. */
    fun remove(layout: Layout, id: Long, size: String = Layout.COMPACT): Pair<Layout, Removed?> {
        val dockIndex = layout.dock.indexOfFirst { it.id == id }
        if (dockIndex >= 0) {
            return layout.copy(dock = layout.dock.filterIndexed { i, _ -> i != dockIndex }) to Removed(layout.dock[dockIndex], Where.InDock(dockIndex))
        }
        val grid = grid(layout, size) ?: return layout to null
        grid.pages.forEachIndexed { pageIndex, page ->
            val placed = page.items.firstOrNull { it.item.id == id } ?: return@forEachIndexed
            val pages = grid.pages.toMutableList().apply { this[pageIndex] = page.copy(items = page.items - placed) }
            return withGrid(layout, size, grid.copy(pages = pages)) to
                Removed(placed.item, Where.OnPage(pageIndex, placed.x, placed.y, placed.spanX, placed.spanY))
        }
        // Inside a folder on a page or in the dock: out of it; a folder left with one item becomes that item (SPEC §8.3)
        var removed: Removed? = null
        val after = mapTopLevel(layout, size) { item ->
            if (item !is FolderItem || removed != null) return@mapTopLevel item
            val index = item.items.indexOfFirst { it.id == id }
            if (index < 0) return@mapTopLevel item
            val left = item.items.filterIndexed { i, _ -> i != index }
            removed = Removed(item.items[index], Where.InFolder(item.id, index, item.name, left.singleOrNull()?.id))
            if (left.size == 1) left.single() else item.copy(items = left)
        }
        return if (removed != null) after to removed else layout to null
    }

    /** Every item on the pages and in the dock through [transform] (the same item to keep it), places kept. */
    /**
     * The item [id] on its page given the cells [x], [y], [w] × [h] (a widget's resize, SPEC §11.5); unchanged when
     * they leave the grid or take a cell another item has.
     */
    fun resizePlaced(layout: Layout, id: Long, x: Int, y: Int, w: Int, h: Int, size: String = Layout.COMPACT): Layout {
        val grid = grid(layout, size) ?: return layout
        val pageIndex = grid.pages.indexOfFirst { page -> page.items.any { it.item.id == id } }
        if (pageIndex < 0 || w < 1 || h < 1 || x < 0 || y < 0 || x + w > grid.columns || y + h > grid.rows) return layout
        if (!fits(occupancy(grid, pageIndex, id), x, y, w, h)) return layout
        val pages = grid.pages.toMutableList()
        pages[pageIndex] = pages[pageIndex].copy(items = pages[pageIndex].items.map { if (it.item.id == id) it.copy(x = x, y = y, spanX = w, spanY = h) else it })
        return withGrid(layout, size, grid.copy(pages = pages))
    }

    /** The widget [id] made [WidgetItem.ready] (its adding is done). */
    fun widgetReady(layout: Layout, id: Long, size: String = Layout.COMPACT): Layout =
        mapTopLevel(layout, size) { if (it is WidgetItem && it.id == id) it.copy(ready = true, fromPlaceholder = false) else it }

    /** The placeholder [id] being added with [appWidgetId] (SPEC §11.4). */
    fun addingPlaceholder(layout: Layout, id: Long, appWidgetId: Int, size: String = Layout.COMPACT): Layout =
        mapTopLevel(layout, size) { if (it is WidgetItem && it.id == id) it.copy(appWidgetId = appWidgetId, ready = false, fromPlaceholder = true) else it }

    /** On [page], every item [rows] rows higher where the cells above are free (the wizard's refused Clock widget). */
    fun shiftUp(layout: Layout, page: Int, rows: Int, size: String = Layout.COMPACT): Layout {
        val grid = grid(layout, size) ?: return layout
        val items = grid.pages.getOrNull(page)?.items ?: return layout
        if (items.any { it.y < rows }) return layout
        val pages = grid.pages.toMutableList()
        pages[page] = pages[page].copy(items = items.map { it.copy(y = it.y - rows) })
        return withGrid(layout, size, grid.copy(pages = pages))
    }

    /** Widget [id] changed by [change]. */
    fun mapWidget(layout: Layout, id: Long, size: String = Layout.COMPACT, change: (WidgetItem) -> WidgetItem): Layout =
        mapTopLevel(layout, size) { if (it is WidgetItem && it.id == id) change(it) else it }

    /** Widget [id] a placeholder again (its adding refused, or left unfinished). */
    fun backToPlaceholder(layout: Layout, id: Long, size: String = Layout.COMPACT): Layout =
        mapTopLevel(layout, size) { if (it is WidgetItem && it.id == id) it.copy(appWidgetId = null, ready = true, fromPlaceholder = false) else it }

    /** The widgets on the pages. */
    fun widgets(layout: Layout): List<WidgetItem> =
        layout.grids.values.flatMap { grid -> grid.pages.flatMap { page -> page.items.mapNotNull { it.item as? WidgetItem } } }

    /** Where [id] stands on the pages (its span included), or null. */
    fun placed(layout: Layout, id: Long, size: String = Layout.COMPACT): Placed? =
        grid(layout, size)?.pages?.firstNotNullOfOrNull { page -> page.items.firstOrNull { it.item.id == id } }

    private fun mapTopLevel(layout: Layout, size: String, transform: (Item) -> Item): Layout {
        val grid = grid(layout, size)
        val pages = grid?.pages?.map { page -> page.copy(items = page.items.map { it.copy(item = transform(it.item)) }) }
        val mapped = layout.copy(dock = layout.dock.map(transform))
        return if (grid != null && pages != null) withGrid(mapped, size, grid.copy(pages = pages)) else mapped
    }

    /** Whether [id] stands on a page or in the dock (not inside a folder). */
    private fun contains(layout: Layout, id: Long, size: String): Boolean =
        layout.dock.any { it.id == id } || grid(layout, size)?.pages?.any { page -> page.items.any { it.item.id == id } } == true

    /** The folder [id] on a page or in the dock. */
    fun folder(layout: Layout, id: Long, size: String = Layout.COMPACT): FolderItem? {
        (layout.dock.firstOrNull { it.id == id } as? FolderItem)?.let { return it }
        return grid(layout, size)?.pages?.firstNotNullOfOrNull { page -> page.items.firstOrNull { it.item.id == id }?.item as? FolderItem }
    }

    /**
     * A dragged [item] dropped on the icon [target] (SPEC §8.1): taken from where it was ([from]), then a new folder
     * [folderId] named [name] in the target's place holding both, or added at the end when the target is a folder.
     * Nothing changes when the target is gone meanwhile (it was the dragged item's own folder, now dissolved).
     */
    fun merge(layout: Layout, item: Item, from: Long?, target: Long, folderId: Long, name: String, size: String = Layout.COMPACT): Dropped {
        val base = from?.let { remove(layout, it, size).first } ?: layout
        var found = false
        val merged = mapTopLevel(base, size) { existing ->
            when {
                existing.id != target -> existing
                existing is FolderItem -> existing.copy(items = existing.items + item).also { found = true }
                else -> FolderItem(folderId, name, listOf(existing, item)).also { found = true }
            }
        }
        if (!found) return Dropped(layout) { it }
        val grid = grid(merged, size) ?: return Dropped(merged) { it }
        val (kept, pageAfter, indices) = dropEmptyPagesMapped(grid)
        return Dropped(withGrid(merged, size, kept).hiddenPagesAfter(indices), pageAfter)
    }

    /** The folder [id] named [name] (SPEC §8.4; empty allowed). */
    fun rename(layout: Layout, id: Long, name: String, size: String = Layout.COMPACT): Layout =
        mapTopLevel(layout, size) { if (it.id == id && it is FolderItem) it.copy(name = name) else it }

    /** In the folder [id], the item [item] moved to [index] (SPEC §8.3: drag to reorder). */
    fun reorder(layout: Layout, id: Long, item: Long, index: Int, size: String = Layout.COMPACT): Layout =
        mapTopLevel(layout, size) { existing ->
            if (existing.id != id || existing !is FolderItem) return@mapTopLevel existing
            val moving = existing.items.firstOrNull { it.id == item } ?: return@mapTopLevel existing
            val rest = existing.items.filter { it.id != item }
            existing.copy(items = rest.toMutableList().apply { add(index.coerceIn(0, rest.size), moving) })
        }

    /**
     * Undo of a removal (LOGIKA §12.4): back in the same place if it is free, else the nearest free one on that page,
     * else the first free one on the pages, else a new last page. A dock item goes back to its index.
     */
    fun undo(layout: Layout, removed: Removed, size: String = Layout.COMPACT): Layout = when (val where = removed.where) {
        // A dock filled meanwhile: to the pages, the dock never holds more than its capacity
        is Where.InDock -> if (layout.dock.size >= DOCK_CAPACITY) {
            addToFirstFree(layout, removed.item, size).first
        } else {
            layout.copy(dock = layout.dock.toMutableList().apply { add(where.index.coerceIn(0, layout.dock.size), removed.item) })
        }
        // Back into its folder; when the folder went (it was left with one item), the folder again in that item's place;
        // when even that item is gone, to the first free place
        is Where.InFolder -> if (folder(layout, where.folder, size) == null && where.dissolvedInto != null && contains(layout, where.dissolvedInto, size)) {
            mapTopLevel(layout, size) { existing ->
                if (existing.id != where.dissolvedInto) return@mapTopLevel existing
                val items = mutableListOf(existing).apply { add(where.index.coerceIn(0, 1), removed.item) }
                FolderItem(where.folder, where.name, items)
            }
        } else if (folder(layout, where.folder, size) != null) {
            mapTopLevel(layout, size) { existing ->
                if (existing.id == where.folder && existing is FolderItem) {
                    existing.copy(items = existing.items.toMutableList().apply { add(where.index.coerceIn(0, existing.items.size), removed.item) })
                } else {
                    existing
                }
            }
        } else {
            addToFirstFree(layout, removed.item, size).first
        }
        is Where.OnPage -> {
            val grid = grid(layout, size) ?: return layout
            val w = minOf(where.spanX, grid.columns)
            val h = minOf(where.spanY, grid.rows)
            val page = where.page.coerceAtMost(grid.pages.size - 1)
            val cell = Cell(page, where.x, where.y).takeIf { fits(occupancy(grid, page), it.x, it.y, w, h) }
                ?: nearestFree(grid, page, w, h, where.x, where.y)
                ?: firstFree(grid, w, h)
            if (cell == null) {
                withGrid(layout, size, grid.copy(pages = grid.pages + Page(listOf(Placed(removed.item, 0, 0, w, h)))))
            } else {
                val pages = grid.pages.toMutableList()
                pages[cell.page] = pages[cell.page].copy(items = pages[cell.page].items + Placed(removed.item, cell.x, cell.y, w, h))
                withGrid(layout, size, grid.copy(pages = pages))
            }
        }
    }

    /** Whether [app] has an icon anywhere on the home screen: pages, the dock, the folders in them. */
    fun containsApp(layout: Layout, app: AppKey): Boolean {
        fun Item.has(): Boolean = when (this) {
            is AppItem -> this.app == app
            is FolderItem -> items.any { it.has() }
            else -> false
        }
        return layout.dock.any { it.has() } || layout.grids.values.any { grid -> grid.pages.any { page -> page.items.any { it.item.has() } } }
    }

    /**
     * Everything of [packageName] in [profile] off the home screen (LOGIKA §14.2): its apps and shortcuts on pages, in
     * the dock and in folders; a folder left with one item becomes that item in its place, an empty one goes. Cells
     * stay empty, nothing moves. The drawer's folders lose the app the same way.
     */
    fun removePackage(layout: Layout, packageName: String, profile: Profile): Layout = removeWhere(layout) { item ->
        when (item) {
            is AppItem -> item.app.packageName == packageName && item.app.profile == profile
            is ShortcutItem -> item.shortcut.packageName == packageName && item.shortcut.profile == profile
            is WidgetItem -> item.provider.substringBefore('/') == packageName && item.profile == profile
            is FolderItem -> false
        }
    }

    /** Every item [gone] says off the home screen, folders included, as [removePackage] does it. */
    fun removeWhere(layout: Layout, gone: (Item) -> Boolean): Layout {
        fun Item.belongs(): Boolean = this !is FolderItem && gone(this)
        fun Item.cleaned(): Item? = when {
            belongs() -> null
            this is FolderItem -> {
                val left = items.filterNot { it.belongs() }
                when (left.size) {
                    items.size -> this
                    0 -> null
                    1 -> left.single()
                    else -> copy(items = left)
                }
            }
            else -> this
        }
        val grids = layout.grids.mapValues { (_, grid) ->
            grid.copy(pages = grid.pages.map { page -> page.copy(items = page.items.mapNotNull { placed -> placed.item.cleaned()?.let { placed.copy(item = it) } }) })
        }
        val folders = layout.drawerFolders.mapValues { (_, list) -> list.mapNotNull { it.cleaned() as? FolderItem } }
        return layout.copy(grids = grids, dock = layout.dock.mapNotNull { it.cleaned() }, drawerFolders = folders)
    }

    /** Every app key the layout's icons point at: pages, dock, folders, drawer folders. */
    fun appKeys(layout: Layout): Set<AppKey> {
        val keys = HashSet<AppKey>()
        fun Item.collect() {
            when (this) {
                is AppItem -> keys += app
                is FolderItem -> items.forEach { it.collect() }
                else -> {}
            }
        }
        layout.grids.values.forEach { grid -> grid.pages.forEach { page -> page.items.forEach { it.item.collect() } } }
        layout.dock.forEach { it.collect() }
        layout.drawerFolders.values.forEach { list -> list.forEach { it.collect() } }
        return keys
    }

    /**
     * Every icon of the app [from] pointed at [to] instead (an app back from the archive whose launcher activity was
     * renamed meanwhile): in its place, in the dock and in folders; nothing else changes.
     */
    fun retarget(layout: Layout, from: AppKey, to: AppKey): Layout {
        fun Item.moved(): Item = when (this) {
            is AppItem -> if (app == from) copy(app = to) else this
            is FolderItem -> copy(items = items.map { it.moved() })
            else -> this
        }
        val grids = layout.grids.mapValues { (_, grid) ->
            grid.copy(pages = grid.pages.map { page -> page.copy(items = page.items.map { placed -> placed.copy(item = placed.item.moved()) }) })
        }
        val folders = layout.drawerFolders.mapValues { (_, list) -> list.map { it.moved() as FolderItem } }
        return layout.copy(grids = grids, dock = layout.dock.map { it.moved() }, drawerFolders = folders)
    }

    /**
     * A dragged [item] dropped on [page] at [landing] (LOGIKA §11–12): taken from where it was ([from], its id, when it
     * was on the home screen), the items in its way moved, a page past the last one added for it, and afterwards the
     * pages left empty gone (except the first).
     */
    fun dropOnPage(layout: Layout, item: Item, from: Long?, page: Int, landing: Landing.Place, spanX: Int = 1, spanY: Int = 1, size: String = Layout.COMPACT): Dropped {
        val (base, removed) = from?.let { remove(layout, it, size) } ?: (layout to null)
        // Taken out of a folder of two: the folder became its other item, which takes the folder's move
        val dissolved = (removed?.where as? Where.InFolder)?.let { where -> where.dissolvedInto?.let { where.folder to it } }
        val moves = if (dissolved == null) landing.moves else landing.moves.mapKeys { (id, _) -> if (id == dissolved.first) dissolved.second else id }
        val grid = grid(base, size) ?: return Dropped(layout) { it }
        val pages = grid.pages.toMutableList()
        while (pages.size <= page) pages += Page()
        val moved = pages[page].items.map { placed -> moves[placed.item.id]?.let { placed.copy(x = it.x, y = it.y) } ?: placed }
        val dropped = Placed(item, landing.cell.x, landing.cell.y, spanX, spanY)
        pages[page] = if (overlaps(moved + dropped, grid.columns, grid.rows)) {
            // The page changed since the landing was worked out (an app placed there meanwhile): nothing is moved, the
            // item takes the nearest free place, else a new page
            val unchanged = grid.copy(pages = pages)
            val cell = nearestFree(unchanged, page, spanX, spanY, landing.cell.x, landing.cell.y)
            if (cell != null) {
                Page(pages[page].items + Placed(item, cell.x, cell.y, spanX, spanY))
            } else {
                pages += Page(listOf(Placed(item, 0, 0, spanX, spanY)))
                pages[page]
            }
        } else {
            Page(moved + dropped)
        }
        val (kept, pageAfter, indices) = dropEmptyPagesMapped(grid.copy(pages = pages))
        return Dropped(withGrid(base, size, kept).hiddenPagesAfter(indices), pageAfter)
    }

    /** Whether any two of [items] share a cell, or one reaches past a [columns] × [rows] grid. */
    private fun overlaps(items: List<Placed>, columns: Int, rows: Int): Boolean {
        val taken = Array(columns) { BooleanArray(rows) }
        for (placed in items) {
            if (placed.x < 0 || placed.y < 0 || placed.x + placed.spanX > columns || placed.y + placed.spanY > rows) return true
            for (x in placed.x until placed.x + placed.spanX) for (y in placed.y until placed.y + placed.spanY) {
                if (taken[x][y]) return true
                taken[x][y] = true
            }
        }
        return false
    }

    /** A dragged [item] put in the dock before [index] (counted without the item itself when it comes from the dock), taken from where it was. */
    fun dropInDock(layout: Layout, item: Item, from: Long?, index: Int, size: String = Layout.COMPACT): Dropped {
        val base = from?.let { remove(layout, it, size).first } ?: layout
        val dock = base.dock.toMutableList().apply { add(index.coerceIn(0, this.size), item) }
        val grid = grid(base, size) ?: return Dropped(base.copy(dock = dock)) { it }
        val (kept, pageAfter, indices) = dropEmptyPagesMapped(grid)
        return Dropped(withGrid(base, size, kept).copy(dock = dock).hiddenPagesAfter(indices), pageAfter)
    }

    /** [dropEmptyPages], and where each page index went (a removed page maps to the kept one before it). */
    private fun dropEmptyPagesMapped(grid: Grid): Triple<Grid, (Int) -> Int, List<Int>> {
        val kept = grid.pages.indices.filter { it == 0 || grid.pages[it].items.isNotEmpty() }
        return Triple(grid.copy(pages = kept.map { grid.pages[it] }), { old -> (kept.count { it <= old } - 1).coerceAtLeast(0) }, kept)
    }

    /** Hidden apps' remembered pages after only the pages [kept] (old indices, in order) stayed: a page gone, no place. */
    private fun Layout.hiddenPagesAfter(kept: List<Int>): Layout {
        val moved = if (hidden.isEmpty()) this else copy(hidden = hidden.map { app -> app.copy(taken = app.taken.map { if (it.page < 0) it else it.copy(page = kept.indexOf(it.page)) }) })
        // A restore's waiting items too: a page gone leaves them no place (-1: the first free cell)
        return if (waiting.isEmpty()) moved else moved.copy(waiting = waiting.map { if (it.page < 0 || it.size != Layout.COMPACT) it else it.copy(page = kept.indexOf(it.page)) })
    }

    /** Where hiding took an app icon out of the dock (its index in [TakenItem.x]). */
    const val TAKEN_FROM_DOCK = -2

    // The drawer's folders (SPEC §6.7): per profile, independent of the home screen, apps only; an app is in at most
    // one, and a folder left with one app goes (the app is loose in the drawer again)

    /** The drawer folder [id] in [profile]. */
    fun drawerFolder(layout: Layout, profile: Profile, id: Long): FolderItem? = layout.drawerFolders[profile]?.firstOrNull { it.id == id }

    /** The apps of [profile] inside its drawer folders. */
    fun inDrawerFolders(layout: Layout, profile: Profile): Set<AppKey> =
        layout.drawerFolders[profile].orEmpty().flatMap { folder -> folder.items.mapNotNull { (it as? AppItem)?.app } }.toSet()

    private fun withDrawerFolders(layout: Layout, profile: Profile, folders: List<FolderItem>): Layout {
        val kept = folders.filter { it.items.size >= 2 }
        return layout.copy(drawerFolders = if (kept.isEmpty()) layout.drawerFolders - profile else layout.drawerFolders + (profile to kept))
    }

    /** [app] out of its drawer folder in [profile], loose in the drawer again. */
    fun drawerTakeOut(layout: Layout, profile: Profile, app: AppKey): Layout {
        val folders = layout.drawerFolders[profile] ?: return layout
        return withDrawerFolders(layout, profile, folders.map { folder -> folder.copy(items = folder.items.filter { (it as? AppItem)?.app != app }) })
    }

    /**
     * [app] dropped on the loose app [target] in the drawer of [profile] (SPEC §6.7): a new drawer folder [folderId]
     * named [name] with both, in that order; [ids] are the items' ids. [app] leaves a drawer folder it was in.
     */
    fun drawerMerge(layout: Layout, profile: Profile, target: AppKey, app: AppKey, folderId: Long, ids: Pair<Long, Long>, name: String): Layout {
        if (target == app) return layout
        // Both out of any folder they were in (a folder not shown, with one app left installed, still holds it)
        val base = drawerTakeOut(drawerTakeOut(layout, profile, app), profile, target)
        val folder = FolderItem(folderId, name, listOf(AppItem(ids.first, target), AppItem(ids.second, app)))
        return withDrawerFolders(base, profile, base.drawerFolders[profile].orEmpty() + folder)
    }

    /** [app] dropped on the drawer folder [id] of [profile]: at its end (from another folder it leaves that one). */
    fun drawerAdd(layout: Layout, profile: Profile, id: Long, app: AppKey, itemId: Long): Layout {
        if (drawerFolder(layout, profile, id)?.items?.any { (it as? AppItem)?.app == app } == true) return layout
        val base = drawerTakeOut(layout, profile, app)
        // Taking it out may have dissolved the target (a folder of two it belonged to): then nothing to add to
        val folders = base.drawerFolders[profile].orEmpty()
        if (folders.none { it.id == id }) return layout
        return withDrawerFolders(base, profile, folders.map { if (it.id == id) it.copy(items = it.items + AppItem(itemId, app)) else it })
    }

    fun drawerRename(layout: Layout, profile: Profile, id: Long, name: String): Layout =
        withDrawerFolders(layout, profile, layout.drawerFolders[profile].orEmpty().map { if (it.id == id) it.copy(name = name) else it })

    fun drawerReorder(layout: Layout, profile: Profile, id: Long, item: Long, index: Int): Layout =
        withDrawerFolders(layout, profile, layout.drawerFolders[profile].orEmpty().map { folder ->
            if (folder.id != id) return@map folder
            val moving = folder.items.firstOrNull { it.id == item } ?: return@map folder
            val rest = folder.items.filter { it.id != item }
            folder.copy(items = rest.toMutableList().apply { add(index.coerceIn(0, rest.size), moving) })
        })

    /**
     * How many icons the dock takes (owner, 9 Dec 2026): no setting – the icons spread evenly anyway – and the same
     * whatever the grid, as many as the widest grid's row (6 columns), so changing columns never takes dock icons away.
     */
    const val DOCK_CAPACITY = 6

    // Hiding (SPEC §13, LOGIKA §17): the whole app, package + profile – its icons and pinned shortcuts leave the pages,
    // the dock and the folders (the drawer's too); the app keeps working

    fun isHidden(layout: Layout, packageName: String, profile: Profile): Boolean =
        layout.hidden.any { it.packageName == packageName && it.profile == profile }

    private fun Item.of(packageName: String, profile: Profile): Boolean = when (this) {
        is AppItem -> app.packageName == packageName && app.profile == profile
        is ShortcutItem -> shortcut.packageName == packageName && shortcut.profile == profile
        else -> false
    }

    /** [packageName] in [profile] hidden: its icons and shortcuts go; where they stood on the pages is kept. */
    fun hide(layout: Layout, packageName: String, profile: Profile, size: String = Layout.COMPACT): Layout {
        if (isHidden(layout, packageName, profile)) return layout
        val taken = mutableListOf<TakenItem>()
        grid(layout, size)?.pages?.forEachIndexed { index, page ->
            page.items.filter { it.item.of(packageName, profile) }.forEach { taken += TakenItem(it.item, index, it.x, it.y) }
        }
        // In the dock or a folder: no place of its own to go back to (a pinned shortcut is kept to be put back somewhere)
        fun collect(item: Item) {
            when {
                item is FolderItem -> item.items.forEach(::collect)
                item is ShortcutItem && item.of(packageName, profile) -> taken += TakenItem(item, -1, 0, 0)
            }
        }
        layout.dock.forEachIndexed { index, item ->
            when {
                item is AppItem && item.of(packageName, profile) -> taken += TakenItem(item, TAKEN_FROM_DOCK, index, 0)
                else -> collect(item)
            }
        }
        grid(layout, size)?.pages?.forEach { page -> page.items.forEach { if (it.item is FolderItem) collect(it.item) } }
        val without = removeWhere(layout) { it.of(packageName, profile) }
        // The drawer's folders let go of it too (a folder left with one app goes)
        val drawer = without.drawerFolders[profile]?.let { folders ->
            folders.map { folder -> folder.copy(items = folder.items.filterNot { it.of(packageName, profile) }) }.filter { it.items.size >= 2 }
        }
        val cleaned = if (drawer == null) without else without.copy(drawerFolders = if (drawer.isEmpty()) without.drawerFolders - profile else without.drawerFolders + (profile to drawer))
        return cleaned.copy(hidden = cleaned.hidden + HiddenApp(packageName, profile, taken))
    }

    /**
     * [packageName] in [profile] shown again (SPEC §13.3 Show): in the drawer always; what hiding took off the pages
     * back in its cell when that is free, and its pinned shortcuts that had no free cell in the first free one.
     */
    fun show(layout: Layout, packageName: String, profile: Profile, size: String = Layout.COMPACT): Layout {
        val entry = layout.hidden.firstOrNull { it.packageName == packageName && it.profile == profile } ?: return layout
        var out = layout.copy(hidden = layout.hidden - entry)
        for (taken in entry.taken) {
            if (taken.page == TAKEN_FROM_DOCK) {
                // Back in the dock at its place, while it has room
                if (out.dock.size < DOCK_CAPACITY) out = out.copy(dock = out.dock.toMutableList().apply { add(taken.x.coerceIn(0, out.dock.size), taken.item) })
                continue
            }
            val grid = grid(out, size) ?: break
            val free = taken.page in grid.pages.indices && fits(occupancy(grid, taken.page), taken.x, taken.y, 1, 1)
            out = when {
                free -> {
                    val pages = grid.pages.toMutableList()
                    pages[taken.page] = pages[taken.page].copy(items = pages[taken.page].items + Placed(taken.item, taken.x, taken.y))
                    withGrid(out, size, grid.copy(pages = pages))
                }
                // An app icon without its place is in the drawer anyway; a pinned shortcut would be lost
                taken.item is ShortcutItem -> addToFirstFree(out, taken.item, size).first
                else -> out
            }
        }
        return out
    }

    /** Pages left empty go, except the first (SPEC §4.1). */
    /**
     * The layout without its empty pages but the first (SPEC §4.1), hidden apps' remembered pages following; and the
     * indices of the pages that went.
     */
    fun withoutEmptyPages(layout: Layout, size: String = Layout.COMPACT): Pair<Layout, List<Int>> {
        val grid = grid(layout, size) ?: return layout to emptyList()
        val (kept, _, indices) = dropEmptyPagesMapped(grid)
        if (indices.size == grid.pages.size) return layout to emptyList()
        return withGrid(layout, size, kept).hiddenPagesAfter(indices) to grid.pages.indices.filter { it !in indices }
    }

    /** An empty page put back at [index] (Undo of what left it empty), hidden apps' remembered pages after it following. */
    fun insertPage(layout: Layout, index: Int, size: String = Layout.COMPACT): Layout {
        val grid = grid(layout, size) ?: return layout
        val at = index.coerceIn(0, grid.pages.size)
        val pages = grid.pages.toMutableList().apply { add(at, Page()) }
        val hidden = layout.hidden.map { app -> app.copy(taken = app.taken.map { if (it.page >= at) it.copy(page = it.page + 1) else it }) }
        val waiting = layout.waiting.map { if (it.size == size && it.page >= at) it.copy(page = it.page + 1) else it }
        return withGrid(layout, size, grid.copy(pages = pages)).copy(hidden = hidden, waiting = waiting)
    }

    fun dropEmptyPages(grid: Grid): Grid {
        val kept = grid.pages.filterIndexed { index, page -> index == 0 || page.items.isNotEmpty() }
        return grid.copy(pages = kept)
    }

    /**
     * The grid at [columns] × [rows] ([D1], LOGIKA §3.3): items stay where they fit; the others go to the nearest free
     * place on their page, and when it has none to a new page right after it. [span] gives an item's span in the new
     * grid (a widget keeps about its size on screen, so its cells change); spans larger than the new grid shrink.
     * Items of more than one cell are placed first, so a widget that grew keeps its place and icons make room.
     */
    fun resize(grid: Grid, columns: Int, rows: Int, span: (Placed) -> Pair<Int, Int> = { it.spanX to it.spanY }): Grid {
        val out = mutableListOf<Page>()
        for (page in grid.pages) {
            var current = Grid(columns, rows, listOf(Page()))
            val moved = mutableListOf<Placed>()
            for (placed in page.items.sortedByDescending { it.spanX * it.spanY > 1 }) {
                val (spanX, spanY) = span(placed)
                val w = spanX.coerceIn(1, columns)
                val h = spanY.coerceIn(1, rows)
                val sized = placed.copy(spanX = w, spanY = h)
                if (fits(occupancy(current, 0), placed.x, placed.y, w, h)) current = current.withItem(0, sized) else moved += sized
            }
            val overflow = mutableListOf<Grid>()
            for (placed in moved) {
                val near = nearestFree(current, 0, placed.spanX, placed.spanY, placed.x.coerceAtMost(columns - 1), placed.y.coerceAtMost(rows - 1))
                if (near != null) {
                    current = current.withItem(0, placed.copy(x = near.x, y = near.y))
                    continue
                }
                // The pages added after this one, filled in turn
                val target = overflow.indexOfFirst { firstFree(it, placed.spanX, placed.spanY) != null }
                val extra = if (target >= 0) overflow[target] else Grid(columns, rows, listOf(Page())).also { overflow += it }
                val index = if (target >= 0) target else overflow.lastIndex
                val cell = firstFree(extra, placed.spanX, placed.spanY)!!
                overflow[index] = extra.withItem(0, placed.copy(x = cell.x, y = cell.y))
            }
            out += current.pages[0]
            overflow.forEach { out += it.pages[0] }
        }
        return Grid(columns, rows, out.ifEmpty { listOf(Page()) })
    }

    private fun Grid.withItem(page: Int, placed: Placed): Grid =
        copy(pages = pages.toMutableList().apply { this[page] = this[page].copy(items = this[page].items + placed) })

    /**
     * The starting layout (LOGIKA §14.4, [D3]): [dock] in the dock and [firstRow] in the first row of page 1, as many
     * as fit. Ids from 1.
     */
    fun starting(columns: Int, rows: Int, dock: List<AppKey>, firstRow: List<AppKey>, firstId: Long = 1L, rowY: Int = 0): Layout {
        var id = firstId
        val dockItems = dock.map { AppItem(id++, it) }
        val row = firstRow.take(columns).mapIndexed { x, app -> Placed(AppItem(id++, app), x, rowY.coerceIn(0, rows - 1)) }
        return Layout(nextId = id, grids = mapOf(Layout.COMPACT to Grid(columns, rows, listOf(Page(row)))), dock = dockItems)
    }
}
