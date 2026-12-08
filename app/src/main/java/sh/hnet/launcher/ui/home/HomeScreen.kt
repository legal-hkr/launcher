package sh.hnet.launcher.ui.home

import android.content.ActivityNotFoundException
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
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

/**
 * The home screen (stage 1a): the wallpaper, the search field at the bottom (SPEC §9.1) and the drawer sheet over
 * them (SPEC §6). The pages, the dock and the empty-space menu come with stage 2; until then the placeholder keeps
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
    homePresses: Flow<Boolean>,
    onWindowBlur: (Int) -> Unit,
    onSheetOver: (lightBars: Boolean) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as LauncherApplication
    val appList by app.apps.apps.collectAsStateWithLifecycle()
    val recentKeys by app.recents.apps.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val spec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val drawer = remember { DrawerState(scope, spec) }
    val flingPx = with(density) { FLING_VELOCITY.toPx() }
    val blurPx = with(density) { BLUR_RADIUS.toPx() }
    var backProgress by remember { mutableFloatStateOf(0f) }
    val snackbars = remember { SnackbarHostState() }
    var errorShown by remember { mutableStateOf<ErrorDetails?>(null) }
    val dark = isSystemInDarkTheme()
    val blur by rememberUpdatedState(blurSupported)

    LaunchedEffect(Unit) {
        homePresses.collect { inFront -> if (inFront) drawer.close() else drawer.snapClosed() }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { if (blur) (drawer.progress * blurPx).roundToInt() else 0 }.distinctUntilChanged().collect(onWindowBlur)
    }
    LaunchedEffect(dark) {
        snapshotFlow { drawer.progress > 0.5f && !dark }.distinctUntilChanged().collect(onSheetOver)
    }
    // After a committed Back the sheet leaves as the gesture left it (lower, smaller); the gesture's offset resets once it is closed
    LaunchedEffect(Unit) {
        snapshotFlow { drawer.isOpen }.collect { open -> if (!open) backProgress = 0f }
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
    val show = stringResource(R.string.button_show)
    val openApp: (AppEntry, androidx.compose.ui.geometry.Rect) -> Unit = { entry, bounds ->
        try {
            app.apps.launch(entry, view, bounds.roundToIntRect().toAndroidRect())
            app.recents.record(entry.key) { appList.find(it) != null }
        } catch (e: ActivityNotFoundException) {
            scope.reportFailure(snackbars, couldNotOpen, e.toString(), show) { errorShown = it }
        } catch (e: SecurityException) {
            scope.reportFailure(snackbars, couldNotOpen, e.toString(), show) { errorShown = it }
        }
    }

    val dragState = rememberDraggableState { drawer.dragBy(it) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 4.dp
        val travelPx = with(density) { (maxHeight - top).toPx() }
        drawer.travelPx = travelPx

        // The home screen: blurs, shrinks and fades as the drawer opens (only fades without blur)
        Box(
            Modifier
                .fillMaxSize()
                // Before the layer: the finger's movement in screen px, not in the shrinking layer's
                .draggable(dragState, Orientation.Vertical, onDragStopped = { drawer.settle(it, flingPx) })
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
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().padding(bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(R.string.msg_in_development),
                    style = MaterialTheme.typography.bodyLarge.copy(color = Color.White, shadow = Shadow(Color.Black, Offset(0f, 2f), blurRadius = 6f)),
                )
                FilledTonalButton(onClick = onOpenSettings) {
                    Icon(painterResource(R.drawable.ic_settings), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text(stringResource(R.string.title_settings), Modifier.padding(start = ButtonDefaults.IconSpacing))
                }
            }
            SearchField(
                onClick = { drawer.open() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp)
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp),
            )
        }

        if (drawer.isOpen) {
            val recent = remember(recentKeys, appList) { recentKeys.mapNotNull { appList.find(it) }.filter { it.key.profile == Profile.MAIN } }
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
                AppDrawer(
                    drawer = drawer,
                    apps = appList.of(Profile.MAIN),
                    recent = recent,
                    flingPx = flingPx,
                    onOpen = openApp,
                )
            }
        }

        SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) { data ->
            Snackbar(data, shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.padding(horizontal = 12.dp))
        }
    }
    errorShown?.let { ErrorDetailsDialog(it, onDismiss = { errorShown = null }) }
}

/** The design system's translucency for the launcher's sheets (`opacity-drawer`, owner, 8 Dec 2026). */
private const val DRAWER_OPACITY = 0.8f

/**
 * The search field at the bottom of the home screen (SPEC §9.1): `surfaceContainerHigh`, full radius, 56 dp. It is
 * also the drawer's handle – a drag on it moves the drawer like a swipe anywhere. A tap opens the drawer until
 * search arrives (stage 1b).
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
