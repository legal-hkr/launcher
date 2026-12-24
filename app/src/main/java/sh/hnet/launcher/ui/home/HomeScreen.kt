package sh.hnet.launcher.ui.home

import sh.hnet.launcher.ui.components.LocalIconStates
import sh.hnet.launcher.ui.components.LocalDrawerThemedIcons
import sh.hnet.launcher.ui.components.LocalThemedIcons
import sh.hnet.launcher.ui.components.LocalNotificationDots
import sh.hnet.launcher.GridChoice
import kotlinx.coroutines.yield
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import android.content.ActivityNotFoundException
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import sh.hnet.launcher.layout.AppItem
import sh.hnet.launcher.apps.AppKey
import sh.hnet.launcher.layout.FolderItem
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import sh.hnet.launcher.layout.Grid
import sh.hnet.launcher.layout.GridSolver
import sh.hnet.launcher.layout.Landing
import sh.hnet.launcher.layout.LayoutOps
import sh.hnet.launcher.layout.Page
import android.app.WallpaperManager
import android.content.Intent
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sh.hnet.launcher.layout.Layout
import sh.hnet.launcher.ui.components.LocalOpenMenus
import sh.hnet.launcher.ui.components.OpenMenus
import androidx.compose.ui.layout.onSizeChanged
import sh.hnet.launcher.ui.components.LocalSnackbarLift
import androidx.compose.runtime.CompositionLocalProvider
import sh.hnet.launcher.ui.drawer.AppActions
import sh.hnet.launcher.ui.drawer.LocalAppActions
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import sh.hnet.launcher.apps.ShortcutEntry
import sh.hnet.launcher.search.SearchEngine
import sh.hnet.launcher.search.WebQuery
import sh.hnet.launcher.ui.drawer.SheetMode
import sh.hnet.launcher.ui.drawer.WebRow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toAndroidRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import sh.hnet.launcher.LauncherApplication
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.ripple
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import sh.hnet.launcher.ui.components.folderSlot
import sh.hnet.launcher.ui.components.FOLDER_PREVIEW
import sh.hnet.launcher.ui.drawer.DefaultsCardView
import sh.hnet.launcher.ui.drawer.DefaultsCard
import sh.hnet.launcher.apps.Duplicates
import sh.hnet.launcher.ui.hidden.rememberHideApp
import sh.hnet.launcher.layout.ShortcutItem
import sh.hnet.launcher.widgets.Span
import android.appwidget.AppWidgetProviderInfo
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import sh.hnet.launcher.layout.WidgetItem
import sh.hnet.launcher.widgets.Widgets
import sh.hnet.launcher.widgets.WidgetSetupActivity
import sh.hnet.launcher.widgets.WidgetOutcome
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.Profile
import android.content.IntentSender
import sh.hnet.launcher.apps.startInFront
import androidx.compose.ui.platform.LocalConfiguration
import sh.hnet.launcher.apps.DrawerOrder
import sh.hnet.launcher.apps.PrivateState
import sh.hnet.launcher.ui.drawer.PrivateSpaceTile
import sh.hnet.launcher.ui.components.ErrorDetails
import sh.hnet.launcher.ui.components.ErrorDetailsDialog
import sh.hnet.launcher.ui.components.reportFailure
import sh.hnet.launcher.ui.drawer.AppDrawer
import sh.hnet.launcher.ui.drawer.DrawerState

/** How far the screen behind the drawer blurs when it is open (SPEC §6.2). */
private val BLUR_RADIUS = 24.dp

/** A release faster than this opens or closes the drawer whatever its position. */
private val FLING_VELOCITY = 400.dp

/** How long a launch from search may take to hide the launcher before the sheet closes anyway. */
private const val LAUNCH_SETTLE_MS = 1000L

/** The smallest icon, at the largest font scale on the shortest window. */
private val MIN_ICON = 32.dp

/** The home screen's icon size, the label lines that fit and the dock's row height (SPEC §4.2); also the live preview's. */
internal class HomeSizing(val icon: Dp, val lines: Int, val bottomRow: Dp)

/**
 * The icon size (SPEC §4.2) on a screen of [width] × [height] with [insets] (the status and navigation bars): from the
 * grid choice ([choiceIcon]), but no wider than the cell less 12 dp, and small enough that icon, gap and labels fit a
 * row at the font scale in use; the dock and the drawer use the same. Labels give way before icons get too small (many
 * rows, two lines, a large font): two lines become one, then none.
 */
internal fun homeSizing(width: Dp, height: Dp, insets: Dp, labelHeight: Dp, columns: Int, rows: Int, choiceIcon: Dp, labelLines: Int, searchField: Boolean, dockCount: Int): HomeSizing {
    // Without the search field its 56 dp and the 24 dp over it go to the grid
    val fixed = insets + 8.dp + 16.dp + 6.dp + 24.dp + (if (searchField) 24.dp + 56.dp else 0.dp) + 12.dp
    // As wide as a cell less 12 dp, and as a dock slot less 8 dp (SPEC §5.3): a full dock of 6 on a narrow phone
    // makes all icons a little smaller rather than touching (the same size everywhere, SPEC §5.1)
    val byWidth = minOf((width - PAGE_PADDING * 2) / columns - 12.dp, if (dockCount > 0) (width - PAGE_PADDING * 2) / dockCount - 8.dp else width)
    fun sizeFor(lines: Int): Dp {
        val labels = ((if (lines > 0) LABEL_GAP else 0.dp) + labelHeight * lines) * rows
        // The dock's row is one more icon high; without the field it is at least edit mode's 56 dp buttons, so
        // the pages don't jump when the mode starts
        val shared = minOf(choiceIcon, byWidth, (height - fixed - labels) / (rows + 1))
        return if (searchField || shared >= EDIT_ROW) shared else minOf(choiceIcon, byWidth, (height - fixed - EDIT_ROW - labels) / rows)
    }
    val lines = (labelLines downTo 0).firstOrNull { sizeFor(it) >= MIN_ICON } ?: 0
    val icon = sizeFor(lines).coerceAtLeast(MIN_ICON)
    return HomeSizing(icon, lines, if (searchField) icon else maxOf(icon, EDIT_ROW))
}

/** Edit mode's buttons (SPEC §7.1), in place of the dock (and the field). */
private val EDIT_ROW = 56.dp

/** A pull down on the home screen this long opens search (SPEC §4.8). */
private val PULL_FOR_SEARCH = 64.dp

/**
 * The home screen (stage 1): the wallpaper, the search field at the bottom (SPEC §9.1) and the sheet over them: the
 * drawer (SPEC §6) after a swipe up, the search sheet (SPEC §9.2) after a tap on the field or a swipe down. The pages, the dock and the empty-space menu come with stage 2; until then the placeholder keeps
 * the way to the settings. Text on the wallpaper is white with a shadow – the owner's exception to theme roles.
 *
 * [blurSupported] is the device's cross-window blur (off on weak GPUs, in battery saver and on low-RAM devices): with
 * it the sheet is translucent over the blurred screen, without it opaque over a fading one. [onWindowBlur] sets the
 * blur of the wallpaper behind the window; [onSheetOver] tells whether the sheet covers the status bar (its icons
 * then follow the theme). [homePresses] says, for each Home press, whether the screen was in front.
 */
@Composable
fun HomeScreen(
    blurSupported: Boolean,
    darkText: Boolean,
    homePresses: Flow<Boolean>,
    onWindowBlur: (Int) -> Unit,
    onSheetOver: (lightBars: Boolean) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as LauncherApplication
    val scope = rememberCoroutineScope()
    val appList by app.apps.apps.collectAsStateWithLifecycle()
    val layout by app.home.layout.collectAsStateWithLifecycle()
    val grid = layout?.grids?.get(Layout.COMPACT)
    // Edit mode (SPEC §7.1); and a page past the last one, made while a drag rests at the right edge (LOGIKA §11.6)
    var editing by remember { mutableStateOf(false) }
    var editBack by remember { mutableFloatStateOf(0f) }
    var extraPage by remember { mutableStateOf(false) }
    // After a drop on the page past the last one: the layout with it as a real page, which the screen must show first
    var extraUntil by remember { mutableStateOf<Layout?>(null) }
    val pager = rememberPagerState { (grid?.pages?.size ?: 1) + if (editing || extraPage) 1 else 0 }
    val menus = remember { OpenMenus() }
    val geometry = remember { HomeGeometry() }
    val drag = remember { DragState() }
    // The open folder (SPEC §8.3): which, how far its panel has grown (0 to 1) and the Back gesture's progress
    var openFolder by remember { mutableStateOf<OpenFolder?>(null) }
    val folderProgress = remember { Animatable(0f) }
    var folderBack by remember { mutableFloatStateOf(0f) }
    val folderGeometry = remember { FolderGeometry() }
    val folderSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    // A folder dissolved by the last change (its last app left in its place unfolds there); found as the screen
    // composes the new layout, before that app's icon is made
    val previousLayout = remember { arrayOfNulls<Layout>(1) }
    val unfolding = remember(layout) {
        val dissolved = dissolvedInto(previousLayout[0], layout)
        previousLayout[0] = layout
        dissolved
    }
    val drawerTargets = remember { DrawerTargets() }
    val risingField = remember { RisingField() }
    val widgetFrame = remember { WidgetFrame() }
    fun openFolderAt(folder: FolderItem, bounds: Rect, docked: Boolean, drawerProfile: Profile? = null) {
        openFolder = OpenFolder(folder.id, bounds, docked, drawerProfile)
        scope.launch { folderProgress.animateTo(1f, folderSpec) }
    }
    // The private space's tile tapped while locked (LOGIKA §18.3, [D9]): its panel opens once the space is unlocked,
    // growing from where the tile was; forgotten when the drawer closes
    var privatePending by remember { mutableStateOf<Rect?>(null) }
    fun openPrivateSpace(bounds: Rect) {
        openFolder = OpenFolder.privateSpace(bounds)
        scope.launch { folderProgress.animateTo(1f, folderSpec) }
    }
    fun closeFolder() {
        if (openFolder == null) return
        scope.launch {
            folderProgress.animateTo(0f, folderSpec)
            folderBack = 0f
            // A drag from the panel keeps it (unseen) until it ends: the dragged cell's gesture lives there
            if (drag.drag?.source != DragSource.FOLDER && drag.drag?.source != DragSource.MENU) openFolder = null
        }
    }
    val wallpaperScroll by app.preferences.wallpaperScroll.collectAsStateWithLifecycle(true)
    val darkTextNow by rememberUpdatedState(darkText)
    val recentKeys by app.recents.apps.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val view = LocalView.current
    val spec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val hideKeyboard by rememberUpdatedState {
        keyboard?.hide()
        focusManager.clearFocus()
    }
    val query = rememberTextFieldState()
    val drawer = remember { DrawerState(scope, spec, onClosing = { hideKeyboard() }, onReset = { query.clearText() }) }
    val browser by app.apps.browser.collectAsStateWithLifecycle()
    // Settings › Home screen (SPEC §15.2)
    val gridChoice = grid?.let { GridChoice.of(it.columns, it.rows) } ?: GridChoice.MEDIUM
    val iconSizeDp = gridChoice.iconDp
    val labelSize = gridChoice.labelSp
    val labelsOn by app.preferences.labels.collectAsStateWithLifecycle(true)
    val twoLines by app.preferences.twoLineLabels.collectAsStateWithLifecycle(false)
    val searchFieldOn by app.preferences.searchField.collectAsStateWithLifecycle(true)
    val swipeDown by app.preferences.swipeDown.collectAsStateWithLifecycle(false)
    val labelLines = if (!labelsOn) 0 else if (twoLines) 2 else 1
    val engine by app.preferences.searchEngine.collectAsStateWithLifecycle(SearchEngine.DUCKDUCKGO)
    val recentEnabled by app.preferences.recentEnabled.collectAsStateWithLifecycle(true)
    val keyboardAtOnce by app.preferences.keyboardAtOnce.collectAsStateWithLifecycle(false)
    val shortcutsChanged by app.apps.shortcutsChanged.collectAsStateWithLifecycle()
    val pullForSearchPx = with(density) { PULL_FOR_SEARCH.toPx() }
    // After a launch from search, the sheet closes and the field empties once the launcher is out of sight
    var resetWhenHidden by remember { mutableStateOf(false) }
    val flingPx = with(density) { FLING_VELOCITY.toPx() }
    val blurPx = with(density) { BLUR_RADIUS.toPx() }
    val folderBlurPx = with(density) { FOLDER_BLUR.toPx() }
    var backProgress by remember { mutableFloatStateOf(0f) }
    val snackbars = remember { SnackbarHostState() }
    var errorShown by remember { mutableStateOf<ErrorDetails?>(null) }
    var snackbarHeight by remember { mutableStateOf(0.dp) }
    val dark = isSystemInDarkTheme()
    val blur by rememberUpdatedState(blurSupported)

    // The widget picker (SPEC §11.1), from the empty-space menu and edit mode
    var pickerOpen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        // Home on the home screen: first what is open closes; with nothing open, back to page 1 (SPEC §4.1)
        homePresses.collect { inFront ->
            val somethingOpen = drawer.isOpen || menus.open > 0 || editing || openFolder != null || widgetFrame.widget != null || drag.active || pickerOpen
            menus.dismissAll()
            widgetFrame.close()
            editing = false
            if (!inFront) {
                openFolder = null
                folderProgress.snapTo(0f)
            } else {
                closeFolder()
            }
            when {
                !inFront -> drawer.snapClosed()
                somethingOpen -> drawer.close()
                // Its own coroutine: a touch that stops the scroll must not end this collector (Home would stop working)
                pager.currentPage != 0 -> scope.launch { pager.animateScrollToPage(0) }
            }
        }
    }
    // The pages shrink onto panels while something is dragged on the home screen (as Launcher3's spring-loaded state)
    // and in edit mode; the wallpaper blurs under them as under the drawer (the owner, 9 Dec 2026)
    val springLoaded = drag.active && !drawer.isOpen
    val pageScale by animateFloatAsState(
        when {
            editing -> EDIT_SCALE + 0.05f * editBack
            springLoaded -> SPRING_SCALE
            else -> 1f
        },
        MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "pages",
    )
    // Read where it's drawn, not here: the screen isn't composed again every frame of the shrinking
    val shrink = { ((1f - pageScale) / (1f - SPRING_SCALE)).coerceIn(0f, 1f) }
    // A lifted widget takes the scale the pages are going to (as Launcher3): its picture matches the cells under it
    SideEffect { drag.pageScale = if (editing) EDIT_SCALE else SPRING_SCALE }
    // As Launcher3: a drag on the home screen brings an empty page past the last one at once, peeking at the side; it
    // goes again after the drag unless something was dropped on it
    LaunchedEffect(springLoaded) { if (springLoaded && !editing) extraPage = true }
    LaunchedEffect(Unit) {
        snapshotFlow {
            if (blur) maxOf(maxOf(drawer.progress, shrink()) * blurPx, folderProgress.value.coerceIn(0f, 1f) * folderBlurPx).roundToInt() else 0
        }.distinctUntilChanged().collect(onWindowBlur)
    }
    LaunchedEffect(dark) {
        // Over the sheet the bars follow the theme; over the wallpaper, its hint for dark text (SPEC §4.4)
        snapshotFlow { if (drawer.progress > 0.5f) !dark else darkTextNow }.distinctUntilChanged().collect(onSheetOver)
    }
    // After a committed Back the sheet leaves as the gesture left it (lower, smaller); the gesture's offset resets once it is closed
    LaunchedEffect(Unit) {
        // Not while an app dragged from the sheet is still held: its cell (a search result too) must stay
        snapshotFlow { drawer.isOpen || drag.drag?.let { it.source == DragSource.DRAWER || it.inSheet } == true }.collect { open ->
            if (!open) {
                backProgress = 0f
                // A drawer folder's panel goes with the drawer
                if (openFolder?.drawer != null && drag.drag?.source != DragSource.FOLDER && drag.drag?.source != DragSource.MENU) {
                    openFolder = null
                    folderProgress.snapTo(0f)
                }
                resetWhenHidden = false
                privatePending = null
                // Nothing typed is kept (SPEC §9.6)
                query.clearText()
                drawer.mode = SheetMode.DRAWER
                app.apps.forgetShortcuts()
            }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (resetWhenHidden) {
            resetWhenHidden = false
            drawer.snapClosed()
        }
    }
    // A launch that never hid the launcher (a shortcut that only toggles something, a translucent activity, the
    // other half of a split screen): the sheet still closes, with motion, once it is clear nothing covers it
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(resetWhenHidden) {
        if (resetWhenHidden) {
            delay(LAUNCH_SETTLE_MS)
            if (resetWhenHidden && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                resetWhenHidden = false
                drawer.close()
            }
        }
    }
    val backCommit = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    // Edit mode's Back: the page grows from 80 % toward 85 % with the gesture, then the mode ends (SPEC §7.1)
    PredictiveBackHandler(enabled = editing && !drawer.isOpen) { events ->
        try {
            events.collect { editBack = it.progress }
            editing = false
        } finally {
            editBack = 0f
        }
    }
    PredictiveBackHandler(enabled = drawer.isOpen) { events ->
        try {
            events.collect { backProgress = it.progress }
            drawer.close(backCommit)
        } catch (e: CancellationException) {
            backProgress = 0f
            throw e
        }
    }
    // The open folder's Back: the panel shrinks toward its icon with the gesture (SPEC §8.3)
    // Registered after the drawer's: over a drawer folder, Back closes the folder first
    // Only while it is open, not while it closes: the next Back is the drawer's
    PredictiveBackHandler(enabled = openFolder != null && folderProgress.targetValue > 0f) { events ->
        try {
            events.collect { folderBack = it.progress }
            closeFolder()
        } catch (e: CancellationException) {
            folderBack = 0f
            throw e
        }
    }
    // A widget's resize frame: Back ends it (SPEC §10.4 a tap beside it does too)
    BackHandler(enabled = widgetFrame.widget != null) { widgetFrame.close() }
    // Another page, the drawer, edit mode or a drag: the frame goes
    LaunchedEffect(pager.currentPage, drawer.isOpen, editing, drag.active, openFolder != null) { widgetFrame.close() }
    // Leaving the home screen ends it too (back from Recents its widget may have changed)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { widgetFrame.close() }
    // The layout changed under it (the widget gone, moved, the grid smaller): it goes, unless its own resize did that
    LaunchedEffect(layout) {
        val framed = widgetFrame.widget ?: return@LaunchedEffect
        if (widgetFrame.resizing != null) return@LaunchedEffect
        val placed = layout?.let { LayoutOps.placed(it, framed.id) }
        val page = grid?.pages?.indexOfFirst { page -> page.items.any { it.item.id == framed.id } }
        if (placed == null || page != widgetFrame.page || placed.x != widgetFrame.x || placed.y != widgetFrame.y || placed.spanX != widgetFrame.w || placed.spanY != widgetFrame.h) {
            widgetFrame.close()
        }
    }

    val couldNotOpen = stringResource(R.string.error_app_not_opened)
    val sdUnavailable = stringResource(R.string.msg_sd_unavailable)
    val couldNotOpenShortcut = stringResource(R.string.error_shortcut_not_opened)
    val couldNotOpenBrowser = stringResource(R.string.error_browser_not_opened)
    val show = stringResource(R.string.button_show)
    val context = LocalContext.current
    val failed: (String, Exception) -> Unit = { message, e -> scope.reportFailure(snackbars, message, e.toString(), show) { errorShown = it } }
    val openApp: (AppEntry, Rect, Boolean) -> Unit = open@{ entry, bounds, fromSearch ->
        // Its state first (SPEC §4.6): storage gone – said; its paused profile – resumed; coming back from the archive – nothing.
        // Suspended and archived apps open: the system says why, or brings the app back from the archive
        when {
            entry.unavailable -> {
                scope.launch { snackbars.showSnackbar(sdUnavailable, duration = SnackbarDuration.Short) }
                return@open
            }
            entry.key.profile in appList.paused -> {
                try {
                    app.apps.setPaused(entry.key.profile, paused = false)
                } catch (e: SecurityException) {
                    failed(couldNotOpen, e)
                }
                return@open
            }
            entry.archived && (entry.key.packageName to entry.user) in app.apps.installs.value -> return@open
        }
        try {
            app.apps.launch(entry, view, bounds.toWindowRect())
            if (recentEnabled) app.recents.record(entry.key) { appList.find(it) != null }
            if (fromSearch) resetWhenHidden = true
        } catch (e: ActivityNotFoundException) {
            failed(couldNotOpen, e)
        } catch (e: SecurityException) {
            failed(couldNotOpen, e)
        }
    }
    val openShortcut: (ShortcutEntry, Rect) -> Unit = { entry, bounds ->
        try {
            app.apps.launch(entry, view, bounds.toWindowRect())
            resetWhenHidden = true
        } catch (e: ActivityNotFoundException) {
            failed(couldNotOpenShortcut, e)
        } catch (e: IllegalStateException) {
            // The shortcut was disabled or its profile locked meanwhile
            failed(couldNotOpenShortcut, e)
        } catch (e: SecurityException) {
            failed(couldNotOpenShortcut, e)
        }
    }
    val openWeb: (WebRow) -> Unit = { row ->
        browser?.let { current ->
            try {
                val intent = when (row) {
                    is WebRow.Open -> app.apps.webOpenIntent(current, WebQuery.url(row.text))
                    is WebRow.Search -> when (engine) {
                        // One step: the results' address, opened like any page
                        SearchEngine.DUCKDUCKGO -> app.apps.webOpenIntent(current, WebQuery.duckDuckGoUrl(row.text))
                        SearchEngine.BROWSER -> app.apps.webSearchIntent(current, row.text)
                    }
                }
                context.startActivity(intent)
                resetWhenHidden = true
            } catch (e: ActivityNotFoundException) {
                failed(couldNotOpenBrowser, e)
            }
        }
    }

    val couldNotShowInfo = stringResource(R.string.error_app_info_not_opened)
    val couldNotUninstall = stringResource(R.string.error_uninstall_not_opened)
    val couldNotPause = stringResource(R.string.error_work_not_changed)
    val addedText = stringResource(R.string.msg_added_to_home)
    val removedText = stringResource(R.string.msg_removed_from_home)
    val undoLabel = stringResource(R.string.button_undo)
    val addedToHome: (AppEntry) -> Unit = { entry ->
        app.home.addToHome(entry)?.let { page ->
            scope.launch {
                snackbars.currentSnackbarData?.dismiss()
                snackbars.showSnackbar(addedText.format(page))
            }
        }
    }
    // Remove acts at once; Undo in the snackbar puts it back (SPEC §7.2)
    val folderRemovedText = stringResource(R.string.msg_folder_removed)
    val folderRemovedUnnamed = stringResource(R.string.msg_folder_removed_unnamed)
    val widgetRemovedText = stringResource(R.string.msg_widget_removed)
    // Hiding an app (SPEC §13): its icons, shortcuts and search results go; the drawer and search skip it
    val hideApp = rememberHideApp(snackbars)
    val hideAppNow by rememberUpdatedState(hideApp)
    val hiddenApps = remember(layout) { layout?.hidden?.map { it.packageName to it.profile }?.toSet().orEmpty() }
    val hiddenAppsNow by rememberUpdatedState(hiddenApps)
    // The default apps' duplicates (SPEC §13.4): asked whenever the drawer opens (the defaults change in the system's
    // settings); a card proposes, never acts
    var duplicates by remember { mutableStateOf<Duplicates?>(null) }
    val duplicatesSeen by app.preferences.duplicatesSeen.collectAsStateWithLifecycle(null)
    // Asked at every return to the home screen and when the apps change, before the drawer opens (the card is there
    // from its first frame); the defaults change in the system's settings
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumes++ }
    LaunchedEffect(resumes, appList) {
        if (!appList.loaded) return@LaunchedEffect
        val found = app.apps.duplicates()
        // Any change of the defaults counts, back to earlier ones too: what was answered for them asks again
        if (found.signature != app.preferences.defaultsObserved.first()) app.preferences.defaultsChanged(found.signature)
        duplicates = found
    }
    val defaultsCard = remember(duplicates, hiddenApps, duplicatesSeen, appList) {
        val found = duplicates ?: return@remember null
        // Only after a change of the defaults (SPEC §13.4): a signature acted on or put off doesn't ask again
        if (found.signature == duplicatesSeen) return@remember null
        fun entry(packageName: String) = appList.of(Profile.MAIN).firstOrNull { it.key.packageName == packageName }
        // Back to a default whose icon is hidden first; else the system apps another default replaced
        found.defaults.firstNotNullOfOrNull { if ((it to Profile.MAIN) in hiddenApps) entry(it) else null }?.let { return@remember DefaultsCard.Show(found.signature, it) }
        val visible = found.duplicates.filter { (it to Profile.MAIN) !in hiddenApps }.mapNotNull(::entry)
        if (visible.isEmpty()) return@remember null
        // A default without a launcher icon of its own still has a name
        DefaultsCard.Hide(found.signature, visible, found.replacing.map { name -> entry(name)?.label ?: found.labels[name] ?: name })
    }
    // Defaults with nothing to propose are seen too: hiding a default by hand later (no change) brings no card
    LaunchedEffect(duplicates, defaultsCard, layout != null) {
        val found = duplicates ?: return@LaunchedEffect
        if (defaultsCard == null && layout != null && found.signature != duplicatesSeen) app.preferences.setDuplicatesSeen(found.signature)
    }
    val hiddenAllText = stringResource(R.string.msg_hidden)
    val defaultsCardAction: (DefaultsCard) -> Unit = { card ->
        // Acted on: this change of the defaults asks no more (a later Show or Hide by hand brings no card back)
        scope.launch { app.preferences.setDuplicatesSeen(card.signature) }
        when (card) {
            is DefaultsCard.Show -> app.home.show(card.app.key.packageName, Profile.MAIN)
            is DefaultsCard.Hide -> {
                // Never a current default (results a moment old)
                val defaultsNow = duplicates?.defaults.orEmpty()
                val keys = card.duplicates.map { it.key.packageName }.filter { it !in defaultsNow }.distinct().map { it to Profile.MAIN }
                app.home.hideAll(keys)?.let { change ->
                    scope.launch {
                        snackbars.currentSnackbarData?.dismiss()
                        val names = card.duplicates.distinctBy { it.key.packageName }.joinToString(", ") { it.label }
                        var undone = false
                        try {
                            if (snackbars.showSnackbar(hiddenAllText.format(names), actionLabel = undoLabel, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) {
                                undone = true
                                app.home.undoHideAll(change, keys)
                            }
                        } finally {
                            if (!undone) app.home.forgetHide(change)
                        }
                    }
                }
            }
        }
    }
    val removedFromHome: (Long, String) -> Unit = { id, label ->
        app.home.remove(id)?.let { removed ->
            // A folder's own message: its apps stay in the drawer (SPEC §8.2); a widget's (SPEC §11.6)
            val message = when {
                removed.item is WidgetItem -> widgetRemovedText.format(label)
                removed.item !is FolderItem -> removedText.format(label)
                label.isEmpty() -> folderRemovedUnnamed
                else -> folderRemovedText.format(label)
            }
            scope.launch {
                snackbars.currentSnackbarData?.dismiss()
                var undone = false
                try {
                    if (snackbars.showSnackbar(message, actionLabel = undoLabel, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) {
                        undone = true
                        // Back where it was, its page too if it went: shown there
                        app.home.undo(removed)?.let { page ->
                            val applied = app.home.layout.value
                            snapshotFlow { layout }.first { it === applied }
                            if (pager.currentPage != page) pager.animateScrollToPage(page)
                        }
                    }
                } finally {
                    // A widget's id goes once Undo has passed (SPEC §11.6), also when the screen went with the snackbar
                    if (!undone) app.home.forgetRemoved(removed)
                }
            }
        }
    }
    val addedToHomeNow by rememberUpdatedState(addedToHome)
    val removedFromHomeNow by rememberUpdatedState(removedFromHome)
    val couldNotWallpaper = stringResource(R.string.error_wallpaper_not_opened)
    val openWallpaper: () -> Unit = {
        try {
            context.startActivity(Intent(Intent.ACTION_SET_WALLPAPER))
        } catch (e: ActivityNotFoundException) {
            failed(couldNotWallpaper, e)
        }
    }
    // A widget's resize frame and menu (SPEC §10.4, §11.5)
    val activity = LocalActivity.current
    widgetFrame.actions = WidgetFrame.Actions(
        describe = describe@{ item ->
            val info = item.appWidgetId?.let(app.widgets::info) ?: return@describe null
            val current = grid ?: return@describe null
            val placed = layout?.let { LayoutOps.placed(it, item.id) } ?: return@describe null
            // The cells at full size (the page may still be scaled by a drag or edit mode)
            val cells = app.home.cells.takeIf { it.width > 0f && it.columns == current.columns } ?: return@describe null
            val cellWidth = cells.width
            val cellHeight = cells.height
            val limits = app.widgets.limits(info, Span(placed.spanX, placed.spanY), cellWidth, cellHeight, current.columns, current.rows)
            val reconfigurable = info.configure != null && info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0
            Triple(limits, reconfigurable, info.loadLabel(context.packageManager))
        },
        resize = { item, x, y, w, h -> app.home.resizeWidget(item.id, x, y, w, h) },
        reconfigure = { item ->
            val id = item.appWidgetId
            if (id != null && activity != null) {
                try {
                    // Its result isn't needed: the provider updates the widget itself
                    app.widgets.host.startAppWidgetConfigureActivityForResult(activity, id, 0, REQUEST_RECONFIGURE, null)
                } catch (e: ActivityNotFoundException) {
                    failed(couldNotOpen, e)
                }
            }
        },
        remove = { item, label -> removedFromHome(item.id, label) },
    )
    // From an app's menu: only its widgets (SPEC §10.1)
    var pickerAppPackage by rememberSaveable { mutableStateOf<String?>(null) }
    var pickerAppProfile by rememberSaveable { mutableStateOf<Profile?>(null) }
    fun setPickerApp(value: Pair<String, Profile>?) {
        pickerAppPackage = value?.first
        pickerAppProfile = value?.second
    }
    val widgetNotAdded = stringResource(R.string.msg_widget_not_added)
    LaunchedEffect(Unit) {
        // A refused permission leaves no widget, its cells free again (SPEC §11.3); a cancelled one says nothing
        app.widgets.outcomes.collect { outcome ->
            if (outcome == WidgetOutcome.REFUSED) {
                snackbars.currentSnackbarData?.dismiss()
                snackbars.showSnackbar(widgetNotAdded, duration = SnackbarDuration.Short)
            }
        }
    }
    // An app's pin request accepted while another app showed: where it went, once the home screen shows (SPEC §11.7)
    LaunchedEffect(Unit) {
        app.home.added.filterNotNull().collect { page ->
            app.home.addedShown()
            snackbars.currentSnackbarData?.dismiss()
            snackbars.showSnackbar(addedText.format(page), duration = SnackbarDuration.Short)
        }
    }
    val layoutUnreadable = stringResource(R.string.error_layout_unreadable)
    LaunchedEffect(Unit) {
        app.home.problems.collect { problem ->
            failed(layoutUnreadable, problem)
            app.home.problemShown()
        }
    }
    // The wallpaper moves with the pages (SPEC §4.1), when so set. As in Launcher3, it moves as if there were at least
    // [PARALLAX_MIN_PAGES] pages, page 1 at its left edge: page 1 keeps the same view however many pages there are, and
    // each page moves it by the same step. Only the real pages count (not the page past the last one during a drag, nor
    // edit mode's "+" page); when a change of their number does move it (more pages than that), it glides there
    // instead of jumping, while a scroll still moves it directly with the finger
    val realPages by rememberUpdatedState(grid?.pages?.size ?: 1)
    val glide = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(pager, wallpaperScroll) {
        val wallpapers = WallpaperManager.getInstance(context)
        val offset = Animatable(-1f)
        var lastCount = -1
        var glideUntil = 0L
        snapshotFlow { (pager.currentPage + pager.currentPageOffsetFraction) to realPages }.collectLatest { (position, count) ->
            val token = view.windowToken ?: return@collectLatest
            val span = maxOf(count, PARALLAX_MIN_PAGES)
            val target = if (wallpaperScroll) (position / (span - 1)).coerceIn(0f, 1f) else 0.5f
            if (lastCount != count) {
                if (lastCount != -1) glideUntil = SystemClock.uptimeMillis() + WALLPAPER_GLIDE_MS
                lastCount = count
                wallpapers.setWallpaperOffsetSteps(if (wallpaperScroll) 1f / (maxOf(count, PARALLAX_MIN_PAGES) - 1) else 0f, 0f)
            }
            if (offset.value >= 0f && SystemClock.uptimeMillis() < glideUntil) {
                // A newer value restarts the glide from where the wallpaper is (collectLatest)
                offset.animateTo(target, glide) { wallpapers.setWallpaperOffsets(token, value, 0.5f) }
            } else {
                offset.snapTo(target)
                wallpapers.setWallpaperOffsets(token, target, 0.5f)
            }
        }
    }
    val openShortcutNow by rememberUpdatedState(openShortcut)
    val failedNow by rememberUpdatedState(failed)
    val couldNotShowInfoNow by rememberUpdatedState(couldNotShowInfo)
    val appListNow by rememberUpdatedState(appList)
    val couldNotOpenStoreNow by rememberUpdatedState(stringResource(R.string.error_store_not_opened))
    val couldNotUninstallNow by rememberUpdatedState(couldNotUninstall)
    val appActions = remember(view) {
        AppActions(
            openShortcut = { entry, bounds -> openShortcutNow(entry, bounds) },
            appInfo = { entry, bounds ->
                try {
                    app.apps.showAppInfo(entry, view, bounds.toWindowRect())
                } catch (e: ActivityNotFoundException) {
                    failedNow(couldNotShowInfoNow, e)
                } catch (e: SecurityException) {
                    failedNow(couldNotShowInfoNow, e)
                }
            },
            uninstall = { entry ->
                try {
                    context.startActivity(app.apps.uninstallIntent(entry))
                } catch (e: ActivityNotFoundException) {
                    failedNow(couldNotUninstallNow, e)
                }
            },
            menuShortcuts = { app.apps.menuShortcuts(it) },
            addToHome = { entry -> addedToHomeNow(entry) },
            removeFromHome = { id, label -> removedFromHomeNow(id, label) },
            hasWidgets = { entry -> withContext(Dispatchers.IO) { app.widgets.hasWidgets(entry.key.packageName, entry.user) } },
            hide = { entry -> hideAppNow(entry) },
            openWidgets = { entry ->
                // Over the home screen, where the widget goes
                drawer.close()
                closeFolder()
                setPickerApp(entry.key.packageName to entry.key.profile)
                pickerOpen = true
            },
            // As Launcher3's PRIVATE_PROFILE_INSTALL: a personal app, the space unlocked, the app's activity not in it,
            // never Settings (LOGIKA §18.6, [D6])
            canInstallInPrivate = { entry ->
                val list = appListNow
                entry.key.profile == Profile.MAIN && list.privateSpace?.state == PrivateState.UNLOCKED &&
                    entry.key.packageName != SETTINGS_PACKAGE &&
                    list.of(Profile.PRIVATE).none { it.key.component == entry.key.component }
            },
            installInPrivate = { entry ->
                val sender = app.apps.privateSpaceStore(entry.key.packageName)
                try {
                    if (sender == null) throw IntentSender.SendIntentException("No app store in the private space")
                    startInFront(context, sender)
                } catch (e: IntentSender.SendIntentException) {
                    failedNow(couldNotOpenStoreNow, e)
                }
            },
        )
    }
    val pauseProfile: (Profile, Boolean) -> Unit = { profile, pause ->
        try {
            app.apps.setPaused(profile, pause)
        } catch (e: SecurityException) {
            // Not the home app (the system allows it to the default launcher only)
            failed(couldNotPause, e)
        }
    }

    // The private space (LOGIKA §18): its tile in the drawer, its panel, locking and unlocking
    val privateSpace = appList.privateSpace
    val couldNotChangePrivate = stringResource(R.string.error_private_not_changed)
    val couldNotOpenPrivateSettings = stringResource(R.string.error_private_settings_not_opened)
    val couldNotOpenStore = stringResource(R.string.error_store_not_opened)
    val setPrivateLocked: (Boolean) -> Unit = { lock ->
        try {
            // Unlocking, the system asks for the lock itself and tells the launcher nothing of it; the profile's
            // broadcasts bring the new state (LOGIKA §18.2)
            app.apps.setPaused(Profile.PRIVATE, lock)
        } catch (e: SecurityException) {
            // Not the default home app in front (the system allows it to that one only)
            privatePending = null
            failed(couldNotChangePrivate, e)
        }
    }
    val tapPrivateSpace: (Rect) -> Unit = { bounds ->
        when (privateSpace?.state) {
            PrivateState.LOCKED -> {
                privatePending = bounds
                setPrivateLocked(false)
            }
            PrivateState.UNLOCKED -> openPrivateSpace(bounds)
            // Unlocking: it opens by itself once ready, when it was asked from here
            else -> Unit
        }
    }
    // Unlocked after a tap on its tile: the panel opens (LOGIKA §18.3, [D9])
    LaunchedEffect(privateSpace?.state) {
        val bounds = privatePending
        if (privateSpace?.state == PrivateState.UNLOCKED && bounds != null) {
            privatePending = null
            if (drawer.isOpen && openFolder == null) openPrivateSpace(bounds)
        }
    }
    // The system's pages for the space are handed over as intent senders: started from here, the launcher in front
    val sendToSystem: (IntentSender, String) -> Unit = { sender, failure ->
        try {
            startInFront(context, sender)
        } catch (e: IntentSender.SendIntentException) {
            failed(failure, e)
        }
    }

    // The drag (LOGIKA §11): what is under the finger, the rest before a rest decides, the edges turning pages
    val edgePx = with(density) { EDGE.toPx() }
    val sheetTopPx = with(density) { (WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 4.dp + 48.dp).toPx() }
    val windowInfo = LocalWindowInfo.current
    fun gridFor(page: Int): Grid? = grid?.let { if (page >= it.pages.size) it.copy(pages = it.pages + Page()) else it }
    fun targetAt(finger: Offset): DropTarget {
        val dragged = drag.drag ?: return DropTarget.None
        // The drop targets first: they stand over everything, the panel too
        drag.buttons.entries.firstOrNull { it.value.contains(finger) }?.let { return DropTarget.Button(it.key) }
        // Out of a menu over an open folder: the panel goes (kept for the gesture, unseen), the home screen is the target
        if (dragged.source == DragSource.MENU && openFolder != null && folderProgress.targetValue > 0f) closeFolder()
        if (dragged.source == DragSource.FOLDER && openFolder != null && folderProgress.targetValue > 0f) {
            // Over the panel: a place in its grid (SPEC §8.3: reorder), counted without the dragged item; out of it,
            // the panel closes and the drag goes on over the home screen
            if (folderGeometry.panel.contains(finger)) {
                val open = openFolder!!
                val folder = layout?.let { current -> open.drawer?.let { LayoutOps.drawerFolder(current, it, open.id) } ?: LayoutOps.folder(current, open.id) }
                val count = folder?.items?.count { it.id != dragged.item?.id } ?: 0
                return DropTarget.FolderSlot(folderGeometry.slotAt(finger, count))
            }
            closeFolder()
        }
        // Only with the sheet fully up: while a drag slides it away, the finger is over the home screen already
        if ((dragged.source == DragSource.DRAWER || dragged.source == DragSource.MENU || dragged.drawerFolder != null) && drawer.isOpen && drawer.progress >= 1f) {
            // Past the sheet's top edge the sheet slides away and the drag goes on over the home screen (SPEC §6.6)
            if (finger.y < sheetTopPx && drawer.progress >= 1f) {
                drawer.close()
                return DropTarget.None
            }
            // Over the sheet: the middle of a loose app or a drawer folder takes the app (SPEC §6.7), in its profile
            // (from the list or a drawer folder, not from the recent row or results)
            val key = dragged.entry?.key ?: return DropTarget.Sheet
            if (!dragged.listed && dragged.drawerFolder == null) return DropTarget.Sheet
            val previous = drag.target as? DropTarget.DrawerMerge
            // As on the home screen: the dragged icon's middle on the other's
            val held = finger - dragged.grab * drag.liftScale + Offset(geometry.iconPx, geometry.iconPx) * (drag.liftScale / 2f)
            val target = drawerTargets.at(
                held,
                radius = { geometry.iconPx * MERGE_RADIUS * (if (previous?.target == it) MERGE_HOLD else 1f) },
                accept = { it != key && (it !is AppKey || it.profile == key.profile) },
            ) ?: return DropTarget.Sheet
            return if (previous?.target == target) previous else DropTarget.DrawerMerge(target, false)
        }
        val dockItems = layout?.dock.orEmpty()
        // A folder is never put into another (SPEC §8.3); an app or a shortcut may join an icon or a folder
        // (a pinned shortcut neither: a folder's previews are apps)
        val merges = dragged.homeItem !is FolderItem && dragged.homeItem !is WidgetItem && dragged.homeItem !is ShortcutItem &&
            dragged.shortcut == null && dragged.newWidget == null
        val mergeRadius = geometry.iconPx * MERGE_RADIUS
        // Folders are made by putting the dragged icon on another (the owner, 9 Dec 2026: aiming the finger made merging
        // feel random): its middle as drawn, wherever the finger holds it
        val iconMiddle = finger - dragged.grab * drag.liftScale + Offset(geometry.iconPx, geometry.iconPx) * (drag.liftScale / 2f)
        // A widget never goes into the dock
        if (!editing && dragged.homeItem !is WidgetItem && dragged.newWidget == null && geometry.dock.inflate(with(density) { DOCK_SLACK.toPx() }).contains(finger)) {
            val others = dockItems.filter { it.id != dragged.homeItem?.id }
            if (merges && others.isNotEmpty()) {
                // The middle of a dock icon as the dock draws it now (with the gap, if open): a folder there, also in a
                // full dock; held a little further once there, so the icons don't move in and out under the finger
                val previous = drag.target
                val gap = (previous as? DropTarget.Dock)?.index
                val slots = others.size + (if (gap != null) 1 else 0)
                val slot = geometry.dock.width / slots
                others.forEachIndexed { index, item ->
                    // Only apps and folders take others
                    if (item !is AppItem && item !is FolderItem) return@forEachIndexed
                    val position = if (gap != null && index >= gap) index + 1 else index
                    val center = Offset(geometry.dock.left + slot * (position + 0.5f), geometry.dock.top + geometry.iconPx / 2)
                    val held = previous is DropTarget.Merge && previous.target == item.id
                    if ((iconMiddle - center).getDistance() < mergeRadius * (if (held) MERGE_HOLD else 1f)) {
                        return if (held) previous else DropTarget.Merge(item.id, null, index, 0, false)
                    }
                }
            }
            if (dragged.source != DragSource.DOCK && others.size >= LayoutOps.DOCK_CAPACITY) return DropTarget.Dock(null)
            val slot = geometry.dock.width / (others.size + 1)
            return DropTarget.Dock(((finger.x - geometry.dock.left) / slot).toInt().coerceIn(0, others.size))
        }
        val area = geometry.grid
        val current = grid ?: return DropTarget.None
        // A widget is placed by its picture, wherever the finger holds it (a corner, an edge): its middle must be over
        // the grid; an icon by the finger
        val snapshot = dragged.snapshot
        val corner = finger - dragged.grab * drag.liftScale
        val point = if (snapshot != null) corner + Offset(snapshot.width.toFloat(), snapshot.height.toFloat()) * (drag.liftScale / 2f) else finger
        if (point.y < area.top || point.y > area.bottom) return DropTarget.None
        // Beside the shrunk page, over a neighbor's edge, or at the screen's edge: the page turns
        if ((finger.x < area.left || finger.x < edgePx) && pager.currentPage > 0) return DropTarget.Edge(-1)
        if ((finger.x > area.right || finger.x > windowInfo.containerSize.width - edgePx) && pager.currentPage <= current.pages.size - 1) return DropTarget.Edge(1)
        if (point.x < area.left || point.x > area.right) return DropTarget.None
        val span = dragged.span
        val (x, y) = if (snapshot == null && span.x == 1 && span.y == 1) {
            ((finger.x - area.left) / (area.width / current.columns)).toInt().coerceIn(0, current.columns - 1) to
                ((finger.y - area.top) / (area.height / current.rows)).toInt().coerceIn(0, current.rows - 1)
        } else {
            // A widget lands by its top left corner (where the picture's corner is, to the nearest cell), all of it in the grid
            val cellWidth = area.width / current.columns
            val cellHeight = area.height / current.rows
            ((corner.x - area.left + cellWidth / 2) / cellWidth).toInt().coerceIn(0, (current.columns - span.x).coerceAtLeast(0)) to
                ((corner.y - area.top + cellHeight / 2) / cellHeight).toInt().coerceIn(0, (current.rows - span.y).coerceAtLeast(0))
        }
        if (merges) {
            // The middle of an icon or a folder on the page (SPEC §8.1): a folder there
            val under = current.pages.getOrNull(pager.currentPage)?.items?.firstOrNull { it.covers(x, y) && it.item.id != dragged.homeItem?.id }
            if (under != null && under.spanX == 1 && under.spanY == 1 && (under.item is AppItem || under.item is FolderItem)) {
                val scale = if (geometry.page.height > 0f) area.height / geometry.page.height else 1f
                val cellWidth = area.width / current.columns
                val cellHeight = area.height / current.rows
                val content = (geometry.iconPx + geometry.gapPx + geometry.labelPx) * scale
                val center = Offset(area.left + cellWidth * (x + 0.5f), area.top + cellHeight * y + (cellHeight - content) / 2 + geometry.iconPx * scale / 2)
                val previous = drag.target
                val held = previous is DropTarget.Merge && previous.target == under.item.id
                if ((iconMiddle - center).getDistance() < mergeRadius * scale * (if (held) MERGE_HOLD else 1f)) {
                    return if (held) previous else DropTarget.Merge(under.item.id, pager.currentPage, x, y, false)
                }
            }
        }
        val previous = drag.target as? DropTarget.Cell
        if (previous != null && previous.page == pager.currentPage && previous.x == x && previous.y == y) return previous
        // A free cell is the landing at once (nothing has to move); a taken one waits for the rest (LOGIKA §11.5)
        val page = pager.currentPage
        val free = gridFor(page)?.let { LayoutOps.fits(LayoutOps.occupancy(it, page, dragged.homeItem?.id), x, y, span.x, span.y) } == true
        return DropTarget.Cell(page, x, y, if (free) Landing.Place(sh.hnet.launcher.layout.Cell(page, x, y)) else null)
    }
    // A rest of 150 ms on a cell decides where the item lands; passing over cells moves nothing (LOGIKA §11.5)
    val restingOn = (drag.target as? DropTarget.Cell)?.takeIf { it.landing == null }
    LaunchedEffect(restingOn) {
        val cell = restingOn ?: return@LaunchedEffect
        // Over an icon a folder could be made with, the icon waits longer before making room: there is time to reach
        // its middle (as Launcher3's reorder delay)
        val occupant = gridFor(cell.page)?.pages?.getOrNull(cell.page)?.items?.firstOrNull { it.covers(cell.x, cell.y) && it.item.id != drag.drag?.homeItem?.id }
        val mergeable = occupant != null && (occupant.item is AppItem || occupant.item is FolderItem) && drag.drag?.let { it.shortcut == null && it.newWidget == null && it.homeItem !is FolderItem && it.homeItem !is WidgetItem && it.homeItem !is ShortcutItem } == true
        delay(if (mergeable) REORDER_MS else REST_MS)
        val pageGrid = gridFor(cell.page) ?: return@LaunchedEffect
        if (drag.target == cell) drag.target = cell.copy(landing = GridSolver.land(pageGrid, cell.page, drag.drag?.span?.x ?: 1, drag.drag?.span?.y ?: 1, cell.x, cell.y, drag.drag?.homeItem?.id))
    }
    // A rest of 150 ms on an icon's middle makes it a folder target (LOGIKA §12.2): crossing icons makes no folders
    val mergingOn = drag.target.takeIf { (it is DropTarget.Merge && !it.ready) || (it is DropTarget.DrawerMerge && !it.ready) }
    LaunchedEffect(mergingOn) {
        val merge = mergingOn ?: return@LaunchedEffect
        delay(REST_MS)
        if (drag.target == merge) {
            drag.target = when (merge) {
                is DropTarget.Merge -> merge.copy(ready = true)
                is DropTarget.DrawerMerge -> merge.copy(ready = true)
                else -> merge
            }
        }
    }
    // At a side edge for 500 ms the page turns, again every 500 ms; past the last page a new empty one (LOGIKA §11.6)
    val edge = (drag.target as? DropTarget.Edge)?.side
    LaunchedEffect(edge) {
        val side = edge ?: return@LaunchedEffect
        val pages = grid?.pages?.size ?: return@LaunchedEffect
        while (true) {
            delay(EDGE_MS)
            val next = pager.currentPage + side
            if (next < 0 || next > pages) break
            if (next == pages && !editing) {
                extraPage = true
                snapshotFlow { pager.pageCount }.first { it > next }
            }
            // Its own coroutine: leaving the edge mid-turn must not leave the pages between two
            scope.launch { pager.animateScrollToPage(next) }.join()
        }
    }
    /** Scrolls to [page] once the screen shows the layout the model has now (the drop's), not the one before it. */
    fun showPageOnceApplied(page: Int) {
        val applied = app.home.layout.value
        scope.launch {
            // Or a newer one: the model may set twice before a frame, and the screen never sees the first
            snapshotFlow { layout }.first { it === applied || it === app.home.layout.value }
            pager.scrollToPage(page)
        }
    }

    fun current(id: Long) = grid?.pages?.getOrNull(pager.currentPage)?.items?.firstOrNull { it.item.id == id }

    // A page left empty goes (SPEC §4.1; the owner, 9 Dec 2026: also after Remove, Hide or an uninstall, not only
    // after a drag, at once – Undo brings it back) once nothing is held: the page shown, emptied, glides to the one
    // before it first; the one shown stays in view when pages before it go
    val emptyPages = remember(grid) { grid?.pages?.indices?.filter { it > 0 && grid.pages[it].items.isEmpty() }.orEmpty() }
    val settling = drag.settle != null
    LaunchedEffect(emptyPages, drag.active, settling) {
        if (emptyPages.isEmpty() || drag.active || settling) return@LaunchedEffect
        val shown = pager.currentPage
        if (shown in emptyPages) {
            val before = (shown - 1 downTo 0).first { it !in emptyPages }
            // Its own coroutine: a touch stopping the glide mustn't end this before the page goes
            scope.launch { pager.animateScrollToPage(before) }.join()
        }
        val now = pager.currentPage
        val target = now - emptyPages.count { it < now }
        val applied = app.home.layout.value
        app.home.dropEmptyPages()
        if (target != now) {
            snapshotFlow { layout }.first { it !== applied }
            scope.launch { pager.scrollToPage(target) }.join()
        }
    }

    // Where an icon stands in a cell (centered with its gap and label) and in a dock slot, in the window
    fun cellIcon(x: Int, y: Int, scale: Float): Offset {
        // The page as it will stand after the drop (back at full size, or edit mode's), shrunk toward its bottom
        val box = geometry.page
        val padding = with(density) { PAGE_PADDING.toPx() } * scale
        val pageWidth = box.width * scale
        val left = box.center.x - pageWidth / 2 + padding
        val top = box.bottom - box.height * scale
        val area = Rect(left, top, left + pageWidth - 2 * padding, box.bottom)
        val columns = grid?.columns ?: 1
        val rows = grid?.rows ?: 1
        val width = area.width / columns
        val height = area.height / rows
        val icon = geometry.iconPx * scale
        val content = (geometry.iconPx + geometry.gapPx + geometry.labelPx) * scale
        return Offset(area.left + width * x + (width - icon) / 2, area.top + height * y + (height - content) / 2)
    }
    // Where a widget's picture stands in its cells: their top left and the padding (SPEC §11.4)
    fun cellWidget(x: Int, y: Int, scale: Float): Offset {
        val box = geometry.page
        val padding = with(density) { PAGE_PADDING.toPx() } * scale
        val pageWidth = box.width * scale
        val left = box.center.x - pageWidth / 2 + padding
        val top = box.bottom - box.height * scale
        val width = (pageWidth - 2 * padding) / (grid?.columns ?: 1)
        val height = box.height * scale / (grid?.rows ?: 1)
        val inset = with(density) { Widgets.PADDING_DP.dp.toPx() } * scale
        return Offset(left + width * x + inset, top + height * y + inset)
    }
    fun dockIcon(index: Int, count: Int): Offset {
        val area = geometry.dock
        val slot = area.width / count.coerceAtLeast(1)
        return Offset(area.left + slot * index + (slot - geometry.iconPx) / 2, area.top)
    }
    val end: (Boolean) -> Settle? = end@{ dropped ->
        val dragged = drag.drag ?: return@end null
        val from = drag.finger - dragged.grab * drag.liftScale
        val pageScale = if (editing) EDIT_SCALE else 1f
        fun settle(to: Offset?, toScale: Float, hidden: Long?) = Settle(dragged.entry, dragged.previews, from, drag.liftScale, to, toScale, hidden, dragged.snapshot, dragged.shortcut)
        // Back to where it was, when that is in view; otherwise it fades where it is
        fun back(): Settle {
            val visible = dragged.origin != null && when (dragged.source) {
                DragSource.PAGE -> dragged.originPage == pager.currentPage
                DragSource.DOCK -> !editing
                DragSource.DRAWER, DragSource.MENU -> false
                DragSource.FOLDER -> openFolder != null && folderProgress.targetValue > 0f
            }
            // Hidden by the item's own id: a drawer folder's cell is waited for too
            return if (visible) settle(dragged.origin, if (dragged.source == DragSource.PAGE) pageScale else 1f, dragged.item?.id) else settle(null, drag.liftScale, dragged.item?.id)
        }
        if (!dropped) return@end back()
        val key = dragged.entry?.key
        val fromDrawerFolder = dragged.drawerFolder
        when (val target = drag.target) {
            is DropTarget.DrawerMerge -> if (key != null && target.ready) {
                when (val into = target.target) {
                    is AppKey -> app.home.drawerMerge(key.profile, into, key)
                    is Long -> app.home.drawerAdd(key.profile, into, key)
                }
                val center = drawerTargets.centers[target.target]
                settle(center?.let { it - Offset(geometry.iconPx * MERGED_SCALE / 2, geometry.iconPx * MERGED_SCALE / 2) }, MERGED_SCALE, null)
            } else {
                // Out of a drawer folder's panel over the drawer: the app is loose in the drawer again
                if (key != null && fromDrawerFolder != null) app.home.drawerTakeOut(fromDrawerFolder, key)
                back()
            }
            DropTarget.Sheet -> {
                if (key != null && fromDrawerFolder != null) app.home.drawerTakeOut(fromDrawerFolder, key)
                back()
            }
            is DropTarget.Button -> when (target.button) {
                TargetButton.REMOVE -> {
                    dragged.homeItem?.let { removedFromHome(it.id, dragged.label ?: dragged.entry?.label ?: (it as? FolderItem)?.name.orEmpty()) }
                    settle(null, drag.liftScale, null)
                }
                TargetButton.INFO -> {
                    dragged.entry?.let { appActions.appInfo(it, Rect.Zero) }
                    back()
                }
                TargetButton.UNINSTALL -> {
                    dragged.entry?.let { appActions.uninstall(it) }
                    back()
                }
            }
            is DropTarget.Cell -> {
                // Dropped before the rest decided: decided now
                val landing = target.landing ?: gridFor(target.page)?.let { GridSolver.land(it, target.page, dragged.span.x, dragged.span.y, target.x, target.y, dragged.homeItem?.id) }
                val newWidget = dragged.newWidget
                val result = (landing as? Landing.Place)?.let { place ->
                    if (newWidget != null) {
                        // A widget out of the picker: added here, then the system's permission and its configuration
                        app.home.addWidgetAt(newWidget, dragged.span, target.page, place)?.let { (itemId, appWidgetId, page) ->
                            pickerOpen = false
                            val (cellWidth, cellHeight) = app.home.cells
                            context.startActivity(WidgetSetupActivity.intent(context, itemId, appWidgetId, newWidget, app.widgets.sizeOptions(dragged.span, cellWidth, cellHeight)))
                            page to itemId
                        }
                    } else {
                        app.home.dropOnPage(dragged.homeItem, dragged.entry?.key, target.page, place, dragged.span, dragged.shortcut)
                    }
                }
                if (landing is Landing.Place && result != null) {
                    // A drop on the page past the last one makes it real: it stays until the screen shows that layout
                    if (target.page >= (grid?.pages?.size ?: 0)) extraUntil = app.home.layout.value
                    // The page the item landed on stays in view though empty pages before it went
                    showPageOnceApplied(result.first)
                    // Where it really went (another free place when the page changed meanwhile)
                    val at = app.home.layout.value?.let { LayoutOps.placed(it, result.second) }
                    val x = at?.x ?: landing.cell.x
                    val y = at?.y ?: landing.cell.y
                    val to = if (dragged.snapshot != null) cellWidget(x, y, pageScale) else cellIcon(x, y, pageScale)
                    settle(to, pageScale, result.second)
                } else {
                    back()
                }
            }
            is DropTarget.Dock -> {
                val index = target.index
                val result = index?.let { app.home.dropInDock(dragged.homeItem, dragged.entry?.key, it, pager.currentPage, dragged.shortcut) }
                if (index != null && result != null) {
                    showPageOnceApplied(result.first)
                    val count = (app.home.layout.value?.dock?.size ?: 1)
                    settle(dockIcon(index, count), 1f, result.second)
                } else {
                    back()
                }
            }
            // Dropped on an icon before the rest: as a plain drop at its place (the icon moves out of the way)
            is DropTarget.Merge -> if (!target.ready) {
                if (target.page != null) {
                    val landing = gridFor(target.page)?.let { GridSolver.land(it, target.page, 1, 1, target.x, target.y, dragged.homeItem?.id) }
                    val result = (landing as? Landing.Place)?.let { app.home.dropOnPage(dragged.homeItem, dragged.entry?.key, target.page, it) }
                    if (landing is Landing.Place && result != null) {
                        showPageOnceApplied(result.first)
                        val at = app.home.layout.value?.let { LayoutOps.placed(it, result.second) }
                        settle(cellIcon(at?.x ?: landing.cell.x, at?.y ?: landing.cell.y, pageScale), pageScale, result.second)
                    } else {
                        back()
                    }
                } else {
                    val result = app.home.dropInDock(dragged.homeItem, dragged.entry?.key, target.x, pager.currentPage)
                    if (result != null) {
                        showPageOnceApplied(result.first)
                        settle(dockIcon(target.x, app.home.layout.value?.dock?.size ?: 1), 1f, result.second)
                    } else {
                        back()
                    }
                }
            } else {
                // Where the target icon stands, found before the drop changes the layout
                val to = if (target.page != null) {
                    current(target.target)?.let { cellIcon(it.x, it.y, pageScale) }
                } else {
                    val index = layout?.dock?.filter { it.id != dragged.homeItem?.id }?.indexOfFirst { it.id == target.target } ?: -1
                    if (index >= 0) dockIcon(index, (layout?.dock?.count { it.id != dragged.homeItem?.id } ?: 1)) else null
                }
                // Its place in the folder's icon: the second of two, or the next of an existing folder's (none past four)
                val targetItem = if (target.page != null) current(target.target)?.item else layout?.dock?.firstOrNull { it.id == target.target }
                val count = ((targetItem as? FolderItem)?.items?.size ?: 1) + 1
                val result = app.home.merge(dragged.homeItem, dragged.entry?.key, target.target, pager.currentPage)
                if (result != null) {
                    showPageOnceApplied(result.first)
                    // Into the folder: it flies to its preview's place and shrinks to a preview's size; the folder shows
                    // at once (the icon taken already stands in its place)
                    val scale = if (target.page != null) pageScale else 1f
                    val slot = if (count <= 4) folderSlot(count, count - 1) else null
                    val landing = if (slot != null) to?.let { it + Offset(slot.x, slot.y) * geometry.iconPx * scale } else null
                    settle(landing, FOLDER_PREVIEW * scale, null)
                } else {
                    back()
                }
            }
            is DropTarget.FolderSlot -> {
                val folderId = openFolder?.id
                val item = dragged.item
                // Only into a panel still open (Back or Home may have closed it under the finger)
                if (folderId != null && item != null && folderProgress.targetValue > 0f) {
                    if (fromDrawerFolder != null) app.home.drawerReorder(fromDrawerFolder, folderId, item.id, target.index) else app.home.reorder(folderId, item.id, target.index)
                    val cell = folderGeometry.cellAt(target.index)
                    // A folder's cell has its own label: one line under the label gap, whatever the pages' labels are
                    val to = Offset(cell.center.x - geometry.iconPx / 2, cell.top + (cell.height - geometry.iconPx - with(density) { LABEL_GAP.toPx() } - geometry.linePx) / 2)
                    settle(to, 1f, item.id)
                } else {
                    back()
                }
            }
            // Nowhere, or no room: back to where it was
            else -> back()
        }
    }
    val moveNow by rememberUpdatedState<(Offset) -> Unit> { drag.target = targetAt(it) }
    val endNow by rememberUpdatedState(end)
    // A drag from the panel that left it: the panel goes for good once the drag is over
    LaunchedEffect(drag.active) {
        if (!drag.active && openFolder != null && folderProgress.targetValue == 0f) openFolder = null
    }
    val dragController = remember { DragController(drag, onMove = { moveNow(it) }, onEnd = { endNow(it) }) }
    // Home: a drag goes nowhere (out of the picker or a menu too) and the picker closes
    LaunchedEffect(Unit) {
        homePresses.collect {
            // After the collector above has seen what was open (the picker, a drag): it decides whether Home also goes
            // back to page 1
            yield()
            if (drag.active) dragController.cancel()
            pickerOpen = false
            setPickerApp(null)
        }
    }
    // Drags from other windows (a menu, the widget picker) are placed through the screen
    val rootView = LocalView.current
    dragController.windowOrigin = { IntArray(2).also(rootView::getLocationOnScreen).let { Offset(it[0].toFloat(), it[1].toFloat()) } }
    // A drag that ends anywhere leaves no page past the last one behind
    // The page past the last one goes once the drag is over and the layout has what was dropped there (a drop on it
    // made it a real page): never before, or for a frame the pager would have one page less and fall back to page 1
    LaunchedEffect(drag.active, layout, extraUntil) {
        val until = extraUntil
        // (or the model moved on past it meanwhile: a later change, never a page left behind)
        if (!drag.active && (until == null || layout === until || app.home.layout.value !== until)) {
            extraPage = false
            extraUntil = null
        }
    }

    val dragState = rememberDraggableState { drawer.dragBy(it) }
    // On the home screen a pull down (with the sheet closed) is counted toward search instead of moving the sheet
    var pulled by remember { mutableFloatStateOf(0f) }
    val homeDragState = rememberDraggableState { delta ->
        if (!drawer.isOpen && (delta > 0f || pulled > 0f)) pulled = (pulled + delta).coerceAtLeast(0f) else drawer.dragBy(delta)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 4.dp
        val travelPx = with(density) { (maxHeight - top).toPx() }
        val topPx = with(density) { top.toPx() }
        // The icon size (SPEC §4.2): from the grid choice (60 dp at 4 × 5, 52 dp at 5 × 6), but no wider than the cell less 12 dp, and small enough
        // that icon, gap and labels fit a row at the font scale in use; the dock and the drawer use the same
        val columns = grid?.columns ?: GridChoice.MEDIUM.columns
        val rows = grid?.rows ?: GridChoice.MEDIUM.rows
        val insets = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val labelHeight = with(density) { labelStyle(MaterialTheme.typography.bodySmall, labelSize).lineHeight.toDp() }
        val sizing = homeSizing(maxWidth, maxHeight, insets, labelHeight, columns, rows, iconSizeDp.dp, labelLines, searchFieldOn, layout?.dock?.size ?: 0)
        val shownLines = sizing.lines
        val iconSize = sizing.icon
        val labelGap = if (shownLines > 0) LABEL_GAP else 0.dp
        val bottomRow = sizing.bottomRow
        geometry.iconPx = with(density) { iconSize.toPx() }
        dragController.iconPx = geometry.iconPx
        geometry.labelPx = with(density) { (labelHeight * shownLines).toPx() }
        geometry.gapPx = with(density) { labelGap.toPx() }
        geometry.linePx = with(density) { labelHeight.toPx() }
        drawer.travelPx = travelPx

        // The home screen: blurs, shrinks and fades as the drawer opens (only fades without blur)
        Box(
            Modifier
                .fillMaxSize()
                // Before the layer: the finger's movement in screen px, not in the shrinking layer's
                .draggable(
                    homeDragState,
                    Orientation.Vertical,
                    // In edit mode the pages are being arranged: no drawer, no search
                    enabled = !editing,
                    onDragStarted = {
                        pulled = 0f
                        drawer.startDrag()
                    },
                    onDragStopped = { velocity ->
                        // Swipe down opens search unless turned off (SPEC §4.8, Settings › Home screen)
                        val pulledDown = swipeDown && !drawer.isOpen && (pulled >= pullForSearchPx || (pulled > 0f && velocity > flingPx))
                        pulled = 0f
                        if (pulledDown) drawer.openSearch() else drawer.settle(velocity, flingPx)
                    },
                )
                .graphicsLayer {
                    val progress = drawer.progress
                    alpha = 1f - progress
                    if (blur) {
                        val scale = 1f - 0.06f * progress
                        scaleX = scale
                        scaleY = scale
                        // Behind the drawer, and behind an open folder (SPEC §8.3: 0 to 16 dp)
                        val radius = maxOf(progress * blurPx, folderProgress.value.coerceIn(0f, 1f) * folderBlurPx)
                        renderEffect = if (radius >= 1f) BlurEffect(radius, radius, TileMode.Decal) else null
                    } else {
                        renderEffect = null
                    }
                },
        ) {
            // SPEC §4.1, from the top: the status bar, 8 dp, the grid; from the bottom: the navigation bar, 12 dp, the
            // field, 24 dp, the dock, 24 dp, the page indicator, 16 dp
            CompositionLocalProvider(LocalWallpaperText provides WallpaperText(darkText), LocalAppActions provides appActions, LocalOpenMenus provides menus, LocalDragController provides dragController, LocalLabelLines provides shownLines, LocalWidgetFrame provides widgetFrame, LocalUnfolding provides unfolding, LocalLabelSize provides labelSize) {
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                    Spacer(Modifier.height(8.dp))
                    if (grid != null) {
                        Pages(
                            grid = grid,
                            pager = pager,
                            iconSize = iconSize,
                            editing = editing,
                            pageScale = { pageScale },
                            shrink = shrink,
                            blur = blur,
                            geometry = geometry,
                            apps = { appList.find(it) },
                            onOpen = { entry, bounds -> openApp(entry, bounds, false) },
                            onOpenFolder = { folder, bounds -> openFolderAt(folder, bounds, docked = false) },
                            onWidgets = {
                                setPickerApp(null)
                                pickerOpen = true
                            },
                            onWallpaper = openWallpaper,
                            onEdit = { editing = true },
                            onSettings = onOpenSettings,
                            modifier = Modifier
                                .weight(1f)
                                // Pinching the pages in starts edit mode, out ends it (SPEC §7.1)
                                .pinch(onIn = { if (!drawer.isOpen && !drag.active) editing = true }, onOut = { if (!drag.active) editing = false })
                                // A tap beside the page in edit mode ends it
                                .pointerInput(editing) { if (editing) detectTapGestures(onTap = { editing = false }) },
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(16.dp))
                    // Shown while the pages move, gone a second after they stop (the owner, 9 Dec 2026); always while
                    // something is dragged or the pages are arranged, when where one is matters
                    var indicatorShown by remember { mutableStateOf(false) }
                    val moving = pager.isScrollInProgress || drag.active || editing
                    LaunchedEffect(moving) {
                        if (moving) {
                            indicatorShown = true
                        } else {
                            delay(INDICATOR_LINGER_MS)
                            indicatorShown = false
                        }
                    }
                    val indicatorAlpha by animateFloatAsState(if (indicatorShown) 1f else 0f, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "indicator")
                    PageIndicator(pager.pageCount, pager.currentPage, Modifier.align(Alignment.CenterHorizontally).graphicsLayer { alpha = indicatorAlpha })
                    Spacer(Modifier.height(24.dp))
                    if (editing) {
                        // Edit mode's row (SPEC §7.1); Widgets joins it with stage 3
                        EditButtons(onWidgets = {
                            setPickerApp(null)
                            pickerOpen = true
                        }, onWallpaper = openWallpaper, onSettings = onOpenSettings, height = bottomRow + if (searchFieldOn) 24.dp + 56.dp else 0.dp)
                    } else {
                        Box(Modifier.height(bottomRow), contentAlignment = Alignment.Center) {
                            Dock(
                                layout?.dock.orEmpty(),
                                iconSize,
                                geometry,
                                apps = { appList.find(it) },
                                onOpen = { entry, bounds -> openApp(entry, bounds, false) },
                                onOpenFolder = { folder, bounds -> openFolderAt(folder, bounds, docked = true) },
                            )
                        }
                        if (searchFieldOn) {
                            Spacer(Modifier.height(24.dp))
                            SearchField(
                                onClick = { drawer.openSearch() },
                                modifier = Modifier
                                    .padding(horizontal = 16.dp)
                                    // Where the sheet's field starts its rise: this field's place with the sheet closed;
                                    // as the sheet opens this one is gone – the sheet's field is it, on its way up
                                    .onGloballyPositioned { if (drawer.progress == 0f) risingField.from = it.boundsInWindow().top }
                                    .graphicsLayer { alpha = if (drawer.progress > 0f && risingField.ready) 0f else 1f },
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        // The sheet stays while an app dragged from it is still held: the gesture lives in its cell
        if (drawer.isOpen || drag.drag?.let { it.source == DragSource.DRAWER || it.inSheet } == true) {
            // Private Space has a tile of its own (its apps only in its panel, LOGIKA §18.3); hidden apps never show (SPEC §13.1)
            val drawerApps = remember(appList, hiddenApps) {
                (appList.apps - Profile.PRIVATE).mapValues { (_, list) -> list.filter { (it.key.packageName to it.key.profile) !in hiddenApps } }
            }
            // A hidden app installed again stays out of the drawer while it installs too
            val iconStates = LocalIconStates.current
            val drawerStates = remember(iconStates, hiddenApps) {
                iconStates.copy(installs = iconStates.installs.filterValues { install -> install.profile == null || (install.packageName to install.profile) !in hiddenApps })
            }
            val recent = remember(recentKeys, appList, recentEnabled, hiddenApps) {
                if (recentEnabled) recentKeys.mapNotNull { appList.find(it) }.filter { it.key.profile != Profile.PRIVATE && (it.key.packageName to it.key.profile) !in hiddenApps } else emptyList()
            }
            // surfaceContainerHigh (the owner, 9 Dec 2026: surface was too dark in the dark theme, a little light in the light one)
            val sheetColor = MaterialTheme.colorScheme.surfaceContainerHigh.let { if (blur) it.copy(alpha = DRAWER_OPACITY) else it }
            Box(
                Modifier
                    .padding(top = top)
                    .fillMaxSize()
                    .graphicsLayer {
                        // Predictive Back: down by a tenth and to 95 % with the gesture
                        translationY = (1f - drawer.progress) * travelPx + backProgress * 0.1f * travelPx
                        val scale = 1f - 0.05f * backProgress
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0.5f, 0f)
                    }
                    // Inside the layer: the field's place in the sheet doesn't move with the sheet
                    .onGloballyPositioned { risingField.sheet = it }
                    .background(sheetColor, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    // The sheet takes every touch on it: nothing reaches the home screen under it
                    .draggable(dragState, Orientation.Vertical, onDragStopped = { drawer.settle(it, flingPx) }),
            ) {
                CompositionLocalProvider(LocalAppActions provides appActions, LocalOpenMenus provides menus, LocalDragController provides dragController, LocalDrawerTargets provides drawerTargets, LocalSnackbarLift provides if (snackbars.currentSnackbarData != null) snackbarHeight else 0.dp, LocalThemedIcons provides LocalDrawerThemedIcons.current, LocalLabelSize provides labelSize, LocalIconStates provides drawerStates) {
                    AppDrawer(
                        drawer = drawer,
                        columns = columns,
                        query = query,
                        // Private Space as a tile of its own (below)
                        apps = drawerApps,
                        // Under a drawer folder's panel the sheet blurs as the home screen does under a folder
                        modifier = Modifier.graphicsLayer {
                            val radius = if (blur && openFolder?.drawer != null) folderProgress.value.coerceIn(0f, 1f) * folderBlurPx else 0f
                            renderEffect = if (radius >= 1f) BlurEffect(radius, radius, TileMode.Decal) else null
                        },
                        paused = appList.paused,
                        recent = recent,
                        keyboardAtOnce = keyboardAtOnce,
                        browser = browser,
                        engine = engine,
                        shortcutsChanged = shortcutsChanged,
                        loadShortcuts = { profiles -> app.apps.shortcuts(profiles).filter { (it.key.packageName to it.key.profile) !in hiddenAppsNow } },
                        flingPx = flingPx,
                        onOpen = openApp,
                        onOpenShortcut = openShortcut,
                        onWeb = openWeb,
                        onPause = pauseProfile,
                        drawerFolders = layout?.drawerFolders.orEmpty(),
                        onOpenFolder = { folder, bounds, profile -> openFolderAt(folder, bounds, docked = false, drawerProfile = profile) },
                        iconSize = iconSize,
                        // The field rises from the home screen's field as the sheet opens, and goes back down into it
                        fieldShift = {
                            val shift = risingField.shift(topPx, travelPx)
                            shift * (1f - drawer.progress)
                        },
                        onFieldPlaced = { risingField.inField = it },
                        privateSpace = privateSpace?.let { space ->
                            val dots = LocalNotificationDots.current
                            val dot = space.state == PrivateState.UNLOCKED && dots.any(appList.of(Profile.PRIVATE))
                            // The same tile while nothing of it changes: the drawer can skip recomposing for it
                            val tapNow by rememberUpdatedState(tapPrivateSpace)
                            remember(space.state, dot) { PrivateSpaceTile(space.state, dot, onTap = { tapNow(it) }) }
                        },
                        // Its entry hidden in the system's settings: no tile in the list while it is locked, as
                        // Launcher3 (`PrivateProfileManager.isPrivateSpaceHidden`; the system's switch says it hides at
                        // the next lock, owner, 17 Dec 2026) – search finds it then
                        privateInList = privateSpace?.let { !(it.entryHidden && it.state == PrivateState.LOCKED) } ?: false,
                        privateApps = if (privateSpace?.state == PrivateState.UNLOCKED) appList.of(Profile.PRIVATE) else emptyList(),
                        defaultsCard = defaultsCard?.let { card ->
                            {
                                DefaultsCardView(
                                    card,
                                    onNotNow = { scope.launch { app.preferences.setDuplicatesSeen(card.signature) } },
                                    onAction = { defaultsCardAction(card) },
                                )
                            }
                        },
                    )
                }
            }
        }

        // The private space's panel over the drawer (LOGIKA §18.4); gone when the space locks or goes
        openFolder?.takeIf { it.privateSpace }?.let { open ->
            if (privateSpace?.state != PrivateState.UNLOCKED) {
                LaunchedEffect(open) {
                    folderProgress.snapTo(0f)
                    folderBack = 0f
                    openFolder = null
                }
            } else {
                val locale = LocalConfiguration.current.locales[0]
                val order = remember(locale) { DrawerOrder(locale) }
                val privateApps = remember(appList, order) { order.sorted(appList.of(Profile.PRIVATE), label = { it.label }, tieBreak = { it.key.component }) }
                // First installs only, as in the drawer (updates keep their icon)
                val installs = LocalIconStates.current.installs
                val privateInstalls = remember(installs, order) {
                    order.sorted(installs.values.filter { it.isNew && it.profile == Profile.PRIVATE && it.label.isNotBlank() }, label = { it.label }, tieBreak = { it.packageName })
                }
                // Asked once per opening: the system makes a pending intent for each
                val settings = remember(open) { app.apps.privateSpaceSettings() }
                val store = remember(open) { app.apps.privateSpaceStore() }
                CompositionLocalProvider(LocalAppActions provides appActions, LocalOpenMenus provides menus, LocalDragController provides dragController, LocalThemedIcons provides LocalDrawerThemedIcons.current, LocalLabelSize provides labelSize) {
                    PrivateSpacePanel(
                        open = open,
                        progress = { folderProgress.value },
                        back = folderBack,
                        blur = blur,
                        iconSize = iconSize,
                        bottomLimit = windowInfo.containerSize.height.toFloat(),
                        apps = privateApps,
                        installing = privateInstalls,
                        onOpen = { entry, bounds -> openApp(entry, bounds, false) },
                        onSettings = settings?.let { sender -> { sendToSystem(sender, couldNotOpenPrivateSettings) } },
                        onInstall = store?.let { sender -> { sendToSystem(sender, couldNotOpenStore) } },
                        onLock = {
                            closeFolder()
                            setPrivateLocked(true)
                        },
                        onClose = ::closeFolder,
                    )
                }
            }
        }
        // The open folder over the home screen (SPEC §8.3); gone when it dissolved (one app left)
        openFolder?.takeIf { !it.privateSpace }?.let { open ->
            val folder = layout?.let { current -> open.drawer?.let { LayoutOps.drawerFolder(current, it, open.id) } ?: LayoutOps.folder(current, open.id) }
            if (folder == null) {
                if (drag.drag?.source != DragSource.FOLDER && drag.drag?.source != DragSource.MENU) {
                    // Dissolved under the open panel (its second-to-last app removed): the blur goes with it
                    LaunchedEffect(open) {
                        folderProgress.snapTo(0f)
                        folderBack = 0f
                        openFolder = null
                    }
                }
            } else {
                // A drawer folder's apps as the drawer's
                val themedHere = if (open.drawer != null) LocalDrawerThemedIcons.current else LocalThemedIcons.current
                CompositionLocalProvider(LocalAppActions provides appActions, LocalOpenMenus provides menus, LocalDragController provides dragController, LocalThemedIcons provides themedHere, LocalLabelSize provides labelSize) {
                    FolderPanel(
                        folder = folder,
                        open = open,
                        progress = { folderProgress.value },
                        back = folderBack,
                        blur = blur,
                        iconSize = iconSize,
                        // Over the drawer the whole height; on the home screen above the dock
                        bottomLimit = if (open.drawer != null) windowInfo.containerSize.height.toFloat() else geometry.dock.top - with(density) { 16.dp.toPx() },
                        geometry = folderGeometry,
                        apps = { appList.find(it) },
                        onOpen = { entry, bounds -> openApp(entry, bounds, false) },
                        onRename = { name -> open.drawer?.let { app.home.drawerRename(it, folder.id, name) } ?: app.home.rename(folder.id, name) },
                        onClose = ::closeFolder,
                    )
                }
            }
        }

        if (drag.active && !drawer.isOpen) {
            DropTargetBar(drag, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 4.dp))
        }
        // Over the open drawer as the drawer's icons, on the home screen as the home screen's
        CompositionLocalProvider(LocalThemedIcons provides if (drawer.isOpen) LocalDrawerThemedIcons.current else LocalThemedIcons.current) {
            DraggedIcon(drag, iconSize)
        }

        if (pickerOpen && grid != null) {
            // The cells at full size, in dp: the widgets' sizes in cells and what the providers are told (as the pages
            // last measured them: on a first frame after a recreation the page has no size yet)
            val (cellWidth, cellHeight) = app.home.cells
          // Its previews drag onto the home screen
          CompositionLocalProvider(LocalDragController provides dragController) {
            WidgetPicker(
                cellWidth = cellWidth,
                cellHeight = cellHeight,
                columns = grid.columns,
                rows = grid.rows,
                only = pickerAppPackage?.let { name -> pickerAppProfile?.let { name to it } },
                onAdd = { provider, span ->
                    pickerOpen = false
                    app.home.addWidget(provider, span)?.let { (itemId, appWidgetId, page) ->
                        showPageOnceApplied(page)
                        val options = app.widgets.sizeOptions(span, cellWidth, cellHeight)
                        context.startActivity(WidgetSetupActivity.intent(context, itemId, appWidgetId, provider, options))
                    }
                },
                onDismiss = {
                    pickerOpen = false
                    setPickerApp(null)
                },
            )
          }
        }

        // Measured, so the drawer's main action (Pause, Resume) rises above a showing snackbar (as the family's)
        SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().onSizeChanged { snackbarHeight = with(density) { it.height.toDp() } }) { data ->
            Snackbar(data, shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.padding(horizontal = 12.dp))
        }
    }
    errorShown?.let { ErrorDetailsDialog(it, onDismiss = { errorShown = null }) }
}

/** Edit mode's buttons (SPEC §7.1): full pills of equal width, 56 dp, 8 dp apart, where the dock and the field stand. */
@Composable
private fun EditButtons(onWidgets: () -> Unit, onWallpaper: () -> Unit, onSettings: () -> Unit, height: Dp) {
    Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.BottomCenter) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // SPEC §7.1: Widgets, Wallpaper, Settings
            val buttons = listOf(
                Triple(R.string.menu_widgets, R.drawable.ic_widgets, onWidgets),
                Triple(R.string.menu_wallpaper, R.drawable.ic_wallpaper, onWallpaper),
                Triple(R.string.title_settings, R.drawable.ic_settings, onSettings),
            )
            for ((label, icon, action) in buttons) {
                // Three in a row: less side padding than M3's 24 dp, so "Ustawienia" fits a narrow phone
                FilledTonalButton(onClick = action, contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.weight(1f).height(56.dp)) {
                    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * Two fingers moving together ([onIn]) or apart ([onOut]) on the pages (SPEC §7.1), watched before the pager and
 * the icons see the touch; only a pinch is taken from them.
 */
@Composable
private fun Modifier.pinch(onIn: () -> Unit, onOut: () -> Unit): Modifier {
    val inNow by rememberUpdatedState(onIn)
    val outNow by rememberUpdatedState(onOut)
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var start = 0f
            var done = false
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pressed = event.changes.filter { it.pressed }
                if (pressed.size >= 2 && !done) {
                    val distance = (pressed[0].position - pressed[1].position).getDistance()
                    when {
                        start == 0f -> start = distance
                        distance < start * PINCH -> {
                            inNow()
                            done = true
                        }
                        distance > start / PINCH -> {
                            outNow()
                            done = true
                        }
                    }
                }
                if (done) event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
}

/** The wallpaper moves as if there were at least this many pages (Launcher3's minimum parallax span). */
private const val PARALLAX_MIN_PAGES = 4

/** How long after the number of pages changed the wallpaper glides rather than follows. */
private const val WALLPAPER_GLIDE_MS = 600L

/** Behind an open folder the screen blurs up to this (SPEC §8.3). */
private val FOLDER_BLUR = 16.dp

/** How near an icon's middle (of its size) a drop makes a folder (LOGIKA §12.2), and the size it flies into it at. */
private const val MERGE_RADIUS = 0.5f
private const val MERGED_SCALE = 0.4f

/** Once on an icon's middle, the finger may go this much further before it leaves it. */
private const val MERGE_HOLD = 1.3f

/** The pages' scale in edit mode (SPEC §7.1) and while something is dragged (Launcher3's spring-loaded state). */
private const val EDIT_SCALE = 0.8f
private const val SPRING_SCALE = 0.85f

/** How long the page indicator stays after the pages stop. */
private const val INDICATOR_LINGER_MS = 300L

/** The request code of a widget's reconfiguration (its result is not read). */
private const val REQUEST_RECONFIGURE = 3

/** How far two fingers come together (or apart, inverted) for a pinch. */
private const val PINCH = 0.75f

/** The side strip where a dragged item turns the page, and how long it rests there (LOGIKA §11.6). */
private val EDGE = 24.dp
private const val EDGE_MS = 500L

/** How long the finger rests on a cell before the others move out of the way (LOGIKA §11.5). */
private const val REST_MS = 150L

/** Over an icon a folder could be made with: how long before it moves out of the way. */
private const val REORDER_MS = 500L

/** The dock takes a drop a little above and below its icons too. */
private val DOCK_SLACK = 24.dp

/** The design system's translucency for the launcher's sheets (`opacity-drawer`, owner, 8 Dec 2026). */
private const val DRAWER_OPACITY = 0.8f

/**
 * The search field at the bottom of the home screen (SPEC §9.1): `surfaceContainerHigh`, full radius, 56 dp. It is
 * also the drawer's handle – a drag on it moves the drawer like a swipe anywhere. A tap opens the search sheet.
 */
@Composable
private fun SearchField(onClick: () -> Unit, modifier: Modifier = Modifier) {
    // The sheet's own field, read-only (the owner, 9 Dec 2026): when the sheet's field rises from here, it is the same
    // field to the pixel – its icon and text where these are; a tap anywhere on it opens search
    val nothing = rememberTextFieldState()
    val hint = stringResource(R.string.hint_search)
    Box(modifier.fillMaxWidth()) {
        // Never focused or typed in (a keyboard's Tab, the screen reader): the click layer above stands for it
        sh.hnet.launcher.ui.drawer.SearchField(
            nothing,
            hint,
            onSearch = {},
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .clearAndSetSemantics {}
                .focusProperties { onEnter = { cancelFocusChange() } }
                .focusGroup(),
        )
        // The ripple on a tap only, not while held (the owner, 9 Dec 2026): a hold is the start of a swipe, and the field
        // goes when the drawer moves – a ripple growing under the finger was cut off there
        val taps = remember { MutableInteractionSource() }
        val scope = rememberCoroutineScope()
        val open by rememberUpdatedState(onClick)
        Box(
            Modifier
                .matchParentSize()
                .clip(CircleShape)
                .indication(taps, ripple())
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { at ->
                        scope.launch {
                            val press = PressInteraction.Press(at)
                            taps.emit(press)
                            taps.emit(PressInteraction.Release(press))
                        }
                        open()
                    })
                }
                .semantics {
                    role = Role.Button
                    contentDescription = hint
                    onClick {
                        open()
                        true
                    }
                },
        )
    }
}

/** A bounds in the window as the system takes it; none for an empty one (Enter in search has no icon to grow from). */
private fun Rect.toWindowRect(): android.graphics.Rect? = if (isEmpty) null else roundToIntRect().toAndroidRect()

/**
 * The search field's rise (SPEC §6.1): the home screen's field where it is with the sheet closed ([from], in the
 * window), and the sheet's field's place in the sheet ([sheet], [inField]); the offset that puts the sheet's field on
 * the home screen's one with the sheet closed, shrinking to nothing as it opens.
 */
class RisingField {
    // State: a new opening's places redraw what depends on them (no frame with the field nowhere)
    var from by mutableFloatStateOf(Float.NaN)
    var sheet by mutableStateOf<LayoutCoordinates?>(null)
    var inField by mutableStateOf<LayoutCoordinates?>(null)

    /** Whether the sheet's field stands where it can take the home screen's field's place now. */
    val ready: Boolean get() = !from.isNaN() && sheet?.isAttached == true && inField?.isAttached == true

    fun shift(top: Float, travel: Float): Float {
        val sheetNow = sheet?.takeIf { it.isAttached } ?: return 0f
        val fieldNow = inField?.takeIf { it.isAttached } ?: return 0f
        if (from.isNaN()) return 0f
        val inSheet = sheetNow.localPositionOf(fieldNow, Offset.Zero).y
        // Closed, the sheet stands a travel below its place: the field would be there
        return from - (top + inSheet) - travel
    }
}

/** The system's Settings: not offered for installing in the private space (Launcher3's `skip_private_profile_shortcut_packages`). */
private const val SETTINGS_PACKAGE = "com.android.settings"
