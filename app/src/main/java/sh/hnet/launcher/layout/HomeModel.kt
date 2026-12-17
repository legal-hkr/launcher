package sh.hnet.launcher.layout

import sh.hnet.launcher.ui.home.PAGE_PADDING
import sh.hnet.launcher.GridChoice
import sh.hnet.launcher.WIZARD_PENDING
import android.content.Context
import android.content.pm.ApplicationInfo
import java.io.File
import java.text.Collator
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import sh.hnet.launcher.Preferences
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.ShortcutKey
import sh.hnet.launcher.apps.ShortcutEntry
import sh.hnet.launcher.widgets.Span
import sh.hnet.launcher.widgets.WidgetOutcome
import sh.hnet.launcher.widgets.WidgetProvider
import sh.hnet.launcher.widgets.Widgets
import sh.hnet.launcher.apps.DefaultApps
import sh.hnet.launcher.apps.AppKey
import sh.hnet.launcher.apps.AppList
import sh.hnet.launcher.apps.AppRepository
import sh.hnet.launcher.apps.PackageEvent
import sh.hnet.launcher.apps.Profile
import sh.hnet.launcher.data.LayoutRead
import sh.hnet.launcher.data.LayoutStore

/**
 * The home screen's layout as the process keeps it (LOGIKA §3–4, §14): read from `layout.json` once, the starting
 * layout on a first start, changed only through [LayoutOps] on the main thread, written after every change. Follows
 * the apps: a removed app's icons go, a new one lands in the first free cell when the setting says so.
 */
class HomeModel(
    private val context: Context,
    private val scope: CoroutineScope,
    private val apps: AppRepository,
    private val preferences: Preferences,
    private val widgets: Widgets,
) {
    private val store = LayoutStore(File(context.filesDir, "layout.json"), scope)
    private val _layout = MutableStateFlow<Layout?>(null)
    /** The layout; null until it is read (or made). */
    val layout: StateFlow<Layout?> = _layout.asStateFlow()

    private val _problems = MutableSharedFlow<UnreadableLayout>(replay = 1)
    /** A layout file that couldn't be read (kept aside as `layout.json.broken`): the home screen reports it once. */
    val problems: SharedFlow<UnreadableLayout> = _problems.asSharedFlow()

    private var started = false

    private val _fresh = MutableStateFlow<Boolean?>(null)
    /** Whether this process made the starting layout because there was no `layout.json` (a new install); null until read. */
    val fresh: StateFlow<Boolean?> = _fresh.asStateFlow()

    /** Reads the layout (or makes the starting one) and starts following the apps; once per process, main thread. */
    fun start() {
        if (started) return
        started = true
        // Events from the first moment on, kept until the layout is there: none is lost while it is read or made
        val events = Channel<PackageEvent>(Channel.UNLIMITED)
        scope.launch(Dispatchers.Main) { apps.events.collect { events.send(it) } }
        scope.launch(Dispatchers.Main) {
            val read = store.read()
            val list = apps.apps.first { it.loaded }
            val layout = when (read) {
                // What waited for its app after a restore and came meanwhile goes to its place
                is LayoutRead.Found -> Restore.settle(dropMissing(withGridChoice(read.layout)), activitiesIn(list))
                LayoutRead.Missing -> {
                    // A new install: the wizard is due (LOGIKA §20.2), kept before the starting layout is written, so a
                    // process that ends before Home is pressed (Settings opened from the app info) doesn't lose it
                    if (preferences.wizard.first() == null) preferences.setWizard(WIZARD_PENDING)
                    starting(list.of(Profile.MAIN))
                }
                is LayoutRead.Broken -> {
                    // A file that couldn't be put aside is never written over
                    if (!read.keptAside) store.readOnly = true
                    _problems.emit(read.error)
                    starting(list.of(Profile.MAIN))
                }
            }
            // The host's unused ids go only beside a layout that was read: a broken file kept aside may still hold them
            set(withWidgetsCleaned(layout, deleteUnused = read is LayoutRead.Found))
            _fresh.value = read is LayoutRead.Missing
            // Pins: beside a layout that was read the system learns which it holds (stale ones are let go); beside a
            // broken one nothing is unpinned, a fixed file may still want them
            told = pinsOf(_layout.value ?: layout)
            compareWithSystem = read is LayoutRead.Found
            scope.launch(Dispatchers.Main) {
                // One at a time, in order: an older unpin arriving after a newer pin would lose a shortcut for good
                for ((key, ids) in pinRequests) {
                    if (apps.pinShortcuts(key.first, key.second, ids.toList())) {
                        requested.removeAll { it.packageName == key.first && it.profile == key.second && it.id in ids }
                    } else {
                        // Not told (no home role, a locked profile): told again at the next change
                        told = told?.minus(key)
                    }
                }
            }
            refreshPinned()
            scope.launch(Dispatchers.Main) { apps.shortcutsChanged.collect { refreshPinned() } }
            // What a restore keeps waiting comes with any change of the apps, not only an install: a profile resumed or
            // set up, an app enabled or back from the archive
            scope.launch(Dispatchers.Main) {
                apps.apps.collect { list ->
                    val current = _layout.value ?: return@collect
                    if (current.waiting.isEmpty() || !list.loaded) return@collect
                    val settled = Restore.settle(current, activitiesIn(list))
                    if (settled != current) set(settled)
                }
            }
            for (event in events) {
                try {
                    onPackage(event)
                } catch (_: IOException) {
                    // The settings couldn't be read (new apps on the home screen): this one event is skipped
                }
            }
        }
    }

    /** The home screen has reported the unreadable file: not again on its next start. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun problemShown() = _problems.resetReplayCache()

    /** Writes a change still waiting (the home screen goes to the background). */
    fun flush() = store.flush()

    /** Settings › Home screen › Grid and icon size (SPEC §15.2, LOGIKA [D1]): the one layout rebuilt for the new grid. */
    fun resizeGrid(columns: Int, rows: Int) {
        val current = _layout.value ?: return
        val resized = resized(current, columns, rows)
        if (resized !== current) set(resized)
    }

    /** [layout] in a [columns] × [rows] grid; the same layout when it has that grid. */
    private fun resized(layout: Layout, columns: Int, rows: Int): Layout {
        val grid = LayoutOps.grid(layout) ?: return layout
        if (grid.columns == columns && grid.rows == rows) return layout
        // Hidden apps' remembered cells mean nothing in the new grid (they are in the drawer; shortcuts go to free cells)
        val hidden = layout.hidden.map { app -> app.copy(taken = app.taken.map { if (it.page >= 0) it.copy(page = -1) else it }) }
        // So do the cells a restore's waiting items keep (-1: the first free cell when they come)
        val waiting = layout.waiting.map { if (it.size == Layout.COMPACT && it.page >= 0) it.copy(page = -1) else it }
        // The pages' area in dp, as laid out (or estimated before the home screen was drawn), split into other cells: a
        // widget keeps about its size on screen and at least its provider's minimum (left at its cells, a widget came out
        // cut in the smaller cells of 5 × 6, owner, 16 Dec 2026)
        val area = cells
        val width = area.width * area.columns
        val height = area.height * area.rows
        val resizedGrid = LayoutOps.resize(grid, columns, rows) { placed ->
            val info = (placed.item as? WidgetItem)?.appWidgetId?.let(widgets::info)
            if (info == null) placed.spanX to placed.spanY
            else widgets.carried(info, Span(placed.spanX, placed.spanY), width / grid.columns, height / grid.rows, width / columns, height / rows, columns, rows).let { it.x to it.y }
        }
        return layout.copy(grids = layout.grids + (Layout.COMPACT to resizedGrid), hidden = hidden, waiting = waiting)
    }

    /**
     * Settings › Home screen › Reset layout (SPEC §15.2): pages and the dock as at the start, in the grid in use; the
     * drawer's folders stay (they aren't the home screen). New ids follow the old ones, so none is used twice.
     */
    fun resetLayout() {
        scope.launch(Dispatchers.Main) {
            apps.apps.first { it.loaded }
            val defaults = apps.defaultApps()
            // After the only suspension: the layout, the apps and the ids as they are now (package events, new apps
            // or a drawer folder change while the default apps were asked are kept, not overwritten)
            val current = _layout.value ?: return@launch
            val grid = LayoutOps.grid(current) ?: return@launch
            // Hidden apps stay hidden (SPEC §15.2 resets only the pages and the dock) and out of the starting layout; their
            // shortcuts stay theirs, without places
            val hiddenKeys = current.hidden.map { it.packageName to it.profile }.toSet()
            val visible = apps.apps.value.of(Profile.MAIN).filter { (it.key.packageName to it.key.profile) !in hiddenKeys }
            val fresh = startingFrom(defaults, visible, grid.columns, grid.rows, current.nextId)
            val hidden = current.hidden.map { app -> app.copy(taken = app.taken.filter { it.item is ShortcutItem }.map { it.copy(page = -1) }) }
            set(fresh.copy(drawerFolders = current.drawerFolders, hidden = hidden))
            // The widgets went with the pages (SPEC §15.2): their ids too
            LayoutOps.widgets(current).mapNotNull { it.appWidgetId }.forEach(widgets::delete)
        }
    }

    /**
     * A backup's [restoredLayout] in place of this one (SPEC §15.6, LOGIKA §20.1): the current widgets' ids go, what
     * isn't installed waits for its app. Its pins follow at the next refresh; shortcuts the apps don't offer go then.
     */
    fun restore(restoredLayout: Layout) {
        val current = _layout.value ?: return
        val restored = Restore.restored(restoredLayout, activitiesIn(apps.apps.value))
        // Undo offered for the old layout means nothing in this one (its ids may be taken here)
        removalMarks.clear()
        pageDrops.clear()
        hideChanges.clear()
        set(withGridChoice(restored))
        LayoutOps.widgets(current).mapNotNull { it.appWidgetId }.forEach(widgets::delete)
        scope.launch(Dispatchers.Main) { refreshPinned() }
    }

    /**
     * The first run's starting layout (SPEC §18 step 5, LOGIKA §20.2) as it would replace the one made at the start, in
     * the grid in use: the dock of default apps and, unless [empty], the first row – under [clock] (the family's Clock
     * widget, as wide as the grid allows and two rows high, as a placeholder here) when given. Also the wizard's
     * preview. Null without a layout.
     */
    suspend fun proposedStartingLayout(clock: WidgetProvider?, empty: Boolean): Layout? {
        apps.apps.first { it.loaded }
        val defaults = apps.defaultApps()
        // After the suspensions: the layout and the apps as they are now
        val current = _layout.value ?: return null
        val grid = LayoutOps.grid(current) ?: return null
        val hiddenKeys = current.hidden.map { it.packageName to it.profile }.toSet()
        val visible = apps.apps.value.of(Profile.MAIN).filter { (it.key.packageName to it.key.profile) !in hiddenKeys }
        val area = cells
        val span = clock?.takeIf { !empty }?.let { provider ->
            val natural = widgets.span(provider.info, area.width, area.height, grid.columns, grid.rows)
            val limits = widgets.limits(provider.info, natural, area.width, area.height, grid.columns, grid.rows)
            Span(
                if (limits.horizontal) grid.columns.coerceIn(limits.minW, limits.maxW) else natural.x,
                if (limits.vertical) 2.coerceIn(limits.minH, limits.maxH) else natural.y,
            ).takeIf { it.x <= grid.columns && it.y < grid.rows }
        }
        val fresh = startingFrom(defaults, visible, grid.columns, grid.rows, current.nextId, rowY = span?.y ?: 0)
            // Empty home screen: the dock only
            .let { if (empty) it.copy(grids = it.grids.mapValues { (_, g) -> g.copy(pages = listOf(Page())) }) else it }
        // The drawer's folders and the hidden apps stay
        val layout = fresh.copy(drawerFolders = current.drawerFolders, hidden = current.hidden.map { app -> app.copy(taken = app.taken.filter { it.item is ShortcutItem }.map { it.copy(page = -1) }) })
        if (clock == null || span == null) return layout
        val (counted, id) = LayoutOps.newId(layout)
        val item = WidgetItem(id, null, clock.component.flattenToString(), clock.profile)
        val pages = LayoutOps.grid(counted)!!.pages
        return counted.copy(grids = counted.grids + (Layout.COMPACT to LayoutOps.grid(counted)!!.copy(pages = listOf(pages[0].copy(items = listOf(Placed(item, 0, 0, span.x, span.y)) + pages[0].items)) + pages.drop(1))))
    }

    /**
     * [proposedStartingLayout] put in place; the old pages' widgets go. Its Clock widget is a draft until its adding ends:
     * its item id, its widget id and its span, for [sh.hnet.launcher.widgets.WidgetSetupActivity]; null without one.
     */
    suspend fun useStartingLayout(clock: WidgetProvider?, empty: Boolean): Triple<Long, Int, Span>? {
        val proposed = proposedStartingLayout(clock, empty) ?: return null
        val current = _layout.value ?: return null
        LayoutOps.widgets(current).mapNotNull { it.appWidgetId }.forEach(widgets::delete)
        val widget = LayoutOps.widgets(proposed).firstOrNull()
        if (widget == null) {
            set(proposed)
            return null
        }
        val appWidgetId = widgets.allocate()
        set(LayoutOps.addingPlaceholder(proposed, widget.id, appWidgetId).let { LayoutOps.mapWidget(it, widget.id) { w -> w.copy(fromPlaceholder = false) } })
        val placed = LayoutOps.placed(proposed, widget.id) ?: return null
        startingClock = widget.id to placed.spanY
        return Triple(widget.id, appWidgetId, Span(placed.spanX, placed.spanY))
    }

    /** The wizard's Clock widget being added and its rows: refused, the first row moves up into its place. */
    private var startingClock: Pair<Long, Int>? = null

    /**
     * The restored widget [itemId] being added (SPEC §11.4 Add): its new id, or null when it isn't a placeholder (any
     * more). A refusal turns it back into the placeholder ([widgetAdded]).
     */
    fun addPlaceholder(itemId: Long): Int? {
        val current = _layout.value ?: return null
        val widget = LayoutOps.placed(current, itemId)?.item as? WidgetItem ?: return null
        if (!widget.placeholder) return null
        val appWidgetId = widgets.allocate()
        set(LayoutOps.addingPlaceholder(current, itemId, appWidgetId))
        return appWidgetId
    }

    /** [entry] in the first free cell (SPEC §10.2 Add to home screen); the page it went to, from 1. */
    fun addToHome(entry: AppEntry): Int? {
        val current = _layout.value?.takeIf { it.grids[Layout.COMPACT] != null } ?: return null
        val (counted, id) = LayoutOps.newId(current)
        val (layout, cell) = LayoutOps.addToFirstFree(counted, AppItem(id, entry.key))
        set(layout)
        return cell.page + 1
    }

    /**
     * A dragged [item] (null: [app] from the drawer, a new item) dropped on [page] at [landing] (SPEC §7.2); the
     * index of that page afterwards (empty pages before it may have gone).
     */
    fun dropOnPage(item: Item?, app: AppKey?, page: Int, landing: Landing.Place, span: Span = Span(1, 1), shortcut: ShortcutEntry? = null): Pair<Int, Long>? {
        val current = _layout.value?.takeIf { it.grids[Layout.COMPACT] != null } ?: return null
        val (layout, dropped) = itemFor(current, item, app, shortcut) ?: return null
        val result = LayoutOps.dropOnPage(layout, dropped, item?.id, page, landing, span.x, span.y)
        set(result.layout)
        // Where it is: another place than the landing when the page changed meanwhile
        return (pageOf(dropped.id) ?: result.pageAfter(page)) to dropped.id
    }

    /** A dragged [item] (null: [app] from the drawer) put in the dock before [index] (SPEC §5.2); where [shownPage] is afterwards, and the item's id. */
    fun dropInDock(item: Item?, app: AppKey?, index: Int, shownPage: Int, shortcut: ShortcutEntry? = null): Pair<Int, Long>? {
        val current = _layout.value ?: return null
        val (layout, dropped) = itemFor(current, item, app, shortcut) ?: return null
        val result = LayoutOps.dropInDock(layout, dropped, item?.id, index)
        set(result.layout)
        return result.pageAfter(shownPage) to dropped.id
    }

    /**
     * The dragged item, or a new one (the layout counting its id): a pinned shortcut for [shortcut] taken out of an
     * app's menu (SPEC §10.1; it is pinned once the layout holds it), else an app icon for [app] from the drawer.
     */
    private fun itemFor(layout: Layout, item: Item?, app: AppKey?, shortcut: ShortcutEntry? = null): Pair<Layout, Item>? = when {
        item != null -> layout to item
        shortcut != null -> LayoutOps.newId(layout).let { (counted, id) ->
            shortcutAdditions++
            requested += shortcut.key
            _pinned.value += shortcut.key to shortcut
            counted to ShortcutItem(id, shortcut.key, shortcut.shortLabel.ifEmpty { shortcut.longLabel })
        }
        app != null -> LayoutOps.newId(layout).let { (counted, id) -> counted to AppItem(id, app) }
        else -> null
    }

    /**
     * A widget dragged out of the picker dropped on [page] at [landing] (SPEC §11.1): not ready until its adding ends,
     * as [addWidget]. Its item id, its widget id and where the page is afterwards.
     */
    fun addWidgetAt(provider: WidgetProvider, span: Span, page: Int, landing: Landing.Place): Triple<Long, Int, Int>? {
        val current = _layout.value?.takeIf { it.grids[Layout.COMPACT] != null } ?: return null
        val (counted, id) = LayoutOps.newId(current)
        val appWidgetId = widgets.allocate()
        val item = WidgetItem(id, appWidgetId, provider.component.flattenToString(), provider.profile, ready = false)
        val result = LayoutOps.dropOnPage(counted, item, null, page, landing, span.x, span.y)
        set(result.layout)
        return Triple(id, appWidgetId, result.pageAfter(page))
    }

    /**
     * A dragged [item] (null: [app] from the drawer) dropped on the icon [target] (SPEC §8.1): a new folder named by
     * the apps' category, or the target folder taking it. Where the target's page is afterwards, and the folder's id.
     */
    fun merge(item: Item?, app: AppKey?, target: Long, shownPage: Int): Triple<Int, Long, Boolean>? {
        val current = _layout.value ?: return null
        val (counted, dropped) = itemFor(current, item, app) ?: return null
        val (layout, folderId) = LayoutOps.newId(counted)
        val existing = LayoutOps.folder(current, target)
        val name = if (existing == null) defaultFolderName(target, dropped, current) else ""
        val result = LayoutOps.merge(layout, dropped, item?.id, target, folderId, name)
        if (result.layout === layout) return null
        set(result.layout)
        return Triple(result.pageAfter(shownPage), existing?.id ?: folderId, existing == null)
    }

    /** The folder [id] named [name] (SPEC §8.4). */
    fun rename(id: Long, name: String) {
        _layout.value?.let { set(LayoutOps.rename(it, id, name.trim())) }
    }

    /** In the folder [id], [item] moved to [index] (SPEC §8.3). */
    fun reorder(id: Long, item: Long, index: Int) {
        _layout.value?.let { set(LayoutOps.reorder(it, id, item, index)) }
    }

    /** [app] dropped on the loose app [target] in the drawer of [profile] (SPEC §6.7): a new drawer folder; its id. */
    fun drawerMerge(profile: Profile, target: AppKey, app: AppKey): Long? {
        var layout = _layout.value ?: return null
        val ids = LongArray(3) { LayoutOps.newId(layout).let { (counted, id) -> layout = counted; id } }
        val name = categoryName(apps.apps.value.find(target), apps.apps.value.find(app))
        set(LayoutOps.drawerMerge(layout, profile, target, app, ids[0], ids[1] to ids[2], name))
        return ids[0]
    }

    /** [app] dropped on the drawer folder [id] of [profile]. */
    fun drawerAdd(profile: Profile, id: Long, app: AppKey) {
        val current = _layout.value ?: return
        val (layout, itemId) = LayoutOps.newId(current)
        val after = LayoutOps.drawerAdd(layout, profile, id, app, itemId)
        if (after !== layout) set(after)
    }

    /** [app] out of its drawer folder, loose in the drawer again. */
    fun drawerTakeOut(profile: Profile, app: AppKey) {
        _layout.value?.let { set(LayoutOps.drawerTakeOut(it, profile, app)) }
    }

    fun drawerRename(profile: Profile, id: Long, name: String) {
        _layout.value?.let { set(LayoutOps.drawerRename(it, profile, id, name.trim())) }
    }

    fun drawerReorder(profile: Profile, id: Long, item: Long, index: Int) {
        _layout.value?.let { set(LayoutOps.drawerReorder(it, profile, id, item, index)) }
    }

    /** The two apps' common category as the system names it, or empty (SPEC §8.4). */
    private fun categoryName(a: AppEntry?, b: AppEntry?): String {
        val first = a?.info?.applicationInfo?.category
        val second = b?.info?.applicationInfo?.category
        if (first == null || first != second || first == ApplicationInfo.CATEGORY_UNDEFINED) return ""
        return ApplicationInfo.getCategoryTitle(context, first)?.toString().orEmpty()
    }

    /**
     * A new folder's name (SPEC §8.4): the category of the two apps as the system knows it, in its language ("Social"
     * / "Społecznościowe"), when both have the same one; otherwise empty.
     */
    private fun defaultFolderName(target: Long, dropped: Item, layout: Layout): String {
        fun categoryOf(item: Item?): Int? = (item as? AppItem)?.let { apps.apps.value.find(it.app) }?.info?.applicationInfo?.category
        val targetItem = layout.dock.firstOrNull { it.id == target }
            ?: layout.grids.values.firstNotNullOfOrNull { grid -> grid.pages.firstNotNullOfOrNull { page -> page.items.firstOrNull { it.item.id == target }?.item } }
        val a = categoryOf(targetItem)
        val b = categoryOf(dropped)
        if (a == null || a != b || a == ApplicationInfo.CATEGORY_UNDEFINED) return ""
        return ApplicationInfo.getCategoryTitle(context, a)?.toString().orEmpty()
    }

    /** [id] off the home screen (SPEC §7.2 Remove); what Undo needs to put it back. */
    fun remove(id: Long): Removed? {
        val current = _layout.value ?: return null
        val (layout, removed) = LayoutOps.remove(current, id)
        removed?.let { removalMarks[it] = pageDrops.size }
        // A shortcut stays pinned while Undo is offered
        (removed?.item as? ShortcutItem)?.let { hold(it.shortcut) }
        if (removed != null) set(layout)
        return removed
    }

    /**
     * A widget of [provider] at [span] in the first place that fits (SPEC §11.1 tap), a new page when none; not
     * ready until its adding ends ([widgetAdded]). Its item id, its widget id and the page, or null without a layout.
     */
    fun addWidget(provider: WidgetProvider, span: Span): Triple<Long, Int, Int>? {
        val current = _layout.value?.takeIf { it.grids[Layout.COMPACT] != null } ?: return null
        val (counted, id) = LayoutOps.newId(current)
        val appWidgetId = widgets.allocate()
        val item = WidgetItem(id, appWidgetId, provider.component.flattenToString(), provider.profile, ready = false)
        val (layout, cell) = LayoutOps.addToFirstFree(counted, item, w = span.x, h = span.y)
        set(layout)
        return Triple(id, appWidgetId, cell.page)
    }

    /**
     * [packageName] in [profile] hidden (SPEC §13.2); the layout before and after, for Undo ([undoHide]). The app's
     * recents go too.
     */
    fun hide(packageName: String, profile: Profile): HideChange? {
        val current = _layout.value ?: return null
        val after = LayoutOps.hide(current, packageName, profile)
        if (after === current) return null
        set(after)
        return HideChange(current, after).also { hideChanges += it }
    }

    /** Several apps hidden at once (the default apps' duplicates, SPEC §13.4); before and after, for Undo. */
    fun hideAll(keys: List<Pair<String, Profile>>): HideChange? {
        val current = _layout.value ?: return null
        val after = keys.fold(current) { layout, (packageName, profile) -> LayoutOps.hide(layout, packageName, profile) }
        if (after === current) return null
        set(after)
        return HideChange(current, after).also { hideChanges += it }
    }

    /** Undo of [hideAll]. */
    fun undoHideAll(change: HideChange, keys: List<Pair<String, Profile>>) {
        hideChanges -= change
        if (_layout.value === change.after) set(change.before) else keys.forEach { (packageName, profile) -> show(packageName, profile) }
    }

    /** A hiding's Undo has passed. */
    fun forgetHide(change: HideChange) {
        hideChanges -= change
    }

    /** Undo of a hiding: the layout as it was when nothing changed since, else Show. */
    fun undoHide(change: HideChange, packageName: String, profile: Profile) {
        hideChanges -= change
        if (_layout.value === change.after) set(change.before) else show(packageName, profile)
    }

    /**
     * Settings › Hidden apps › Show (SPEC §13.3). What comes back must still be there: icons of activities gone, and
     * shortcuts the app removed meanwhile (once the system's pins are known), don't.
     */
    fun show(packageName: String, profile: Profile) {
        val current = _layout.value ?: return
        val entry = current.hidden.firstOrNull { it.packageName == packageName && it.profile == profile } ?: return
        val pinnedKnown = pinsKnown
        val kept = entry.copy(taken = entry.taken.filter { taken -> (taken.item as? ShortcutItem)?.let { !pinnedKnown || it.shortcut in _pinned.value } ?: true })
        val shown = LayoutOps.show(current.copy(hidden = current.hidden - entry + kept), packageName, profile)
        set(withoutMissingActivities(shown, packageName))
    }

    /** Whether the system's pinned shortcuts were read at least once. */
    private var pinsKnown = false

    /**
     * Pages left empty (by a removal, a hiding, an uninstall) go, but the first (SPEC §4.1). Undo still offered for
     * what left them empty brings them back (the owner, 9 Dec 2026): each pass of drops is logged for it.
     */
    fun dropEmptyPages() {
        val current = _layout.value ?: return
        val (after, dropped) = LayoutOps.withoutEmptyPages(current)
        if (dropped.isEmpty()) return
        // Nothing to undo: the log starts anew
        if (removalMarks.isEmpty()) pageDrops.clear()
        pageDrops += dropped
        // A hiding whose Undo is offered: its layout before keeps the page; after the drop it is still the one to undo
        hideChanges.forEach { if (it.after === current) it.after = after }
        set(after)
    }

    /** The passes of page drops so far, each the indices that went (in the indexing before that pass). */
    private val pageDrops = mutableListOf<List<Int>>()

    /** Removals whose Undo is offered, and how many passes of page drops there were when they were made. */
    private val removalMarks = java.util.IdentityHashMap<Removed, Int>()

    /** Hidings whose Undo is offered. */
    private val hideChanges = mutableListOf<HideChange>()

    /** A hiding: the layout before, and after (following page drops made since). */
    class HideChange(val before: Layout, var after: Layout)

    /**
     * [removed] as it stands now: a page index moved by drops since, or – its page gone – that page put back in [layout]
     * where it was.
     */
    private fun alignedWithDrops(layout: Layout, removed: Removed): Pair<Layout, Removed> {
        val mark = removalMarks.remove(removed) ?: return layout to removed
        val where = removed.where as? Where.OnPage ?: return layout to removed
        var page = where.page
        var gone = false
        for (pass in pageDrops.drop(mark)) {
            if (!gone && page in pass) gone = true
            page -= pass.count { it < page }
        }
        val base = if (gone) LayoutOps.insertPage(layout, page) else layout
        return base to removed.copy(where = where.copy(page = page))
    }

    /** Widget [id] resized to [x], [y], [w] × [h] cells (SPEC §11.5); nothing when the cells aren't free. */
    /** Whether the widget took the cells (they may have been taken meanwhile). */
    fun resizeWidget(id: Long, x: Int, y: Int, w: Int, h: Int): Boolean {
        val current = _layout.value ?: return false
        val resized = LayoutOps.resizePlaced(current, id, x, y, w, h)
        if (resized === current) return false
        set(resized)
        return true
    }

    /** The adding of widget [itemId] ended (SPEC §11.2–11.3): it shows, or it goes with its id and its cells are free. */
    fun widgetAdded(itemId: Long, appWidgetId: Int, outcome: WidgetOutcome) {
        scope.launch(Dispatchers.Main) {
            // After a process death the adding may end before the layout is read again
            val current = layout.filterNotNull().first()
            pendingAdds -= itemId
            val wasClock = startingClock?.first == itemId
            val there = LayoutOps.placed(current, itemId)?.item is WidgetItem
            val fromPlaceholder = (LayoutOps.placed(current, itemId)?.item as? WidgetItem)?.fromPlaceholder == true
            if (outcome == WidgetOutcome.ADDED && there) {
                set(LayoutOps.widgetReady(current, itemId))
                if (wasClock) startingClock = null
                preferences.setWidgetBound()
                return@launch
            }
            // Refused, cancelled, or its place gone meanwhile (Reset layout): no widget, its id deleted, an extra page
            // made for it gone too
            if (there && fromPlaceholder) {
                // A restored widget's Add refused: the placeholder again, for another try
                set(LayoutOps.backToPlaceholder(current, itemId))
            } else if (there) {
                val removed = LayoutOps.remove(current, itemId).first
                // The wizard's Clock refused: its row moves up, leaving no gap at the top of the first page
                val clock = startingClock?.takeIf { it.first == itemId }
                set(if (clock != null) LayoutOps.shiftUp(removed, 0, clock.second) else removed)
                if (wasClock) startingClock = null
                // As after any removal: hidden apps' pages and Undo follow the pages that go
                dropEmptyPages()
            }
            widgets.delete(appWidgetId)
            if (outcome != WidgetOutcome.ADDED) widgets.report(outcome)
        }
    }

    /** Widgets being added by [sh.hnet.launcher.widgets.WidgetSetupActivity]: spared when the layout is read again. */
    private val pendingAdds = mutableSetOf<Long>()

    /** The setup activity runs for [itemId] (also when it came back in a new process). */
    fun addingWidget(itemId: Long) {
        pendingAdds += itemId
    }

    /** A removed widget's id goes once its Undo has passed (LOGIKA §13.3), unless it came back meanwhile. */
    fun forgetRemoved(removed: Removed) {
        removalMarks.remove(removed)
        (removed.item as? ShortcutItem)?.let { shortcut ->
            release(shortcut.shortcut)
            _layout.value?.let(::syncPins)
            return
        }
        val widget = removed.item as? WidgetItem ?: return
        val back = _layout.value?.let { layout -> LayoutOps.widgets(layout).any { it.id == widget.id } } == true
        if (!back) widget.appWidgetId?.let(widgets::delete)
    }

    /**
     * The read layout without widgets whose adding a dead launcher left unfinished, and the host without ids no
     * widget uses (LOGIKA §16).
     */
    private fun withWidgetsCleaned(layout: Layout, deleteUnused: Boolean): Layout {
        val drafts = LayoutOps.widgets(layout).filter { !it.ready && it.id !in pendingAdds }
        // A placeholder being added stays a placeholder
        val placeholders = drafts.filter { it.fromPlaceholder }.fold(layout) { out, widget -> LayoutOps.backToPlaceholder(out, widget.id) }
        val cleaned = if (drafts.none { !it.fromPlaceholder }) placeholders else LayoutOps.removeWhere(placeholders) { item -> drafts.any { !it.fromPlaceholder && it.id == item.id } }
        if (deleteUnused) {
            widgets.deleteUnused(LayoutOps.widgets(cleaned).mapNotNull { it.appWidgetId }.toSet())
        } else {
            drafts.mapNotNull { it.appWidgetId }.forEach(widgets::delete)
        }
        return cleaned
    }

    /**
     * Puts [removed] back, unless its app was uninstalled meanwhile (it would hold a cell without an icon); the page it
     * came back to (when it is on a page), for showing it.
     */
    fun undo(removed: Removed): Int? {
        val item = removed.item
        if (item is ShortcutItem) {
            release(item.shortcut)
            // Its app gone, or its shortcut no longer pinned (the app removed it): it would come back as a ghost
            val appThere = apps.apps.value.of(item.shortcut.profile).any { it.key.packageName == item.shortcut.packageName }
            if (!appThere || item.shortcut !in _pinned.value) {
                removalMarks.remove(removed)
                _layout.value?.let(::syncPins)
                return null
            }
            shortcutAdditions++
        }
        if (item is AppItem && apps.apps.value.find(item.app) == null) {
            removalMarks.remove(removed)
            return null
        }
        // A widget whose app went meanwhile would only show its failed frame: it goes for good, its id too
        if (item is WidgetItem && item.appWidgetId != null && widgets.info(item.appWidgetId) == null) {
            removalMarks.remove(removed)
            widgets.delete(item.appWidgetId)
            return null
        }
        // A folder whose apps were uninstalled meanwhile comes back without them (dissolved when one is left); nothing of
        // an app hidden meanwhile comes back
        val now = _layout.value ?: return null
        // Its page may have gone meanwhile (left empty by it): it comes back
        val (current, aligned) = alignedWithDrops(now, removed)
        val restored = withoutMissingActivities(LayoutOps.undo(current, aligned), null, storageOut)
        val hidden = current.hidden.map { it.packageName to it.profile }.toSet()
        set(LayoutOps.removeWhere(restored) { item ->
            (item is AppItem && (item.app.packageName to item.app.profile) in hidden) || (item is ShortcutItem && (item.shortcut.packageName to item.shortcut.profile) in hidden)
        })
        // Null in the dock and in folders; a dock filled meanwhile sent it to the pages
        return pageOf(item.id)
    }

    /** The page [id] stands on, or null. */
    private fun pageOf(id: Long): Int? = _layout.value?.let { layout -> LayoutOps.grid(layout)?.pages?.indexOfFirst { page -> page.items.any { it.item.id == id } }?.takeIf { it >= 0 } }

    private fun set(layout: Layout) {
        _layout.value = layout
        store.save(layout)
        syncPins(layout)
    }

    // Pinned shortcuts (SPEC §4.1, LOGIKA §16): the system keeps a launcher's pinned shortcuts as long as the launcher
    // says it holds them. Every change of the home screen tells it, per package and profile, the ids there now.

    private val _pinned = MutableStateFlow<Map<ShortcutKey, ShortcutEntry>>(emptyMap())
    /** The pinned shortcuts as the system has them (their labels, icons, whether enabled), for drawing them. */
    val pinned: StateFlow<Map<ShortcutKey, ShortcutEntry>> = _pinned.asStateFlow()

    /** What the system was last told, per package and profile; null until it is known what it holds. */
    private var told: Map<Pair<String, Profile>, Set<String>>? = null

    /**
     * Shortcuts removed with Undo still offered, counted (the same shortcut may be on the screen twice): they stay
     * pinned until it has passed – an unpinned shortcut that exists only as a pin can't be pinned again.
     */
    private val held = mutableMapOf<ShortcutKey, Int>()

    /** Whether the system's own pins are still to be read once (beside a layout that was read): stale ones go then. */
    private var compareWithSystem = false

    /** The pin calls, made one at a time in order. */
    private val pinRequests = Channel<Pair<Pair<String, Profile>, Set<String>>>(Channel.UNLIMITED)

    /** Counts the home screen's own additions of shortcuts: a refresh asked before one mustn't take it away. */
    private var shortcutAdditions = 0

    /**
     * Shortcuts put on the home screen from an app's menu whose pinning the system hasn't confirmed yet: a refresh
     * before that (or after a failed try) mustn't conclude they are gone.
     */
    private val requested = mutableSetOf<ShortcutKey>()

    private fun hold(key: ShortcutKey) {
        held[key] = (held[key] ?: 0) + 1
    }

    private fun release(key: ShortcutKey) {
        val left = (held[key] ?: 0) - 1
        if (left > 0) held[key] = left else held -= key
    }

    private fun pinsOf(layout: Layout): Map<Pair<String, Profile>, Set<String>> {
        val keys = mutableListOf<ShortcutKey>()
        fun collect(item: Item) {
            when (item) {
                is ShortcutItem -> keys += item.shortcut
                is FolderItem -> item.items.forEach(::collect)
                else -> Unit
            }
        }
        layout.dock.forEach(::collect)
        layout.grids.values.forEach { grid -> grid.pages.forEach { page -> page.items.forEach { collect(it.item) } } }
        // A hidden app's pinned shortcuts stay pinned: Show puts them back
        layout.hidden.forEach { hidden -> hidden.taken.forEach { collect(it.item) } }
        return (keys + held.keys).groupBy({ it.packageName to it.profile }, { it.id }).mapValues { it.value.toSet() }
    }

    private fun syncPins(layout: Layout) {
        val before = told ?: return
        val now = pinsOf(layout)
        told = now
        for (key in before.keys + now.keys) {
            val ids = now[key].orEmpty()
            if (ids != before[key].orEmpty()) pinRequests.trySend(key to ids)
        }
    }

    /**
     * The pinned shortcuts asked again (at the start, after a change of any app's shortcuts). Shortcuts on the home
     * screen that the system no longer has (their app removed them) go, in profiles that could be asked.
     */
    private suspend fun refreshPinned() {
        val additions = shortcutAdditions
        val pins = apps.pinnedShortcuts() ?: return
        val found = pins.found
        // Something was added while the system was asked: its answer may predate that, so it only adds what it knows
        if (shortcutAdditions != additions) {
            _pinned.value += found
            return
        }
        _pinned.value = found
        pinsKnown = true
        // Beside a layout that was read, once: the system learns that pins the home screen doesn't hold go (in the
        // profiles that answered; the others keep what they have)
        if (compareWithSystem) {
            compareWithSystem = false
            val system = found.keys.groupBy({ it.packageName to it.profile }, { it.id }).mapValues { it.value.toSet() }
            told = told.orEmpty().filterKeys { it.second !in pins.answered } + system
            _layout.value?.let(::syncPins)
        }
        val current = _layout.value ?: return
        val gone = LayoutOps.removeWhere(current) { it is ShortcutItem && it.shortcut.profile in pins.answered && it.shortcut !in found && it.shortcut !in held && it.shortcut !in requested }
        // A hidden app's shortcuts too, kept for Show
        val pruned = gone.copy(hidden = gone.hidden.map { app ->
            app.copy(taken = app.taken.filter { taken ->
                val shortcut = (taken.item as? ShortcutItem)?.shortcut
                shortcut == null || shortcut.profile !in pins.answered || shortcut in found || shortcut in requested
            })
        })
        if (pruned != current) set(pruned)
    }

    /** The home screen's cells in dp and the grid, as last laid out (widget sizes outside the home screen, SPEC §11.7). */
    var cells: Cells = Cells(0f, 0f, 0, 0)
        get() {
            if (field.columns <= 0) return estimatedCells()
            // The grid changed while the home screen wasn't drawn: the same area in the new number of cells
            val grid = _layout.value?.let { LayoutOps.grid(it) } ?: return field
            if (grid.columns == field.columns && grid.rows == field.rows) return field
            return Cells(field.width * field.columns / grid.columns, field.height * field.rows / grid.rows, grid.columns, grid.rows)
        }

    data class Cells(val width: Float, val height: Float, val columns: Int, val rows: Int)

    /** Before the home screen was ever laid out in this process: from the screen's size and the grid. */
    private fun estimatedCells(): Cells {
        val grid = _layout.value?.let { LayoutOps.grid(it) }
        val columns = grid?.columns ?: GridChoice.MEDIUM.columns
        val rows = grid?.rows ?: GridChoice.MEDIUM.rows
        val configuration = context.resources.configuration
        // The bars, the field, the dock and the indicator take about this much of the height (SPEC §4.1)
        return Cells((configuration.screenWidthDp - PAGE_PADDING.value * 2) / columns, (configuration.screenHeightDp - ESTIMATED_CHROME_DP) / rows, columns, rows)
    }

    private val _added = MutableStateFlow<Int?>(null)
    /** A pin request accepted while the home screen didn't show: the page it went to, said once it shows (SPEC §11.7). */
    val added: StateFlow<Int?> = _added.asStateFlow()

    fun pinnedAdded(page: Int?) {
        if (page != null) _added.value = page
    }

    fun addedShown() {
        _added.value = null
    }

    /** A widget accepted from an app's pin request, bound already to [appWidgetId]; the page it went to, from 1. */
    fun addPinnedWidget(provider: WidgetProvider, span: Span, appWidgetId: Int): Int? {
        val current = _layout.value?.takeIf { it.grids[Layout.COMPACT] != null } ?: return null
        val (counted, id) = LayoutOps.newId(current)
        val item = WidgetItem(id, appWidgetId, provider.component.flattenToString(), provider.profile)
        val (layout, cell) = LayoutOps.addToFirstFree(counted, item, w = span.x, h = span.y)
        set(layout)
        scope.launch { preferences.setWidgetBound() }
        return cell.page + 1
    }

    /**
     * A shortcut accepted from an app's pin request (SPEC §11.7) in the first free cell; the page it went to, from 1.
     * The request's acceptance pinned it already.
     */
    fun addShortcut(entry: ShortcutEntry): Int? {
        val current = _layout.value?.takeIf { it.grids[Layout.COMPACT] != null } ?: return null
        // A hidden app asking (opened from Settings › Hidden apps): its shortcut is kept with it, for Show
        if (LayoutOps.isHidden(current, entry.key.packageName, entry.key.profile)) {
            val (counted, id) = LayoutOps.newId(current)
            val item = ShortcutItem(id, entry.key, entry.shortLabel.ifEmpty { entry.longLabel })
            shortcutAdditions++
            _pinned.value += entry.key to entry
            set(counted.copy(hidden = counted.hidden.map { if (it.packageName == entry.key.packageName && it.profile == entry.key.profile) it.copy(taken = it.taken + TakenItem(item, -1, 0, 0)) else it }))
            return null
        }
        val (counted, id) = LayoutOps.newId(current)
        val (layout, cell) = LayoutOps.addToFirstFree(counted, ShortcutItem(id, entry.key, entry.shortLabel.ifEmpty { entry.longLabel }))
        shortcutAdditions++
        _pinned.value += entry.key to entry
        set(layout)
        return cell.page + 1
    }

    private suspend fun onPackage(event: PackageEvent) {
        when (event) {
            is PackageEvent.Removed -> _layout.value?.let { set(LayoutOps.removePackage(it, event.packageName, event.profile)) }
            // An update that renamed its launcher activity, a disabled app: icons whose activity is gone go
            is PackageEvent.Changed -> _layout.value?.let { current ->
                val pruned = withoutMissingActivities(current, event.packageName)
                if (pruned != current) set(pruned)
            }
            // Back from the archive, often a newer version: an icon whose launcher activity was renamed meanwhile points
            // at the app's (first) one instead of going
            is PackageEvent.Unarchived -> _layout.value?.let { current ->
                val entries = apps.apps.value.of(event.profile).filter { it.key.packageName == event.packageName }
                val main = entries.firstOrNull() ?: return@let
                var moved = current
                for (old in LayoutOps.appKeys(current).filter { it.packageName == event.packageName && it.profile == event.profile }) {
                    if (entries.none { it.key == old }) moved = LayoutOps.retarget(moved, old, main.key)
                }
                val pruned = withoutMissingActivities(moved, event.packageName)
                if (pruned != current) set(pruned)
            }
            is PackageEvent.Installed -> {
                // What a restore kept for it first, wherever it stood (LOGIKA §14.3), whatever new apps do
                _layout.value?.let { current ->
                    if (current.waiting.any { it.waitsFor(event.packageName, event.profile) }) {
                        val settled = Restore.settle(current, activitiesIn(apps.apps.value))
                        if (settled != current) set(settled)
                    }
                }
                // Still waited for by a restored folder (fewer than two of its apps here): it comes with the folder
                if (_layout.value?.waiting?.any { it.waitsFor(event.packageName, event.profile) } == true) return
                // New apps on the home screen (SPEC §4.1): personal and work, never Private Space; only icons not there yet
                if (event.profile == Profile.PRIVATE || !preferences.newAppsOnHome.first()) return
                // Read after the suspension: a change made meanwhile is kept
                val current = _layout.value ?: return
                // A hidden app installed again stays hidden (SPEC §13.1)
                if (LayoutOps.isHidden(current, event.packageName, event.profile)) return
                var layout = current
                for (entry in apps.apps.value.of(event.profile).filter { it.key.packageName == event.packageName }) {
                    if (LayoutOps.containsApp(layout, entry.key)) continue
                    val (counted, id) = LayoutOps.newId(layout)
                    layout = LayoutOps.addToFirstFree(counted, AppItem(id, entry.key)).first
                }
                if (layout != current) set(layout)
            }
        }
    }

    /** Launcher activities of a package in a profile, null when it has none here: what a restore waits for. */
    private fun activitiesIn(list: AppList): (String, Profile) -> List<AppKey>? = { packageName, profile ->
        val keys = list.of(profile).filter { it.key.packageName == packageName }.map { it.key }
        when {
            keys.isNotEmpty() -> keys
            // A paused or not yet known profile lists nothing: its items stay as they are (empty: present, none listed)
            profile in list.paused || profile in apps.guessed -> emptyList()
            else -> null
        }
    }

    private fun WaitingItem.waitsFor(packageName: String, profile: Profile): Boolean {
        fun Item.of(): Boolean = when (this) {
            is AppItem -> app.packageName == packageName && app.profile == profile
            is ShortcutItem -> shortcut.packageName == packageName && shortcut.profile == profile
            is FolderItem -> items.any { it.of() }
            is WidgetItem -> false
        }
        return item.of()
    }

    /** The read layout without the apps removed while the launcher wasn't running (LOGIKA §14.2). */
    private suspend fun dropMissing(layout: Layout): Layout {
        val packages = mutableSetOf<Pair<String, Profile>>()
        fun collect(item: Item) {
            when (item) {
                is AppItem -> packages += item.app.packageName to item.app.profile
                is ShortcutItem -> packages += item.shortcut.packageName to item.shortcut.profile
                is FolderItem -> item.items.forEach(::collect)
                // A placeholder waits for its app (SPEC §11.4)
                is WidgetItem -> if (!item.placeholder) packages += item.packageName to item.profile
            }
        }
        layout.dock.forEach(::collect)
        layout.grids.values.forEach { grid -> grid.pages.forEach { page -> page.items.forEach { collect(it.item) } } }
        layout.drawerFolders.values.forEach { folders -> folders.forEach(::collect) }
        var result = layout
        // Apps on storage that is out at the start (an SD card): no activity listed, but theirs stay until it is back
        storageOut.clear()
        for ((packageName, profile) in packages) {
            if (!apps.isInstalled(packageName, profile)) {
                result = LayoutOps.removePackage(result, packageName, profile)
            } else if (apps.onStorageOut(packageName, profile)) {
                storageOut += packageName to profile
            }
        }
        return withoutMissingActivities(result, null, storageOut)
    }

    /** An older layout's grid (columns and rows chosen apart) as the nearest of the grid choices. */
    private fun withGridChoice(layout: Layout): Layout {
        val grid = LayoutOps.grid(layout) ?: return layout
        val choice = GridChoice.of(grid.columns, grid.rows)
        return resized(layout, choice.columns, choice.rows)
    }

    /**
     * [layout] without app icons whose activity isn't in the list while its profile is there and running (a paused
     * work profile may list nothing, so it is left alone); only [packageName]'s when given.
     */
    /** Apps found on storage that was out at the start: their icons are never taken for gone (an SD card). */
    private val storageOut = HashSet<Pair<String, Profile>>()

    private fun withoutMissingActivities(layout: Layout, packageName: String?, keep: Set<Pair<String, Profile>> = emptySet()): Layout {
        val list = apps.apps.value
        return LayoutOps.removeWhere(layout) { item ->
            item is AppItem &&
                (packageName == null || item.app.packageName == packageName) &&
                (item.app.packageName to item.app.profile) !in keep &&
                item.app.profile in list.users && item.app.profile !in list.paused && item.app.profile !in apps.guessed &&
                list.find(item.app) == null
        }
    }

    /**
     * The starting layout (LOGIKA §14.4, [D3]): the default phone, SMS, browser and camera in the dock; the family's
     * Kalendarz, Galeria, Muzyka and Kontakty in the first row of page 1, filled up with other apps A–Ż.
     */
    private suspend fun starting(main: List<AppEntry>): Layout = startingFrom(apps.defaultApps(), main, GridChoice.MEDIUM.columns, GridChoice.MEDIUM.rows, 1L)

    private fun startingFrom(defaults: DefaultApps, main: List<AppEntry>, columns: Int, rows: Int, firstId: Long, rowY: Int = 0): Layout {
        fun first(packageName: String?): AppKey? = packageName?.let { name -> main.firstOrNull { it.key.packageName == name }?.key }
        val dock = listOf(defaults.phone, defaults.sms, defaults.browser, defaults.camera).mapNotNull(::first).distinct()
        val family = FAMILY.mapNotNull(::first).filter { it !in dock }
        val collator = Collator.getInstance(context.resources.configuration.locales[0])
        val others = main.filter { it.key !in dock && it.key !in family }.sortedWith { a, b -> collator.compare(a.label, b.label) }.map { it.key }
        // The first row: the family's four, filled up to four with others (LOGIKA §14.4)
        return LayoutOps.starting(columns, rows, dock, (family + others).take(FIRST_ROW), firstId, rowY)
    }

    private companion object {
        const val ESTIMATED_CHROME_DP = 230f
        const val FIRST_ROW = 4
        val FAMILY = listOf("sh.hnet.calendar", "sh.hnet.gallery", "sh.hnet.music", "sh.hnet.contacts")
    }
}
