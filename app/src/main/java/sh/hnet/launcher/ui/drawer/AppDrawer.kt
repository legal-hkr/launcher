package sh.hnet.launcher.ui.drawer

import sh.hnet.launcher.apps.Install
import sh.hnet.launcher.ui.components.InstallingIcon
import sh.hnet.launcher.ui.components.LocalIconStates
import androidx.compose.material3.HorizontalDivider
import sh.hnet.launcher.ui.home.LABEL_GAP
import sh.hnet.launcher.ui.home.iconLabelStyle
import sh.hnet.launcher.ui.components.LocalNotificationDots
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import sh.hnet.launcher.ui.home.Drag
import sh.hnet.launcher.ui.home.DragSource
import sh.hnet.launcher.ui.home.LocalDragController
import sh.hnet.launcher.ui.home.iconGestures
import sh.hnet.launcher.ui.home.rememberPressScale
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.Browser
import sh.hnet.launcher.apps.DrawerOrder
import sh.hnet.launcher.apps.ShortcutEntry
import sh.hnet.launcher.search.SearchEngine
import sh.hnet.launcher.search.SearchMatch
import androidx.compose.ui.platform.LocalDensity
import sh.hnet.launcher.ui.components.AppIcon
import sh.hnet.launcher.ui.components.FolderIcon
import sh.hnet.launcher.ui.home.DropTarget
import sh.hnet.launcher.ui.home.LocalDrawerTargets
import sh.hnet.launcher.ui.home.MergeHalo
import sh.hnet.launcher.ui.home.intoFolder
import sh.hnet.launcher.ui.home.foldingProgress
import sh.hnet.launcher.ui.home.FolderBackdrop
import sh.hnet.launcher.layout.AppItem
import sh.hnet.launcher.layout.FolderItem
import androidx.compose.foundation.clickable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.semantics.contentDescription
import sh.hnet.launcher.ui.components.rememberMenuState
import sh.hnet.launcher.ui.components.MAIN_ACTION_CLEARANCE
import sh.hnet.launcher.ui.components.MainActionButton
import sh.hnet.launcher.ui.components.mainActionPlace
import sh.hnet.launcher.apps.Profile
import sh.hnet.launcher.apps.PrivateState
import sh.hnet.launcher.ui.components.PrivateSpaceIcon
import androidx.compose.runtime.Immutable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.flow.first
import sh.hnet.launcher.ui.components.EmptyState

/**
 * The drawer's row: icon, 8 dp, label, centered in 112 dp – the Pixel launcher's rows (owner, 9 Dec 2026: the drawer
 * as roomy as the system's; SPEC §6.3 had 92 dp rows).
 */
private val CELL_HEIGHT = 112.dp

/** The search field's side margin, which the line under Recently opened follows. */
private val FIELD_MARGIN = 16.dp
private val SIDE_MARGIN = 12.dp

/** Shortcuts shown for a query: more would hide under the keyboard. */
private const val MAX_SHORTCUTS = 6

/** The pause after a keystroke before the results are looked for again (SPEC §9.5). */
private const val SEARCH_DEBOUNCE_MS = 50L

/**
 * The sheet's content (SPEC §6.2–6.4, §9.2–9.4): the handle and the search field, then
 * - as the drawer: "Recently opened" and every app of the profile A–Ż with the fast scroller, or, once something is
 *   typed, the apps and shortcuts it finds (hint "Search apps", Enter opens the first app);
 * - as the search sheet: nothing until something is typed, then the Internet rows, the apps and the shortcuts (hint
 *   "Search", Enter performs the first Internet row).
 * The sheet follows [drawer]; a drag on the handle, or down from the list's top, moves it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppDrawer(
    drawer: DrawerState,
    /** The home screen's columns (SPEC §6.3: the drawer's grid has as many). */
    columns: Int,
    query: TextFieldState,
    apps: Map<Profile, List<AppEntry>>,
    paused: Set<Profile>,
    recent: List<AppEntry>,
    keyboardAtOnce: Boolean,
    browser: Browser?,
    engine: SearchEngine,
    shortcutsChanged: Int,
    loadShortcuts: suspend (Set<Profile>) -> List<ShortcutEntry>,
    flingPx: Float,
    onOpen: (AppEntry, Rect, fromSearch: Boolean) -> Unit,
    onOpenShortcut: (ShortcutEntry, Rect) -> Unit,
    onWeb: (WebRow) -> Unit,
    onPause: (Profile, Boolean) -> Unit,
    /** The drawer's folders per profile (SPEC §6.7), and opening one from its cell. */
    drawerFolders: Map<Profile, List<FolderItem>>,
    onOpenFolder: (FolderItem, Rect, Profile) -> Unit,
    /** The home screen's icon size (SPEC §4.2: the drawer uses the same), so a dragged icon keeps its size. */
    iconSize: Dp,
    modifier: Modifier = Modifier,
    /** The defaults' card at the top of the personal list (SPEC §13.4), when there is one. */
    defaultsCard: (@Composable () -> Unit)? = null,
    /** The private space's tile (LOGIKA §18.3, §18.5): there is a space; [privateInList] whether its entry is shown after the personal list (search finds it either way). */
    privateSpace: PrivateSpaceTile? = null,
    privateInList: Boolean = true,
    /** The unlocked private space's apps, found by search under the personal ones (LOGIKA §18.5, [D5]); empty while locked. */
    privateApps: List<AppEntry> = emptyList(),
    /**
     * How far the field stands off its place now (it waits in the home screen's field's place for the sheet), how far the
     * sheet has come up under it and how far they have gone up together (0 to 1 each), and where its place is.
     */
    fieldShift: () -> Float = { 0f },
    fieldCovered: () -> Float = { 1f },
    fieldRise: () -> Float = { 1f },
    onFieldPlaced: (LayoutCoordinates) -> Unit = {},
) {
    val locale = LocalConfiguration.current.locales[0]
    val order = remember(locale) { DrawerOrder(locale) }
    val mode = drawer.mode
    // The drawer shows one profile at a time (Personal / Work, SPEC §6.3); each opening starts with Personal
    var chosen by remember(drawer.openings) { mutableStateOf(Profile.MAIN) }
    val hasWork = Profile.WORK in apps
    val workPaused = Profile.WORK in paused
    // Back to Personal when the work profile goes while Work is shown
    val profile = if (hasWork) chosen else Profile.MAIN
    // What is listed and searched: the chosen profile in the drawer; in the search sheet both; a paused work profile never
    val searched = when {
        mode == SheetMode.SEARCH -> setOfNotNull(Profile.MAIN, Profile.WORK.takeIf { hasWork && !workPaused })
        profile == Profile.WORK && workPaused -> emptySet()
        else -> setOf(profile)
    }
    val shown = remember(apps, searched) { searched.flatMap { apps[it].orEmpty() } }
    val sorted = remember(shown, order) { order.sorted(shown, label = { it.label }, tieBreak = { it.key.component }) }
    // The private space goes with the personal apps: in the search sheet and in the drawer's Personal list
    val withPrivate = Profile.MAIN in searched
    val privateSorted = remember(privateApps, order, withPrivate) {
        if (withPrivate) order.sorted(privateApps, label = { it.label }, tieBreak = { it.key.component }) else emptyList()
    }
    val privateNames = listOf(stringResource(R.string.label_private_space), stringResource(R.string.label_private_tile))
    // The list (SPEC §6.3, §6.7): the chosen profile's apps not in its drawer folders, and those folders (with at least
    // two apps still installed), all in the drawer's order – a folder by its name, an unnamed one by its first app
    val folders = drawerFolders[profile].orEmpty()
    // Apps being installed that have no icon yet (SPEC §4.6): listed by the installer's name and picture
    val installs = LocalIconStates.current.installs
    val listEntries = remember(sorted, folders, apps, order, installs, profile) {
        val byKey = apps.values.flatten().associateBy { it.key }
        val folderEntries = folders.mapNotNull { folder ->
            val previews = folder.items.mapNotNull { (it as? AppItem)?.let { item -> byKey[item.app] } }
            if (previews.size < 2) null else DrawerEntry.Folder(folder, previews)
        }
        val inFolders = folderEntries.flatMap { it.previews.map { entry -> entry.key } }.toSet()
        val loose = sorted.filter { it.key.profile == profile && it.key !in inFolders }.map { DrawerEntry.App(it) }
        // First installs only (not updates, not packages without an icon); hidden apps are taken out by the home screen
        val installing = installs.values
            .filter { it.isNew && it.profile == profile && it.label.isNotBlank() }
            .map { DrawerEntry.Installing(it) }
        order.sorted(loose + folderEntries + installing, label = { it.label }, tieBreak = { it.key.toString() })
    }
    val byKey = remember(apps, privateSorted) { (apps.values.flatten() + privateSorted).associateBy { it.key } }
    val gridState = rememberLazyGridState()
    val workGridState = rememberLazyGridState()
    var highlightedLetter by remember { mutableStateOf<String?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }

    val text = query.text.toString()
    val searching = text.isNotBlank()
    val web = remember(text, browser, engine, mode) { if (mode == SheetMode.SEARCH) internetRows(text, browser, engine) else emptyList() }
    var found by remember { mutableStateOf<SearchFound?>(null) }
    val loadShortcutsNow by rememberUpdatedState(loadShortcuts)
    LaunchedEffect(text, sorted, privateSorted, shortcutsChanged) {
        if (text.isBlank()) {
            found = null
            return@LaunchedEffect
        }
        delay(SEARCH_DEBOUNCE_MS)
        val shortcuts = loadShortcutsNow(searched)
        found = withContext(Dispatchers.Default) {
            val shortcutsSorted = order.sorted(shortcuts, label = { it.shortLabel }, tieBreak = { it.key.toString() })
            SearchFound(
                query = text,
                profiles = searched,
                // The private space's apps under the personal ones, each list in its own ranking
                apps = SearchMatch.rank(sorted, text) { listOf(it.searchLabel) } + SearchMatch.rank(privateSorted, text) { listOf(it.searchLabel) },
                shortcuts = SearchMatch.rank(shortcutsSorted, text) { it.searchLabels }.take(MAX_SHORTCUTS),
                privateSpace = withPrivate && SearchMatch.findsByName(privateNames, text),
            )
        }
    }

    // The search sheet opens with the keyboard (SPEC §9.2)
    LaunchedEffect(drawer.focusRequests) {
        if (drawer.focusRequests > 0 && drawer.mode == SheetMode.SEARCH) {
            focus.requestFocus()
            keyboard?.show()
        }
    }
    // The drawer opened by a swipe shows the keyboard too when so set (SPEC §9.3), once it is fully open
    LaunchedEffect(drawer.openings) {
        if (keyboardAtOnce && drawer.mode == SheetMode.DRAWER) {
            snapshotFlow { drawer.progress >= 1f }.first { it }
            focus.requestFocus()
            keyboard?.show()
        }
    }

    // Enter: the first Internet row in the search sheet, otherwise the first app
    val enter: () -> Unit = {
        val first = web.firstOrNull()
        if (first != null) {
            onWeb(first)
        } else {
            // Results of an earlier query (the debounce, the first load of the shortcuts) never decide: the apps are ranked now
            val apps = found?.takeIf { it.query == text && it.profiles == searched }?.apps?.filter { it.key in byKey } ?: SearchMatch.rank(sorted, text) { listOf(it.searchLabel) }
            apps.firstOrNull()?.let { onOpen(it, Rect.Zero, true) }
        }
    }

    val dragState = rememberDraggableState { drawer.dragBy(it) }
    // Down from the list's top moves the sheet; a fling closes it only when the sheet already moved
    val sheetScroll = remember(drawer) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y < 0 && drawer.progress < 1f) {
                    drawer.dragBy(available.y)
                    return available
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0) {
                    drawer.dragBy(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (drawer.progress < 1f) {
                    drawer.settle(available.y, flingPx)
                    return available
                }
                return Velocity.Zero
            }
        }
    }
    // Over the results the keyboard is in the way once the list is moved; otherwise the sheet's own behavior
    val resultsScroll = remember(sheetScroll, keyboard) {
        object : NestedScrollConnection {
            // Once per gesture, not on every step of it
            private var hidden = false

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!hidden && source == NestedScrollSource.UserInput && available.y != 0f) {
                    hidden = true
                    keyboard?.hide()
                }
                return sheetScroll.onPreScroll(available, source)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                sheetScroll.onPostScroll(consumed, available, source)

            override suspend fun onPreFling(available: Velocity): Velocity {
                hidden = false
                return sheetScroll.onPreFling(available)
            }
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val cellWidth = (maxWidth - SIDE_MARGIN * 2) / columns
        // A cell fits the icon, its gap and one line at any icon size and font scale
        val lineHeight = with(LocalDensity.current) { iconLabelStyle().lineHeight.toDp() }
        val cellHeight = maxOf(CELL_HEIGHT, iconSize + LABEL_GAP + lineHeight + 16.dp)
        val bottom = WindowInsets.ime.union(WindowInsets.navigationBars).asPaddingValues().calculateBottomPadding()
        val listPadding = PaddingValues(start = SIDE_MARGIN, end = SIDE_MARGIN, bottom = bottom + 16.dp)
        val imeVisible = WindowInsets.isImeVisible

        CompositionLocalProvider(LocalCellHeight provides cellHeight) {
            Column(Modifier.fillMaxSize()) {
                // The handle: dragging it moves the sheet
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .draggable(dragState, Orientation.Vertical, onDragStopped = { drawer.settle(it, flingPx) }),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(Modifier.padding(top = 10.dp).size(32.dp, 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant))
                }
                SearchField(
                    query = query,
                    hint = stringResource(if (mode == SheetMode.SEARCH) R.string.hint_search else R.string.hint_search_apps),
                    onSearch = enter,
                    risingHint = stringResource(R.string.hint_search),
                    covered = fieldCovered,
                    rise = fieldRise,
                    modifier = Modifier
                        .padding(horizontal = FIELD_MARGIN)
                        // Its place in the sheet (before its own shift), then the shift: it is the home screen's field until
                        // the sheet has come up to it, then rises with the sheet and becomes this one (SPEC §6.1, the
                        // owner, 9 and 24 Dec 2026)
                        .onGloballyPositioned(onFieldPlaced)
                        .graphicsLayer { translationY = fieldShift() }
                        .focusRequester(focus),
                )
                if (hasWork && mode == SheetMode.DRAWER) {
                    ProfileSwitch(profile, onChoose = { chosen = it }, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.weight(1f)) {
                    // Only what is listed now (an app hidden from a result's menu goes at once, before the next search)
                    val results = found?.let { result ->
                        SearchFound(
                            result.query,
                            result.profiles,
                            result.apps.filter { it.key in byKey },
                            result.shortcuts.filter { shortcut -> byKey.values.any { it.key.packageName == shortcut.key.packageName && it.key.profile == shortcut.key.profile } },
                            privateSpace = result.privateSpace && privateSpace != null,
                        )
                    }
                    val workList = mode == SheetMode.DRAWER && profile == Profile.WORK
                    when {
                        // A paused work profile: the family's empty state and Resume (SPEC §6.5)
                        workList && workPaused && !searching -> {
                            EmptyState(R.drawable.ic_work_off, stringResource(R.string.msg_work_paused), Modifier.padding(bottom = bottom + MAIN_ACTION_CLEARANCE))
                            if (!imeVisible) MainActionButton(
                                R.drawable.ic_play_circle,
                                stringResource(R.string.button_resume_work),
                                onClick = { onPause(Profile.WORK, false) },
                                modifier = Modifier.align(Alignment.BottomCenter).mainActionPlace(),
                            )
                        }
                        // Only for this very query: an older query's emptiness doesn't flash while the new results come
                        searching && results != null && results.query == text && results.profiles == searched && web.isEmpty() && results.isEmpty -> EmptyState(
                            R.drawable.ic_launcher_monochrome,
                            stringResource(R.string.msg_no_results, text.trim()),
                            Modifier.padding(bottom = bottom),
                            iconSize = 108.dp,
                        )
                        searching -> SearchResultsGrid(
                            web = web,
                            browser = browser,
                            engine = engine,
                            // Results of the other profile never show for this one (the switch while text is typed)
                            found = results?.takeIf { it.profiles == searched } ?: SearchFound(text, searched, emptyList(), emptyList()),
                            privateTile = privateSpace,
                            apps = { byKey[it] },
                            columns = columns,
                            iconSize = iconSize,
                            // The app Enter opens: in the drawer, and in the search sheet when there is no Internet row
                            highlightFirstApp = mode == SheetMode.DRAWER || web.isEmpty(),
                            contentPadding = listPadding,
                            scroll = resultsScroll,
                            onWeb = onWeb,
                            onOpen = { entry, bounds -> onOpen(entry, bounds, true) },
                            onOpenShortcut = onOpenShortcut,
                        )
                        // The search sheet stays empty until something is typed (SPEC §9.2)
                        mode == SheetMode.SEARCH -> Unit
                        else -> {
                            AllApps(
                                card = defaultsCard.takeIf { profile == Profile.MAIN },
                                privateSpace = privateSpace.takeIf { profile == Profile.MAIN && privateInList },
                                entries = listEntries,
                                order = order,
                                onOpenFolder = { folder, bounds -> onOpenFolder(folder, bounds, profile) },
                                recent = recent.filter { it.key.profile == profile },
                                columns = columns,
                                cellWidth = cellWidth,
                                iconSize = iconSize,
                                highlightedLetter = highlightedLetter,
                                onLetter = { highlightedLetter = it },
                                // The work list keeps room under its last row for Pause
                                state = if (workList) workGridState else gridState,
                                contentPadding = if (workList) PaddingValues(start = SIDE_MARGIN, end = SIDE_MARGIN, bottom = bottom + MAIN_ACTION_CLEARANCE) else listPadding,
                                scroll = sheetScroll,
                                onOpen = { entry, bounds -> onOpen(entry, bounds, false) },
                            )
                            // Not over the keyboard: the pill comes back when it goes
                            if (workList && !imeVisible) {
                                MainActionButton(
                                    R.drawable.ic_pause_circle,
                                    stringResource(R.string.button_pause_work),
                                    onClick = { onPause(Profile.WORK, true) },
                                    modifier = Modifier.align(Alignment.BottomCenter).mainActionPlace(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Personal / Work (SPEC §6.3): the family's connected toggle buttons, one level above the sheet. Only with a work profile. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProfileSwitch(profile: Profile, onChoose: (Profile) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        listOf(Profile.MAIN to R.string.label_personal, Profile.WORK to R.string.label_work).forEachIndexed { index, (value, label) ->
            ToggleButton(
                checked = profile == value,
                onCheckedChange = { if (it) onChoose(value) },
                shapes = if (index == 0) ButtonGroupDefaults.connectedLeadingButtonShapes() else ButtonGroupDefaults.connectedTrailingButtonShapes(),
                colors = ToggleButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
            ) {
                Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The sheet's field (SPEC §9.3): M3's search input one level above the sheet (`surfaceContainerHighest`), full radius; Clear once something is typed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchField(
    query: TextFieldState,
    hint: String,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Rising from the home screen's field: it starts as that field – its color and [risingHint] – and becomes this one on
     * the way (the owner, 9 Dec 2026: one field, its text changing). The color changes while the sheet comes up under it
     * ([covered] 0 to 1; the home screen's field has the sheet's own color and would melt into it), the text while both
     * rise ([rise] 0 to 1).
     */
    risingHint: String? = null,
    covered: () -> Float = { 1f },
    rise: () -> Float = { 1f },
    /** Another color than the sheet's field (the home screen's field, which is this one drawn there). */
    color: Color? = null,
) {
    // The field alone, without M3's expanding search bar: the sheet itself is the expanded view
    val barState = rememberSearchBarState()
    val from = MaterialTheme.colorScheme.surfaceContainerHigh
    val to = MaterialTheme.colorScheme.surfaceContainerHighest
    Surface(
        shape = SearchBarDefaults.inputFieldShape,
        color = Color.Transparent,
        modifier = modifier
            .fillMaxWidth()
            .clip(SearchBarDefaults.inputFieldShape)
            .drawBehind { drawRect(color ?: if (risingHint == null) to else lerp(from, to, covered())) },
    ) {
        SearchBarDefaults.InputField(
            textFieldState = query,
            searchBarState = barState,
            onSearch = { onSearch() },
            placeholder = {
                Box {
                    if (risingHint != null) {
                        Text(risingHint, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer { alpha = 1f - rise() })
                    }
                    Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer { alpha = if (risingHint == null) 1f else rise() })
                }
            },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
            trailingIcon = if (query.text.isNotEmpty()) {
                {
                    IconButton(onClick = { query.clearText() }) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.content_description_clear))
                    }
                }
            } else {
                null
            },
        )
    }
}

/** Every app A–Ż with "Recently opened" above and the fast scroller (SPEC §6.3–6.4). */
@Composable
private fun AllApps(
    card: (@Composable () -> Unit)?,
    privateSpace: PrivateSpaceTile?,
    entries: List<DrawerEntry>,
    order: DrawerOrder,
    onOpenFolder: (FolderItem, Rect) -> Unit,
    recent: List<AppEntry>,
    columns: Int,
    cellWidth: Dp,
    iconSize: Dp,
    highlightedLetter: String?,
    onLetter: (String?) -> Unit,
    state: LazyGridState,
    contentPadding: PaddingValues,
    scroll: NestedScrollConnection,
    onOpen: (AppEntry, Rect) -> Unit,
) {
    val sections = remember(entries, order) { entries.map { order.section(it.label) } }
    // A card arriving above the first row while the list is at its top: the list shows it, not scrolled past it
    val hasCard = card != null
    LaunchedEffect(hasCard) {
        if (hasCard && state.firstVisibleItemIndex == 1 && state.firstVisibleItemScrollOffset == 0) state.requestScrollToItem(0)
    }
    // The card; Recently opened's header and row, then All apps' header (the owner, 9 Dec 2026: the two apart)
    val firstApp = (if (card != null) 1 else 0) + (if (recent.isEmpty()) 0 else 2)
    val letters = remember(sections, firstApp) {
        sections.mapIndexedNotNull { i, letter -> if (i == 0 || sections[i - 1] != letter) LetterStart(letter, firstApp + i) else null }
    }
    val highlightedKey = highlightedLetter?.let { letter -> entries.getOrNull(sections.indexOf(letter))?.key }
    val targets = LocalDrawerTargets.current
    val density = LocalDensity.current
    val bottomPx = with(density) { contentPadding.calculateBottomPadding().toPx() }
    val scrollerPx = with(density) { SCROLLER_WIDTH.toPx() }
    DisposableEffect(Unit) { onDispose { targets.area = Rect.Zero } }
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = state,
            contentPadding = contentPadding,
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scroll)
                .onGloballyPositioned { coordinates ->
                    // Drops on cells only where the list is in view: not under its bottom padding (Pause, the keyboard's
                    // edge) nor under the letter scroller
                    val bounds = coordinates.boundsInWindow()
                    targets.area = Rect(bounds.left, bounds.top, bounds.right - scrollerPx, bounds.bottom - bottomPx)
                },
        ) {
            if (card != null) {
                item(key = "defaults_card", span = { GridItemSpan(maxLineSpan) }) {
                    // It fades out when answered, the rows below glide up into its place
                    Box(Modifier.animateItem().padding(start = 28.dp - SIDE_MARGIN, end = 28.dp - SIDE_MARGIN, top = 8.dp, bottom = 8.dp)) { card() }
                }
            }
            if (recent.isNotEmpty()) {
                // Recently opened set apart by a line as wide as the search field, instead of the headers "Recently
                // opened" and "All apps" (owner, 9 Dec 2026: a plate sat too close to the field)
                item(key = "recent_row", span = { GridItemSpan(maxLineSpan) }) {
                    val title = stringResource(R.string.label_recent)
                    Row(Modifier.animateItem().semantics { contentDescription = title }) {
                        recent.forEach { entry ->
                            // Keyed: after the row reorders, a cell never shows the previous app's icon
                            key(entry.key) {
                                AppCell(entry, iconSize, highlighted = false, onOpen = onOpen, modifier = Modifier.width(cellWidth))
                            }
                        }
                    }
                }
                item(key = "recent_line", span = { GridItemSpan(maxLineSpan) }) {
                    // In the labels' color (owner, 9 Dec 2026), not the divider's own outlineVariant
                    HorizontalDivider(Modifier.animateItem().padding(horizontal = FIELD_MARGIN - SIDE_MARGIN, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurface)
                }
            }
            items(entries, key = { it.gridKey }) { entry ->
                when (entry) {
                    // A loose app takes drops (it becomes a drawer folder with the dropped app)
                    is DrawerEntry.App -> AppCell(entry.entry, iconSize, highlighted = entry.key == highlightedKey, onOpen = onOpen, mergeKey = entry.entry.key, modifier = Modifier.animateItem())
                    is DrawerEntry.Folder -> DrawerFolderCell(entry, iconSize, highlighted = entry.key == highlightedKey, onOpen = onOpenFolder, modifier = Modifier.animateItem())
                    is DrawerEntry.Installing -> InstallingCell(entry.install, iconSize, Modifier.animateItem())
                }
            }
            // After the last app, with no letter of its own (LOGIKA §18.3)
            if (privateSpace != null) {
                item(key = "private_space") { PrivateSpaceCell(privateSpace, iconSize, Modifier.animateItem()) }
            }
        }
        LetterScroller(
            state = state,
            letters = letters,
            itemCount = firstApp + entries.size,
            onLetter = onLetter,
            modifier = Modifier.align(Alignment.TopEnd).padding(bottom = contentPadding.calculateBottomPadding()),
        )
    }
}

/**
 * One app in the drawer or the results: icon, 8 dp, its label in one line (SPEC §6.3). [highlighted] grows the icon
 * to 115 % (fast scroller); [selected] marks the result Enter opens (`surfaceContainerHighest`, 20 dp corners).
 */
@Composable
internal fun AppCell(
    entry: AppEntry,
    iconSize: Dp,
    highlighted: Boolean,
    onOpen: (AppEntry, Rect) -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    /** In the list (not in results): the key drops on it are known by (LOGIKA §13.4). */
    mergeKey: Any? = null,
) {
    var iconBounds by remember { mutableStateOf(Rect.Zero) }
    val targets = LocalDrawerTargets.current
    if (mergeKey != null) DisposableEffect(mergeKey) { onDispose { targets.centers.remove(mergeKey) } }
    val drag = LocalDragController.current.state
    val merging = mergeKey != null && drag.active && (drag.target as? DropTarget.DrawerMerge)?.let { it.target == mergeKey && it.ready } == true
    val scale by animateFloatAsState(if (highlighted) 1.15f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "letter")
    val shape = RoundedCornerShape(20.dp)
    val actions = LocalAppActions.current
    val dragging = LocalDragController.current
    val held = rememberPressScale()
    val inPrivateSpace = entry.key.profile == Profile.PRIVATE
    var menu by rememberMenuState()
    var shortcuts by remember { mutableStateOf(emptyList<ShortcutEntry>()) }
    // The shortcuts are asked for when the menu opens; it shows at once, they join it when they come. Kept while it
    // closes, so its exit animation doesn't shrink it
    if (menu) {
        LaunchedEffect(entry.key, entry.stamp) { shortcuts = actions.menuShortcuts(entry) }
    }
    Column(
        modifier
            .height(LocalCellHeight.current)
            .clip(shape)
            // The held cell, and the result Enter opens (SPEC §9.3, §10.2)
            .then(if (selected || menu) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, shape) else Modifier)
            // A long press and a move drags the app to the home screen (SPEC §6.6)
            .iconGestures(
                key = entry.key,
                onTap = { onOpen(entry, iconBounds) },
                onLongPress = { menu = true },
                onDragStart = { press, finger ->
                    // A private space app (a search result) isn't lifted: nothing of it goes to the home screen
                    if (!inPrivateSpace) {
                        menu = false
                        // The bounds hold the growth while held: the dragged icon starts at that size
                        val grown = held.value.coerceAtLeast(0.01f)
                        held.snap()
                        dragging.start(Drag(null, entry, DragSource.DRAWER, (press - iconBounds.topLeft) / grown, startScale = grown, listed = mergeKey != null), finger)
                    }
                },
                onDrag = { if (!inPrivateSpace) dragging.move(it) },
                onDragEnd = { if (!inPrivateSpace) dragging.drop() },
                onDragCancel = { if (!inPrivateSpace) dragging.cancel() },
                onPress = { held.pressed = it },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val iconPx = with(LocalDensity.current) { iconSize.toPx() }
        val folding = foldingProgress(merging)
        Box(contentAlignment = Alignment.Center) {
            FolderBackdrop(folding, iconSize)
            AppIcon(
                entry,
                iconSize,
                Modifier
                    // The fast scroller's letter and the growth while held; into a folder's place when another joins it
                    .graphicsLayer { intoFolder(folding, iconPx, scale * held.value) }
                    .onGloballyPositioned {
                        iconBounds = it.boundsInWindow()
                        if (mergeKey != null) targets.centers[mergeKey] = iconBounds.center
                    },
                dot = LocalNotificationDots.current.has(entry),
                marks = true,
            )
        }
        Spacer(Modifier.height(LABEL_GAP))
        Text(
            entry.label,
            style = iconLabelStyle(),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).graphicsLayer { alpha = 1f - folding },
        )
        AppMenu(expanded = menu, entry = entry, shortcuts = shortcuts, bounds = iconBounds, onDismiss = { menu = false }, inSheet = true)
    }
}

/** The drawer's cell height for the icon size in use (at least [CELL_HEIGHT]). */
private val LocalCellHeight = compositionLocalOf { CELL_HEIGHT }

/** An entry of the drawer's list: a loose app or a drawer folder. */
sealed interface DrawerEntry {
    val label: String
    val key: Any
    val gridKey: String

    class App(val entry: AppEntry) : DrawerEntry {
        override val label get() = entry.label
        override val key: Any get() = entry.key
        override val gridKey get() = "app:" + entry.key.component + ":" + entry.key.profile
    }

    /** An app being installed that has no icon yet: the installer's name and picture, its progress. */
    class Installing(val install: Install) : DrawerEntry {
        override val label get() = install.label
        override val key: Any get() = install.packageName to install.user
        override val gridKey get() = "install:" + install.packageName + ":" + install.user.hashCode()
    }

    /** A folder with the apps it shows (installed ones); unnamed, it sorts by its first app. */
    class Folder(val folder: FolderItem, val previews: List<AppEntry>) : DrawerEntry {
        override val label get() = folder.name.ifEmpty { previews.firstOrNull()?.label.orEmpty() }
        override val key: Any get() = folder.id
        override val gridKey get() = "folder:" + folder.id
    }
}

/** An app being installed (SPEC §4.6): its picture gray with the ring, its name; a tap does nothing yet. */
@Composable
private fun InstallingCell(install: Install, iconSize: Dp, modifier: Modifier = Modifier) {
    Column(
        modifier.height(LocalCellHeight.current),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        InstallingIcon(install, iconSize)
        Spacer(Modifier.height(LABEL_GAP))
        Text(
            install.label,
            style = iconLabelStyle(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        )
    }
}

/**
 * A drawer folder (SPEC §6.7): as a folder on the home screen – its icon with previews and its name in the theme's
 * colors (nothing when unnamed). A tap opens it; it takes drops (the app joins it); it has no menu and isn't dragged.
 */
@Composable
private fun DrawerFolderCell(entry: DrawerEntry.Folder, iconSize: Dp, highlighted: Boolean, onOpen: (FolderItem, Rect) -> Unit, modifier: Modifier = Modifier) {
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val targets = LocalDrawerTargets.current
    val id = entry.folder.id
    DisposableEffect(id) { onDispose { targets.centers.remove(id) } }
    val drag = LocalDragController.current.state
    val merging = drag.active && (drag.target as? DropTarget.DrawerMerge)?.let { it.target == id && it.ready } == true
    val scale by animateFloatAsState(if (highlighted) 1.15f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "letter")
    val description = stringResource(R.string.content_description_folder, entry.folder.name, entry.previews.size)
    Column(
        modifier
            .height(LocalCellHeight.current)
            .clip(RoundedCornerShape(20.dp))
            .clickable { onOpen(entry.folder, bounds) }
            .semantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
            MergeHalo(merging, iconSize)
            FolderIcon(
                entry.previews,
                iconSize,
                Modifier
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .onGloballyPositioned {
                        bounds = it.boundsInWindow()
                        targets.centers[id] = bounds.center
                    },
                incoming = foldingProgress(merging),
                dot = LocalNotificationDots.current.any(entry.previews),
            )
        }
        Spacer(Modifier.height(LABEL_GAP))
        Text(
            entry.folder.name,
            style = iconLabelStyle(),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        )
    }
}

/** What the drawer's private space tile shows ([state], a notification [dot]) and does on a tap at its icon's bounds. */
@Immutable
class PrivateSpaceTile(val state: PrivateState, val dot: Boolean, val onTap: (Rect) -> Unit)

/**
 * The private space's tile (SPEC §14.2, LOGIKA §18.3): looks like a folder with a lock and no previews, labelled
 * "Private" (not the SPEC's "Private space" in two lines). A tap unlocks the space or opens it; it has no menu and
 * isn't dragged.
 */
@Composable
internal fun PrivateSpaceCell(tile: PrivateSpaceTile, iconSize: Dp, modifier: Modifier = Modifier) {
    var bounds by remember { mutableStateOf(Rect.Zero) }
    // A short label in one line, as every other cell's (owner, 17 Dec 2026: "Private space" in two lines pushed the
    // tile up); the screen reader hears the space's full name
    val description = stringResource(R.string.label_private_space)
    Column(
        modifier
            .height(LocalCellHeight.current)
            .clip(RoundedCornerShape(20.dp))
            .clickable(role = Role.Button) { tile.onTap(bounds) }
            .semantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        PrivateSpaceIcon(tile.state, iconSize, Modifier.onGloballyPositioned { bounds = it.boundsInWindow() }, dot = tile.dot)
        Spacer(Modifier.height(LABEL_GAP))
        Text(
            stringResource(R.string.label_private_tile),
            style = iconLabelStyle(),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        )
    }
}

/** The letter scroller's strip at the list's right edge (no drops on cells under it). */
private val SCROLLER_WIDTH = 24.dp
