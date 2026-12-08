package sh.hnet.launcher.ui.home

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.app.WallpaperManager
import android.content.Intent
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import kotlinx.coroutines.launch
import sh.hnet.launcher.layout.Layout
import sh.hnet.launcher.ui.components.LocalOpenMenus
import sh.hnet.launcher.ui.components.OpenMenus
import androidx.compose.ui.layout.onSizeChanged
import sh.hnet.launcher.ui.components.LocalSnackbarLift
import androidx.compose.runtime.CompositionLocalProvider
import sh.hnet.launcher.ui.drawer.AppActions
import sh.hnet.launcher.ui.drawer.LocalAppActions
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
import sh.hnet.launcher.R
import sh.hnet.launcher.apps.AppEntry
import sh.hnet.launcher.apps.Profile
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
    val appList by app.apps.apps.collectAsStateWithLifecycle()
    val layout by app.home.layout.collectAsStateWithLifecycle()
    val grid = layout?.grids?.get(Layout.COMPACT)
    val pager = rememberPagerState { grid?.pages?.size ?: 1 }
    val menus = remember { OpenMenus() }
    val wallpaperScroll by app.preferences.wallpaperScroll.collectAsStateWithLifecycle(true)
    val darkTextNow by rememberUpdatedState(darkText)
    val recentKeys by app.recents.apps.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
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
    val engine by app.preferences.searchEngine.collectAsStateWithLifecycle(SearchEngine.DUCKDUCKGO)
    val recentEnabled by app.preferences.recentEnabled.collectAsStateWithLifecycle(true)
    val keyboardAtOnce by app.preferences.keyboardAtOnce.collectAsStateWithLifecycle(false)
    val shortcutsChanged by app.apps.shortcutsChanged.collectAsStateWithLifecycle()
    val pullForSearchPx = with(density) { PULL_FOR_SEARCH.toPx() }
    // After a launch from search, the sheet closes and the field empties once the launcher is out of sight
    var resetWhenHidden by remember { mutableStateOf(false) }
    val flingPx = with(density) { FLING_VELOCITY.toPx() }
    val blurPx = with(density) { BLUR_RADIUS.toPx() }
    var backProgress by remember { mutableFloatStateOf(0f) }
    val snackbars = remember { SnackbarHostState() }
    var errorShown by remember { mutableStateOf<ErrorDetails?>(null) }
    var snackbarHeight by remember { mutableStateOf(0.dp) }
    val dark = isSystemInDarkTheme()
    val blur by rememberUpdatedState(blurSupported)

    LaunchedEffect(Unit) {
        // Home on the home screen: first what is open closes; with nothing open, back to page 1 (SPEC §4.1)
        homePresses.collect { inFront ->
            val somethingOpen = drawer.isOpen || menus.open > 0
            menus.dismissAll()
            when {
                !inFront -> drawer.snapClosed()
                somethingOpen -> drawer.close()
                // Its own coroutine: a touch that stops the scroll must not end this collector (Home would stop working)
                pager.currentPage != 0 -> scope.launch { pager.animateScrollToPage(0) }
            }
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { if (blur) (drawer.progress * blurPx).roundToInt() else 0 }.distinctUntilChanged().collect(onWindowBlur)
    }
    LaunchedEffect(dark) {
        // Over the sheet the bars follow the theme; over the wallpaper, its hint for dark text (SPEC §4.4)
        snapshotFlow { if (drawer.progress > 0.5f) !dark else darkTextNow }.distinctUntilChanged().collect(onSheetOver)
    }
    // After a committed Back the sheet leaves as the gesture left it (lower, smaller); the gesture's offset resets once it is closed
    LaunchedEffect(Unit) {
        snapshotFlow { drawer.isOpen }.collect { open ->
            if (!open) {
                backProgress = 0f
                resetWhenHidden = false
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
    PredictiveBackHandler(enabled = drawer.isOpen) { events ->
        try {
            events.collect { backProgress = it.progress }
            drawer.close(backCommit)
        } catch (e: CancellationException) {
            backProgress = 0f
            throw e
        }
    }

    val couldNotOpen = stringResource(R.string.error_app_not_opened)
    val couldNotOpenShortcut = stringResource(R.string.error_shortcut_not_opened)
    val couldNotOpenBrowser = stringResource(R.string.error_browser_not_opened)
    val show = stringResource(R.string.button_show)
    val context = LocalContext.current
    val failed: (String, Exception) -> Unit = { message, e -> scope.reportFailure(snackbars, message, e.toString(), show) { errorShown = it } }
    val openApp: (AppEntry, Rect, Boolean) -> Unit = { entry, bounds, fromSearch ->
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
    val removedFromHome: (Long, String) -> Unit = { id, label ->
        app.home.remove(id)?.let { removed ->
            scope.launch {
                snackbars.currentSnackbarData?.dismiss()
                if (snackbars.showSnackbar(removedText.format(label), actionLabel = undoLabel, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) {
                    app.home.undo(removed)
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
    val layoutUnreadable = stringResource(R.string.error_layout_unreadable)
    LaunchedEffect(Unit) {
        app.home.problems.collect { problem ->
            failed(layoutUnreadable, problem)
            app.home.problemShown()
        }
    }
    // The wallpaper moves with the pages (SPEC §4.1), when so set
    LaunchedEffect(pager, wallpaperScroll) {
        val wallpapers = WallpaperManager.getInstance(context)
        snapshotFlow { (pager.currentPage + pager.currentPageOffsetFraction) to pager.pageCount }.collect { (position, count) ->
            val token = view.windowToken ?: return@collect
            if (wallpaperScroll && count > 1) {
                wallpapers.setWallpaperOffsetSteps(1f / (count - 1), 1f)
                wallpapers.setWallpaperOffsets(token, (position / (count - 1)).coerceIn(0f, 1f), 0.5f)
            } else {
                wallpapers.setWallpaperOffsetSteps(0f, 0f)
                wallpapers.setWallpaperOffsets(token, 0.5f, 0.5f)
            }
        }
    }
    val openShortcutNow by rememberUpdatedState(openShortcut)
    val failedNow by rememberUpdatedState(failed)
    val couldNotShowInfoNow by rememberUpdatedState(couldNotShowInfo)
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

    val dragState = rememberDraggableState { drawer.dragBy(it) }
    // On the home screen a pull down (with the sheet closed) is counted toward search instead of moving the sheet
    var pulled by remember { mutableFloatStateOf(0f) }
    val homeDragState = rememberDraggableState { delta ->
        if (!drawer.isOpen && (delta > 0f || pulled > 0f)) pulled = (pulled + delta).coerceAtLeast(0f) else drawer.dragBy(delta)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 4.dp
        val travelPx = with(density) { (maxHeight - top).toPx() }
        // The icon size (SPEC §4.2): 56 dp, but no wider than the cell less 12 dp, and small enough that icon, gap and
        // label fit a row at the font scale in use; the dock and the drawer use the same
        val columns = grid?.columns ?: 4
        val rows = grid?.rows ?: 5
        val insets = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val labelHeight = with(density) { MaterialTheme.typography.bodySmall.lineHeight.toDp() }
        val fixed = insets + 8.dp + 16.dp + 6.dp + 24.dp + 24.dp + 56.dp + 12.dp
        val byHeight = (maxHeight - fixed - (6.dp + labelHeight) * rows) / (rows + 1)
        val iconSize = minOf(56.dp, (maxWidth - 24.dp) / columns - 12.dp, byHeight).coerceAtLeast(MIN_ICON)
        drawer.travelPx = travelPx

        // The home screen: blurs, shrinks and fades as the drawer opens (only fades without blur)
        Box(
            Modifier
                .fillMaxSize()
                // Before the layer: the finger's movement in screen px, not in the shrinking layer's
                .draggable(
                    homeDragState,
                    Orientation.Vertical,
                    onDragStarted = {
                        pulled = 0f
                        drawer.startDrag()
                    },
                    onDragStopped = { velocity ->
                        val pulledDown = !drawer.isOpen && (pulled >= pullForSearchPx || (pulled > 0f && velocity > flingPx))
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
                        val radius = progress * blurPx
                        renderEffect = if (radius >= 1f) BlurEffect(radius, radius, TileMode.Decal) else null
                    } else {
                        renderEffect = null
                    }
                },
        ) {
            // SPEC §4.1, from the top: the status bar, 8 dp, the grid; from the bottom: the navigation bar, 12 dp, the
            // field, 24 dp, the dock, 24 dp, the page indicator, 16 dp
            CompositionLocalProvider(LocalWallpaperText provides WallpaperText(darkText), LocalAppActions provides appActions, LocalOpenMenus provides menus) {
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                    Spacer(Modifier.height(8.dp))
                    if (grid != null) {
                        Pages(
                            grid = grid,
                            pager = pager,
                            iconSize = iconSize,
                            apps = { appList.find(it) },
                            onOpen = { entry, bounds -> openApp(entry, bounds, false) },
                            onWallpaper = openWallpaper,
                            onSettings = onOpenSettings,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(16.dp))
                    PageIndicator(pager.pageCount, pager.currentPage, Modifier.align(Alignment.CenterHorizontally))
                    Spacer(Modifier.height(24.dp))
                    Dock(layout?.dock.orEmpty(), iconSize, apps = { appList.find(it) }, onOpen = { entry, bounds -> openApp(entry, bounds, false) })
                    Spacer(Modifier.height(24.dp))
                    SearchField(onClick = { drawer.openSearch() }, modifier = Modifier.padding(horizontal = 16.dp))
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        if (drawer.isOpen) {
            val recent = remember(recentKeys, appList, recentEnabled) {
                if (recentEnabled) recentKeys.mapNotNull { appList.find(it) }.filter { it.key.profile != Profile.PRIVATE } else emptyList()
            }
            val sheetColor = if (blur) MaterialTheme.colorScheme.surface.copy(alpha = DRAWER_OPACITY) else MaterialTheme.colorScheme.surfaceContainerLow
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
                    .background(sheetColor, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    // The sheet takes every touch on it: nothing reaches the home screen under it
                    .draggable(dragState, Orientation.Vertical, onDragStopped = { drawer.settle(it, flingPx) }),
            ) {
                CompositionLocalProvider(LocalAppActions provides appActions, LocalOpenMenus provides menus, LocalSnackbarLift provides if (snackbars.currentSnackbarData != null) snackbarHeight else 0.dp) {
                    AppDrawer(
                        drawer = drawer,
                        columns = columns,
                        query = query,
                        // Private Space comes with stage 5, as a tile of its own
                        apps = appList.apps - Profile.PRIVATE,
                        paused = appList.paused,
                        recent = recent,
                        keyboardAtOnce = keyboardAtOnce,
                        browser = browser,
                        engine = engine,
                        shortcutsChanged = shortcutsChanged,
                        loadShortcuts = { app.apps.shortcuts(it) },
                        flingPx = flingPx,
                        onOpen = openApp,
                        onOpenShortcut = openShortcut,
                        onWeb = openWeb,
                        onPause = pauseProfile,
                    )
                }
            }
        }

        // Measured, so the drawer's main action (Pause, Resume) rises above a showing snackbar (as the family's)
        SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().onSizeChanged { snackbarHeight = with(density) { it.height.toDp() } }) { data ->
            Snackbar(data, shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.padding(horizontal = 12.dp))
        }
    }
    errorShown?.let { ErrorDetailsDialog(it, onDismiss = { errorShown = null }) }
}

/** The design system's translucency for the launcher's sheets (`opacity-drawer`, owner, 8 Dec 2026). */
private const val DRAWER_OPACITY = 0.8f

/**
 * The search field at the bottom of the home screen (SPEC §9.1): `surfaceContainerHigh`, full radius, 56 dp. It is
 * also the drawer's handle – a drag on it moves the drawer like a swipe anywhere. A tap opens the search sheet.
 */
@Composable
private fun SearchField(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_search), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(stringResource(R.string.hint_search), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A bounds in the window as the system takes it; none for an empty one (Enter in search has no icon to grow from). */
private fun Rect.toWindowRect(): android.graphics.Rect? = if (isEmpty) null else roundToIntRect().toAndroidRect()
